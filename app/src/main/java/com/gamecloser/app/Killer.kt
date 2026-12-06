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
 * Core logic. Closing an app is tried in this order:
 *  1. Shizuku:  `am force-stop <pkg>` run with ADB privileges  (silent, real force stop)
 *  2. Root:     `su -c am force-stop <pkg>`                     (silent, real force stop)
 *  3. Optional: drive the Settings "Force stop" button via accessibility (visible, OFF by default)
 *  4. Fallback: killBackgroundProcesses (only works on background apps)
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

    /** Whether the visible Settings-screen method may be used when Shizuku/root are unavailable. */
    fun settingsFallback(ctx: Context): Boolean = prefs(ctx).getBoolean("settings_fallback", false)

    fun setSettingsFallback(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("settings_fallback", on).apply()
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

    /** Closes the selected (or auto-detected) game. [done] is called on the main thread: (success, message). */
    fun closeGame(ctx: Context, explicitPkg: String?, done: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        val pkg = explicitPkg?.takeIf { it.isNotBlank() }
            ?: target(app)
            ?: lastForeground?.takeIf { isCandidate(app, it) }
            ?: usageForeground(app)

        if (pkg == null || !PKG_REGEX.matches(pkg)) {
            done(false, "No app to close. Pick one in Game Closer (step 3).")
            return
        }
        forceStop(app, pkg) { ok ->
            lastForeground = null
            done(ok, if (ok) "Closed ${label(app, pkg)}" else failMessage(app, pkg))
        }
    }

    /** Fully closes the frontend app chosen in the setup screen. */
    fun closeFrontend(ctx: Context, explicitPkg: String?, done: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        val pkg = explicitPkg?.takeIf { it.isNotBlank() } ?: frontend(app)
        if (pkg == null || !PKG_REGEX.matches(pkg)) {
            done(false, "No frontend chosen. Open Game Closer and pick one.")
            return
        }
        forceStop(app, pkg) { ok ->
            done(ok, if (ok) "Closed ${label(app, pkg)}" else failMessage(app, pkg))
        }
    }

    private fun failMessage(app: Context, pkg: String) =
        "Couldn't fully close ${label(app, pkg)}. Start Shizuku and grant it to Game Closer."

    /** cb(true) = a real force stop was performed. */
    fun forceStop(app: Context, pkg: String, cb: (Boolean) -> Unit) {
        Thread {
            val cmd = "am force-stop $pkg"
            if ((ShizukuShell.ready() && ShizukuShell.exec(cmd)) || tryRoot(cmd)) {
                main.post { cb(true) }
                return@Thread
            }
            main.post {
                try {
                    (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
                        .killBackgroundProcesses(pkg)
                } catch (_: Exception) {
                }
                val svc = KillerService.instance
                if (settingsFallback(app) && svc != null) svc.forceStopViaSettings(pkg, cb) else cb(false)
            }
        }.start()
    }

    private fun tryRoot(cmd: String): Boolean = try {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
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
