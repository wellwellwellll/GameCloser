package com.gamecloser.app

import android.app.Activity
import android.os.Bundle

/**
 * Invisible and silent. Fully force-stops the frontend chosen in Game Closer (or the "package" extra),
 * then kills Game Closer's own process the instant the command finishes. No notifications.
 * Add "Close App" as an app in your frontend.
 */
class CloseAppActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Killer.exitSoon(6000) // safety net in case a command hangs
        Killer.closeFrontend(applicationContext, intent.getStringExtra("package")) { _, _ ->
            Killer.exitSoon(0)
        }
        finishAndRemoveTask()
        overridePendingTransition(0, 0)
    }
}
