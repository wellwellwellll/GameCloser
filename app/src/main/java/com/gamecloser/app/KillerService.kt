package com.gamecloser.app

import android.accessibilityservice.AccessibilityService
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Runs in its own process (":watch") so Game Closer exiting after a close never stops it.
 *
 *  1. Remembers which apps were last in the foreground, so "Close Game" can auto-detect the running game.
 *  2. Watches for the two button codes you recorded (like a cheat code) and runs Close Game / Close Frontend
 *     from inside a running game. A code only counts if the presses are in order with nothing else pressed in
 *     between. Only the identity of buttons that belong to your codes is looked at; nothing is stored or
 *     logged, and every button is passed straight through to the game untouched.
 *
 * It never clicks, types or changes anything on screen.
 */
class KillerService : AccessibilityService() {
    private val skip = setOf("com.android.systemui", "com.android.settings", "android")

    private var game: List<Int> = emptyList()
    private var front: List<Int> = emptyList()
    private var loadedAt = 0L

    /** Recent presses of gamepad buttons; -1 stands for "some other button" (it breaks a code). */
    private val buffer = ArrayList<Int>()
    private var lastPressAt = 0L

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
        reloadIfStale()
        if (game.isEmpty() && front.isEmpty()) return false

        val code = event.keyCode
        val inCode = code in game || code in front
        if (!inCode && !isGamepadKey(code)) return false // keyboard etc.: not looked at at all

        val now = System.currentTimeMillis()
        if (now - lastPressAt > Combo.GAP_MS) buffer.clear()
        lastPressAt = now

        buffer.add(if (inCode) code else -1)
        val keep = maxOf(game.size, front.size)
        while (buffer.size > keep) buffer.removeAt(0)

        val matchGame = game.isNotEmpty() && endsWith(game)
        val matchFront = front.isNotEmpty() && endsWith(front)
        if (matchGame || matchFront) {
            val useGame = matchGame && (!matchFront || game.size >= front.size)
            buffer.clear()
            buzz()
            if (useGame) Killer.closeGame(this, null) { _, _ -> }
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

    private fun reloadIfStale() {
        val now = System.currentTimeMillis()
        if (now - loadedAt < 2000) return
        loadedAt = now
        game = Combo.get(this, Combo.GAME)
        front = Combo.get(this, Combo.FRONT)
    }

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
