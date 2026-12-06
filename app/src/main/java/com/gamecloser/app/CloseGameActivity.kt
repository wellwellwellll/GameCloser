package com.gamecloser.app

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/**
 * Invisible activity. Add "Close Game" as an app in your frontend.
 * Optional extra: "package" = package name of the game to close (otherwise auto-detected).
 */
class CloseGameActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val explicit = intent.getStringExtra("package")
        Killer.closeGame(this, explicit) { msg ->
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            // Land back in the frontend (started from a foreground activity, so it is allowed)
            Killer.frontend(this)
                ?.let { packageManager.getLaunchIntentForPackage(it) }
                ?.let { startActivity(it) }
            finishAndRemoveTask()
        }
    }
}
