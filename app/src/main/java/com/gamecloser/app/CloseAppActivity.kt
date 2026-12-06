package com.gamecloser.app

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/**
 * Invisible: finishes immediately, the work runs in the background, then Game Closer's process exits.
 * Add "Close App" as an app in your frontend. Fully force-stops the frontend chosen in Game Closer
 * (or the "package" extra if given).
 */
class CloseAppActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext
        Killer.closeFrontend(app, intent.getStringExtra("package")) { ok, msg ->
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
