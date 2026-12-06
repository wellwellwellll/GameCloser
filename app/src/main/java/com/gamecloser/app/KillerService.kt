package com.gamecloser.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * 1) Remembers which game was last in the foreground.
 * 2) Performs a real "Force stop" by driving the system's App Info screen.
 */
class KillerService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: KillerService? = null

        // Button labels for common languages. Add yours if Force stop is not found.
        private val FORCE_STOP = listOf(
            "Force stop", "Forcer l'arrêt", "Beenden erzwingen", "Forzar detención",
            "Forçar paragem", "Forçar parada", "Arrêter", "Принудительно остановить",
            "強制停止", "강제 종료", "强行停止", "Forza arresto", "Zatrzymaj"
        )
        private val CONFIRM = listOf("OK", "Force stop", "Forcer l'arrêt", "Beenden", "Forzar", "确定", "確定", "확인")
    }

    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var busy = false

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (busy || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (Killer.isCandidate(this, pkg)) Killer.lastForeground = pkg
    }

    fun forceStopViaSettings(pkg: String, cb: (Boolean) -> Unit) {
        busy = true
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )

        var tries = 0
        var clickedForceStop = false

        val step = object : Runnable {
            override fun run() {
                tries++
                var finished = false
                var ok = false
                val root = rootInActiveWindow
                if (root != null) {
                    if (!clickedForceStop) {
                        val btn = findClickable(root, FORCE_STOP)
                        if (btn != null) {
                            if (!btn.isEnabled) {
                                // Greyed out = app is already stopped
                                finished = true
                                ok = true
                            } else {
                                btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                                clickedForceStop = true
                            }
                        }
                    } else {
                        val dialogBtn = root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull()
                            ?: findClickable(root, CONFIRM)
                        if (dialogBtn != null) {
                            dialogBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            finished = true
                            ok = true
                        }
                    }
                }
                when {
                    finished -> handler.postDelayed({
                        performGlobalAction(GLOBAL_ACTION_BACK) // leave Settings
                        busy = false
                        cb(ok)
                    }, 400)
                    tries > 30 -> {
                        performGlobalAction(GLOBAL_ACTION_BACK)
                        busy = false
                        cb(false)
                    }
                    else -> handler.postDelayed(this, 300)
                }
            }
        }
        handler.postDelayed(step, 600)
    }

    private fun findClickable(root: AccessibilityNodeInfo, labels: List<String>): AccessibilityNodeInfo? {
        for (label in labels) {
            for (node in root.findAccessibilityNodeInfosByText(label)) {
                var n: AccessibilityNodeInfo? = node
                while (n != null && !n.isClickable) n = n.parent
                if (n != null) return n
            }
        }
        return null
    }
}
