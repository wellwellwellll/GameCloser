package com.gamecloser.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.TimeUnit

/**
 * Closes apps silently. Privileged command execution is tried in this order:
 *  1. AYN firmware service "PServerBinder" (no setup needed on AYN Odin/Thor)
 *  2. Root via `su`
 * and the command is `am force-stop <pkg>`, followed by a check that the process is really gone.
 * If neither is available it can only do a background-only kill, which is unreliable.
 */
object Killer {
    private val main = Handler(Looper.getMainLooper())
    private val PKG_REGEX = Regex("^[A-Za-z0-9_.]+$")
    private val NEVER_TARGET = setOf("com.android.settings", "com.android.systemui", "android")
    private val RESUMED_REGEX = Regex("""ActivityRecord\{[0-9a-f]+ u\d+ ([A-Za-z0-9_.]+)/""")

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

    fun accessState(): String =
        if (PServer.available()) "AYN PServer found (no setup needed)"
        else "AYN PServer not found - will try root. Without either, apps can't be closed silently."

    private fun homePackage(ctx: Context): String? {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return ctx.packageManager.resolveActivity(i, 0)?.activityInfo?.packageName
    }

    private fun isCandidate(ctx: Context, pkg: String): Boolean {
        if (pkg == ctx.packageName || pkg == frontend(ctx) || pkg in NEVER_TARGET) return false
        if (pkg == homePackage(ctx)) return false
        return ctx.packageManager.getLaunchIntentForPackage(pkg) != null
    }

    /** Runs a command as root. null = no privileged backend available. */
    private fun privileged(cmd: String): String? {
        PServer.exec(cmd)?.let { return it }
        return try {
            val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            if (p.waitFor(4, TimeUnit.SECONDS)) out else { p.destroy(); null }
        } catch (e: Exception) {
            null
        }
    }

    /** Best-effort: foreground apps on every display that are not us, the frontend or the launcher. */
    private fun detectRunning(ctx: Context): List<String> {
        val out = privileged("dumpsys activity activities") ?: return emptyList()
        return out.lineSequence()
            .filter { "ResumedActivity" in it }
            .mapNotNull { RESUMED_REGEX.find(it)?.groupValues?.get(1) }
            .distinct()
            .filter { isCandidate(ctx, it) }
            .toList()
    }

    /** Force-stops [pkg] and verifies the process is gone. Blocking. */
    private fun forceStopNow(app: Context, pkg: String): Boolean {
        val out = privileged("am force-stop $pkg; pidof $pkg")
        if (out != null) return out.isBlank()
        try {
            (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).killBackgroundProcesses(pkg)
        } catch (_: Exception) {
        }
        return false
    }

    /** Closes the selected (or auto-detected) game. [done] runs on the main thread: (success, message). */
    fun closeGame(ctx: Context, explicitPkg: String?, done: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val chosen = explicitPkg?.takeIf { it.isNotBlank() } ?: target(app)
            val pkgs = if (chosen != null) listOf(chosen) else detectRunning(app)
            finish(app, pkgs, "No app to close. Pick one in Game Closer (step 3).", done)
        }.start()
    }

    /** Fully closes the frontend app chosen in the setup screen. */
    fun closeFrontend(ctx: Context, explicitPkg: String?, done: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val pkg = explicitPkg?.takeIf { it.isNotBlank() } ?: frontend(app)
            finish(app, listOfNotNull(pkg), "No frontend chosen. Open Game Closer and pick one.", done)
        }.start()
    }

    private fun finish(app: Context, pkgs: List<String>, emptyMsg: String, done: (Boolean, String) -> Unit) {
        val valid = pkgs.filter { PKG_REGEX.matches(it) }
        if (valid.isEmpty()) {
            main.post { done(false, emptyMsg) }
            return
        }
        val failed = valid.filterNot { forceStopNow(app, it) }
        main.post {
            if (failed.isEmpty()) {
                done(true, "Closed " + valid.joinToString { label(app, it) })
            } else {
                done(false, "Couldn't fully close " + failed.joinToString { label(app, it) } + ". " + accessState())
            }
        }
    }

    /** Ends our own process so Game Closer never lingers as a "running app" in the frontend. */
    fun exitSoon(delayMs: Long) {
        main.postDelayed({ Process.killProcess(Process.myPid()) }, delayMs)
    }
}
