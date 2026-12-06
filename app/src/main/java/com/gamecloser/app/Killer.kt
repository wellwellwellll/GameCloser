package com.gamecloser.app

import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import java.util.concurrent.TimeUnit

/**
 * Core logic. Tries, in order:
 *  1. Root:           su -c "am force-stop <pkg>"            (real force stop, if the device is rooted)
 *  2. Accessibility:  opens the app's Settings page and taps  (real force stop, no root needed)
 *                     "Force stop" + "OK"
 *  3. Fallback:       ActivityManager.killBackgroundProcesses (only works on background apps, so it is
 *                     unreliable for a game that is still in the foreground)
 */
object Killer {
    private val main = Handler(Looper.getMainLooper())
    private val PKG_REGEX = Regex("^[A-Za-z0-9_.]+$")
    private val NEVER_TARGET = setOf("com.android.settings", "com.android.systemui", "android")

    /** Last non-system, non-frontend app seen in the foreground. Set by KillerService. */
    @Volatile
    var lastForeground: String? = null

    fun prefs(ctx: Context) = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    fun frontend(ctx: Context): String? = prefs(ctx).getString("frontend", null)

    /** App the user picked to be closed by "Close Game". null = auto-detect the running game. */
    fun target(ctx: Context): String? = prefs(ctx).getString("target", null)

    fun setTarget(ctx: Context, pkg: String?) {
        prefs(ctx).edit().apply { if (pkg == null) remove("target") else putString("target", pkg) }.apply()
    }

    fun label(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    private fun homePackage(ctx: Context): String? {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return ctx.packageManager.resolveActivity(i, 0)?.activityInfo?.packageName
    }

    /** True if [pkg] looks like a game/emulator we are allowed to treat as "the current game". */
    fun isCandidate(ctx: Context, pkg: String): Boolean {
        if (pkg == ctx.packageName || pkg == frontend(ctx) || pkg in NEVER_TARGET) return false
        if (pkg == homePackage(ctx)) return false
        // Must be a user-launchable app (filters out keyboards, system overlays, etc.)
        return ctx.packageManager.getLaunchIntentForPackage(pkg) != null
    }

    @Suppress("DEPRECATION")
    private fun usageForeground(ctx: Context): String? = try {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(now - TimeUnit.HOURS.toMillis(6), now)
        val e = UsageEvents.Event()
        var last: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && isCandidate(ctx, e.packageName)) {
                last = e.packageName
            }
        }
        last
    } catch (e: Exception) {
        null
    }

    /** Closes the current game. [done] is always called on the main thread. */
    fun closeGame(ctx: Context, explicitPkg: String?, done: (String) -> Unit) {
        val app = ctx.applicationContext
        val pkg = explicitPkg?.takeIf { it.isNotBlank() }
            ?: target(app)
            ?: lastForeground?.takeIf { isCandidate(app, it) }
            ?: usageForeground(app)

        if (pkg == null || !PKG_REGEX.matches(pkg)) {
            done("No running game found. Make sure the accessibility service is enabled.")
            return
        }
        forceStop(app, pkg) { verified ->
            lastForeground = null
            val name = label(app, pkg)
            done(if (verified) "Closed $name" else "Sent close request to $name (enable the accessibility service for a reliable close)")
        }
    }

    /** Fully closes the frontend app chosen in the setup screen. */
    fun closeFrontend(ctx: Context, explicitPkg: String?, done: (String) -> Unit) {
        val app = ctx.applicationContext
        val pkg = explicitPkg?.takeIf { it.isNotBlank() } ?: frontend(app)
        if (pkg == null || !PKG_REGEX.matches(pkg)) {
            done("No frontend chosen. Open Game Closer and pick one.")
            return
        }
        forceStop(app, pkg) { verified ->
            val name = label(app, pkg)
            done(if (verified) "Closed $name" else "Sent close request to $name")
        }
    }

    /** cb(true) = a real force stop was performed; cb(false) = best effort only. */
    fun forceStop(app: Context, pkg: String, cb: (Boolean) -> Unit) {
        Thread {
            if (tryRoot(pkg)) {
                main.post { cb(true) }
                return@Thread
            }
            main.post {
                val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                try {
                    am.killBackgroundProcesses(pkg)
                } catch (_: Exception) {
                }
                val svc = KillerService.instance
                if (svc != null) svc.forceStopViaSettings(pkg, cb) else cb(false)
            }
        }.start()
    }

    private fun tryRoot(pkg: String): Boolean = try {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "am force-stop $pkg"))
        if (p.waitFor(4, TimeUnit.SECONDS)) {
            p.exitValue() == 0
        } else {
            p.destroy()
            false
        }
    } catch (e: Exception) {
        false
    }
}
