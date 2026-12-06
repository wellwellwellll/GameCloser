package com.gamecloser.app

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/**
 * Invisible activity. Add "Close App" as an app in your frontend.
 * Fully force-stops the frontend chosen in Game Closer (or the "package" extra if given).
 */
class CloseAppActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val explicit = intent.getStringExtra("package")
        Killer.closeFrontend(this, explicit) { msg ->
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            finishAndRemoveTask()
        }
    }
}
