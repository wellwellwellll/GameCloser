package com.gamecloser.app

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/**
 * Invisible: finishes immediately, the work runs in the background.
 * Add "Close Game" as an app in your frontend.
 * Optional extra: "package" = package name of the app to close (otherwise the saved selection is used).
 */
class CloseGameActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext
        Killer.closeGame(app, intent.getStringExtra("package")) { ok, msg ->
            // Silent on success; only speak up if something went wrong.
            if (!ok) Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
        }
        finishAndRemoveTask()
        overridePendingTransition(0, 0)
    }
}
