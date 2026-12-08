package com.gamecloser.app

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Runs in its own process (":watch") so Game Closer exiting after a close never stops it.
 *
 *  1. Remembers which apps were last in the foreground, so "Close Game" can auto-detect the running game.
 *  2. Listens for the two button combos you recorded (hold ~1 second) and runs Close Game / Close Frontend
 *     from inside a running game. Only the buttons that belong to your combos are looked at; nothing is
 *     stored or logged, and every key is passed straight through to the game untouched.
 *
 * It never clicks, types or changes anything on screen.
 */
class KillerService : AccessibilityService() {
    private val skip = setOf("com.android.systemui", "com.android.settings", "android")
    private val handler = Handler(Looper.getMainLooper())

    private val down = HashSet<Int>()
    private var game: Set<Int> = emptySet()
    private var front: Set<Int> = emptySet()
    private var loadedAt = 0L

    private var pending: Runnable? = null
    private var pendingKeys: Set<Int> = emptySet()
    private var firedKeys: Set<Int>? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg in skip) return
        // Only real launchable apps (skips keyboards, overlays, system dialogs)
        if (packageManager.getLaunchIntentForPackage(pkg) == null) return
        RecentFg.touch(this, pkg)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.repeatCount > 0) return false
        reloadIfStale()
        val code = event.keyCode
        if (code !in game && code !in front) return false // not part of any combo: ignore completely

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                down.add(code)
                evaluate()
            }
            KeyEvent.ACTION_UP -> {
                down.remove(code)
                if (pending != null && !down.containsAll(pendingKeys)) cancelPending()
                firedKeys?.let { if (!down.containsAll(it)) firedKeys = null }
            }
        }
        return false // never swallow a button: the game still sees it
    }

    private fun reloadIfStale() {
        val now = System.currentTimeMillis()
        if (now - loadedAt < 2000) return
        loadedAt = now
        game = Combo.get(this, Combo.GAME)
        front = Combo.get(this, Combo.FRONT)
    }

    private fun evaluate() {
        if (firedKeys != null) return
        val matchGame = game.isNotEmpty() && down.containsAll(game)
        val matchFront = front.isNotEmpty() && down.containsAll(front)
        if (!matchGame && !matchFront) return

        // If both match (one combo contains the other), the longer one wins.
        val useGame = matchGame && (!matchFront || game.size >= front.size)
        val keys = if (useGame) game else front
        if (pending != null && pendingKeys == keys) return

        cancelPending()
        pendingKeys = keys
        val run = Runnable {
            pending = null
            if (!down.containsAll(keys)) return@Runnable
            firedKeys = keys
            buzz()
            if (useGame) Killer.closeGame(this, null) { _, _ -> }
            else Killer.closeFrontend(this, null) { _, _ -> }
        }
        pending = run
        handler.postDelayed(run, Combo.HOLD_MS)
    }

    private fun cancelPending() {
        pending?.let { handler.removeCallbacks(it) }
        pending = null
        pendingKeys = emptySet()
    }

    /** One short buzz so you know the combo was recognised (there is no screen to show it on). */
    @Suppress("DEPRECATION")
    private fun buzz() {
        try {
            val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Throwable) {
        }
    }

    override fun onInterrupt() {
        cancelPending()
        down.clear()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        cancelPending()
        down.clear()
        return super.onUnbind(intent)
    }
}
