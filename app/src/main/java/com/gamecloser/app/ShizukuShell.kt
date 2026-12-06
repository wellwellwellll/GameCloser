package com.gamecloser.app

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

/** Runs shell commands with ADB-level privileges through Shizuku. */
object ShizukuShell {

    fun ready(): Boolean = try {
        Shizuku.pingBinder() &&
            !Shizuku.isPreV11() &&
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        false
    }

    fun state(): String = try {
        when {
            !Shizuku.pingBinder() -> "NOT RUNNING (open the Shizuku app and start it)"
            Shizuku.isPreV11() -> "too old, update Shizuku"
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> "READY"
            else -> "running, permission not granted yet"
        }
    } catch (t: Throwable) {
        "unavailable"
    }

    /** Asks Shizuku for permission (shows Shizuku's own dialog). */
    fun requestPermission(code: Int) {
        try {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(code)
            }
        } catch (_: Throwable) {
        }
    }

    /** Executes [cmd] via `sh -c`. True if it exited with status 0. */
    fun exec(cmd: String): Boolean = try {
        // newProcess is private in Shizuku API 13+, but still the simplest way to run a shell command.
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        m.isAccessible = true
        val p = m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
        val finished = p.waitFor(5, TimeUnit.SECONDS)
        val ok = finished && p.exitValue() == 0
        p.destroy()
        ok
    } catch (t: Throwable) {
        false
    }
}
