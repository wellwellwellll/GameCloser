package com.gamecloser.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Runs in its own process (":watch") so Game Closer exiting after a close never stops it.
 *
 *  1. Remembers which apps were last in the foreground, so "Close Game" can auto-detect the running game.
 *  2. Watches for the two built-in button codes (see [Codes]) and runs Close Game / Close Frontend from
 *     inside a running game. A code only counts if the presses are in order with no other gamepad button in
 *     between. Every button is passed straight through to the game untouched. Only the names of the last 16
 *     gamepad buttons are kept (for the Diagnostics screen); keyboards and other keys are not looked at at all.
 *
 * It never clicks, types or changes anything on screen.
 */
class KillerService : AccessibilityService() {
    private val skip = setOf("com.android.systemui", "com.android.settings", "android")

    /** Recent presses of gamepad buttons; -1 stands for "some other gamepad button" (it breaks a code). */
    private val buffer = ArrayList<Int>()
    private var lastPressAt = 0L

    // For the Diagnostics screen only: the last few gamepad buttons the watcher received (names only).
    private val seen = ArrayList<String>()
    private var seenCount = 0L

    private fun clock() = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    override fun onServiceConnected() {
        try {
            // Make sure button events are requested even if the system cached an older service config.
            serviceInfo = serviceInfo?.apply { flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS }
        } catch (_: Throwable) {
        }
        val f = serviceInfo?.flags ?: 0
        val filter = (f and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS) != 0
        Cfg.put(this, "svc_info", "connected at ${clock()}, button filter on: $filter")
    }

    private fun note(event: KeyEvent) {
        seenCount++
        seen.add(KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_"))
        while (seen.size > 16) seen.removeAt(0)
        val dev = try { event.device?.name } catch (_: Throwable) { null }
        Cfg.put(this, "key_log",
            "total seen: $seenCount, source 0x${Integer.toHexString(event.source)}, device: $dev\n" +
                seen.joinToString(" "))
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg in skip) return
        // Only real launchable apps (skips keyboards, overlays, system dialogs)
        if (packageManager.getLaunchIntentForPackage(pkg) == null) return
        RecentFg.touch(this, pkg)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false

        val code = event.keyCode
        val inCode = code in Codes.KEYS
        if (!inCode && !isGamepadKey(code)) return false // keyboard etc.: not looked at at all
        note(event)

        val now = System.currentTimeMillis()
        if (now - lastPressAt > Codes.GAP_MS) buffer.clear()
        lastPressAt = now

        buffer.add(if (inCode) code else -1)
        while (buffer.size > Codes.LENGTH) buffer.removeAt(0)

        val closeGame = Codes.GAME.any { endsWith(it) }
        val closeFront = !closeGame && Codes.FRONT.any { endsWith(it) }
        if (closeGame || closeFront) {
            buffer.clear()
            Cfg.put(this, "code_log", "${clock()}: recognised " + (if (closeGame) "CLOSE GAME" else "CLOSE FRONTEND"))
            buzz()
            if (closeGame) Killer.closeGame(this, null) { _, _ -> }
            else Killer.closeFrontend(this, null) { _, _ -> }
        }
        return false // never swallow a button: the game still sees it
    }

    private fun endsWith(seq: List<Int>): Boolean {
        if (buffer.size < seq.size) return false
        val off = buffer.size - seq.size
        for (i in seq.indices) if (buffer[off + i] != seq[i]) return false
        return true
    }

    private fun isGamepadKey(code: Int) =
        KeyEvent.isGamepadButton(code) || code in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER

    /** One short buzz so you know the code was recognised (there is no screen to show it on). */
    @Suppress("DEPRECATION")
    private fun buzz() {
        try {
            val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Throwable) {
        }
    }

    override fun onInterrupt() {
        buffer.clear()
    }
}
