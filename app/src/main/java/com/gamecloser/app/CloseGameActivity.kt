package com.gamecloser.app

import android.app.Activity
import android.os.Bundle

/**
 * Invisible and silent. Runs the close in the background and kills Game Closer's own process the
 * instant the command finishes, so it never stays over your frontend. No notifications.
 * Add "Close Game" as an app in your frontend.
 * Optional extra: "package" = package name of the app to close (otherwise the saved selection is used).
 */
class CloseGameActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Killer.exitSoon(6000) // safety net in case a command hangs
        Killer.bringFrontendToFront(this) // frontend over the game BEFORE it is killed
        Killer.closeGame(applicationContext, intent.getStringExtra("package")) { _, _ ->
            Killer.exitNow()
        }
        finishAndRemoveTask()
        overridePendingTransition(0, 0)
    }
}
