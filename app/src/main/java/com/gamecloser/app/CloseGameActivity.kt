package com.gamecloser.app

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/**
 * Invisible: finishes immediately, the work runs in the background, then Game Closer's process exits
 * so it never stays on screen or in the frontend's list of running apps.
 * Add "Close Game" as an app in your frontend.
 * Optional extra: "package" = package name of the app to close (otherwise the saved selection is used).
 */
class CloseGameActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext
        Killer.closeGame(app, intent.getStringExtra("package")) { ok, msg ->
            if (ok) {
                Killer.exitSoon(100)
            } else {
                Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
                Killer.exitSoon(4000)
            }
        }
        finishAndRemoveTask()
        overridePendingTransition(0, 0)
    }
}
