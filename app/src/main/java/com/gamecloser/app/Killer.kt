package com.gamecloser.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.TimeUnit

/**
 * Closes apps silently using root-level commands. Command execution backends, in order:
 *  1. AYN firmware service "PServerBinder" (no setup needed on AYN Odin/Thor)
 *  2. Root via `su`
 *
 * Closing an app = `am force-stop` + kill any leftover process + remove its cards from Recents
 * (done by [TaskTool], a helper that runs as root outside the app).
 */
object Killer {
    private val main = Handler(Looper.getMainLooper())
    private val PKG_REGEX = Regex("^[A-Za-z0-9_.]+$")
    private val NEVER_TARGET = setOf("com.android.settings", "com.android.systemui", "android")
    private val RESUMED_REGEX = Regex("""ActivityRecord\{[0-9a-f]+ u\d+ ([A-Za-z0-9_.]+)/""")

    private val log = StringBuilder()

    fun frontend(ctx: Context): String? = Cfg.get(ctx, "frontend")

    fun setFrontend(ctx: Context, pkg: String) = Cfg.put(ctx, "frontend", pkg)

    /** App the user picked to be closed by "Close Game". null = auto-detect the running game. */
    fun target(ctx: Context): String? = Cfg.get(ctx, "target")

    fun setTarget(ctx: Context, pkg: String?) = Cfg.put(ctx, "target", pkg ?: "")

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

    /** Runs a command as root. null = no privileged backend answered. Everything is logged. */
    private fun privileged(cmd: String, cap: Int = 1500): String? {
        var result = PServer.exec(cmd)
        var via = "PServer"
        if (result == null) {
            via = "su"
            result = try {
                val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readText().trim()
                if (p.waitFor(4, TimeUnit.SECONDS)) out else { p.destroy(); null }
            } catch (e: Exception) {
                null
            }
        }
        log.append("[").append(via).append("] $ ")
            .append(cmd.replace(Regex("CLASSPATH='[^']*'"), "CLASSPATH=<apk>")).append('\n')
            .append(result?.take(cap) ?: "<no answer>").append('\n')
        return result
    }

    /** Runs our TaskTool helper as root (list / remove <pkg>). */
    private fun taskTool(app: Context, args: String): String? {
        val apk = app.applicationInfo.sourceDir
        return privileged("CLASSPATH='$apk' /system/bin/app_process /system/bin com.gamecloser.app.TaskTool $args 2>&1")
    }

    /** The most recently used app that isn't us, the frontend or the launcher. */
    private fun detectRunning(ctx: Context): List<String> {
        // Best source: the accessibility watcher's foreground history.
        RecentFg.read(ctx).firstOrNull { isCandidate(ctx, it) }?.let { return listOf(it) }

        taskTool(ctx, "list")?.split(';')
            ?.mapNotNull { it.trim().split('|').getOrNull(1) }
            ?.firstOrNull { isCandidate(ctx, it) }
            ?.let { return listOf(it) }

        // Fallback: ask the window manager which activities are resumed.
        val out = privileged("dumpsys activity activities | grep -i resumed") ?: return emptyList()
        return out.lineSequence()
            .mapNotNull { RESUMED_REGEX.find(it)?.groupValues?.get(1) }
            .distinct()
            .filter { isCandidate(ctx, it) }
            .toList()
    }

    /** Force-stops [pkg], makes sure no process is left, and removes it from Recents. Blocking. */
    private fun forceStopNow(app: Context, pkg: String, front: String?): Boolean {
        // Fast path: ONE root run does: frontend to front -> force-stop -> remove Recents cards.
        val frontPkg = front?.takeIf { it != pkg && PKG_REGEX.matches(it) }
        val out = taskTool(app, "close $pkg" + (frontPkg?.let { " $it" } ?: ""))
        if (out != null && "force=ok" in out) {
            RecentFg.remove(app, pkg)
            return true
        }

        // Slow path (fallback): separate commands.
        if (privileged("am force-stop $pkg") == null) {
            try {
                (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).killBackgroundProcesses(pkg)
            } catch (_: Exception) {
            }
            return false
        }
        Thread.sleep(300)
        var pids = privileged("pidof $pkg").orEmpty()
        if (pids.isNotBlank()) {
            privileged("kill -9 $pids")
            Thread.sleep(300)
            pids = privileged("pidof $pkg").orEmpty()
        }
        taskTool(app, "remove $pkg")
        RecentFg.remove(app, pkg)
        // A home app is restarted by Android the moment it dies; that is not a failure.
        return pids.isBlank() || pkg == homePackage(app)
    }

    /** Closes the selected (or auto-detected) game. [done] runs on the main thread: (success, message). */
    fun closeGame(ctx: Context, explicitPkg: String?, done: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            log.setLength(0)
            val chosen = explicitPkg?.takeIf { it.isNotBlank() } ?: target(app)
            val pkgs = if (chosen != null) listOf(chosen) else detectRunning(app)
            finish(app, pkgs, "No app to close. Pick one in Game Closer (step 2).", done, frontend(app))
        }.start()
    }

    /** Fully closes the frontend app chosen in the setup screen. */
    fun closeFrontend(ctx: Context, explicitPkg: String?, done: (Boolean, String) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            log.setLength(0)
            val pkg = explicitPkg?.takeIf { it.isNotBlank() } ?: frontend(app)
            finish(app, listOfNotNull(pkg), "No frontend chosen. Open Game Closer and pick one.", done, null)
        }.start()
    }

    private fun finish(
        app: Context,
        pkgs: List<String>,
        emptyMsg: String,
        done: (Boolean, String) -> Unit,
        front: String?
    ) {
        val valid = pkgs.filter { PKG_REGEX.matches(it) }
        if (valid.isEmpty()) {
            log.append("nothing to close: ").append(emptyMsg).append('\n')
            saveLog(app)
            main.post { done(false, emptyMsg) }
            return
        }
        val failed = valid.filterNot { forceStopNow(app, it, front) }
        saveLog(app)
        main.post {
            if (failed.isEmpty()) {
                done(true, "Closed " + valid.joinToString { label(app, it) })
            } else {
                done(false, "Couldn't fully close " + failed.joinToString { label(app, it) } + ". Open Game Closer > Diagnostics.")
            }
        }
    }

    private fun saveLog(app: Context) {
        // written synchronously, so it is on disk before Game Closer kills its own process
        Cfg.put(app, "last_log", log.toString().takeLast(8000))
    }

    /** Runs a few probe commands and returns a report (blocking, call off the main thread). */
    fun diagnostics(ctx: Context): String {
        val app = ctx.applicationContext
        log.setLength(0)
        privileged("id")
        privileged("getprop ro.product.model; getprop ro.build.version.release")
        taskTool(app, "list")
        // Which input devices exist and what they can report (d-pad as keys or as a hat axis, etc.)
        privileged("cat /proc/bus/input/devices | tr '\\n' '|'", 4000)
        val live = log.toString()
        val last = Cfg.get(app, "last_log") ?: "(no close has been run yet)"
        val watcher = Cfg.get(app, "svc_info") ?: "watcher has not connected yet (is it turned on?)"
        val keys = Cfg.get(app, "key_log") ?: "no gamepad button has reached the watcher yet"
        val code = Cfg.get(app, "code_log") ?: "no button code recognised yet"
        return "PServer present: ${PServer.available()}\n" +
            "Frontend: ${frontend(app)}\nTarget: ${target(app)}\nHome app: ${homePackage(app)}\n" +
            "Foreground history (auto-detect): ${RecentFg.read(app)}\n\n" +
            "=== Button watcher ===\nService: $watcher\nCode: $code\nLast presses it saw:\n$keys\n\n" +
            "=== Last close run ===\n$last\n\n=== Probe ===\n$live"
    }

    /** Task-kills Game Closer right now (its accessibility watcher runs in a separate process and survives). */
    fun exitNow() {
        Process.killProcess(Process.myPid())
        System.exit(0)
    }

    /** Ends our own process so Game Closer never lingers as a "running app" in the frontend. */
    fun exitSoon(delayMs: Long) {
        main.postDelayed({ Process.killProcess(Process.myPid()) }, delayMs)
    }
}
