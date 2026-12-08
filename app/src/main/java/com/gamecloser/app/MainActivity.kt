package com.gamecloser.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var accessLabel: TextView
    private lateinit var frontendLabel: TextView
    private lateinit var targetLabel: TextView
    private lateinit var watchLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        fun text(t: String, size: Float = 16f) = TextView(this).apply {
            text = t
            textSize = size
            setPadding(0, pad / 2, 0, pad / 2)
            root.addView(this, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        fun button(t: String, onClick: () -> Unit) = Button(this).apply {
            text = t
            setOnClickListener { onClick() }
            root.addView(this, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        text("Game Closer", 26f)
        accessLabel = text("")

        frontendLabel = text("")
        button("1. Choose your frontend app") {
            pickApp("Which app is your frontend?", offerAuto = false) { pkg ->
                if (pkg != null) Killer.setFrontend(this, pkg)
            }
        }

        targetLabel = text("")
        button("2. Choose app to force close") {
            pickApp("Which app should \"Close Game\" close?", offerAuto = true) { pkg ->
                Killer.setTarget(this, pkg)
            }
        }

        text(
            "Button codes (face buttons, enter in order while playing; needs the background watcher ON):\n" +
                "  Close Game: X X B B Y A Y A B A Y X\n" +
                "  Close Frontend: B A Y X X X B B Y A Y A\n" +
                "(the Up Up Down Down Left Right Left Right pattern typed on the face buttons: Up=X, Down=B, Left=Y, Right=A)",
            14f
        )

        watchLabel = text("")
        button("Enable background watcher (needed for auto-detect and button codes)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        button("Close selected app now") {
            Killer.closeGame(this, null) { _, _ ->
                finishAndRemoveTask()
                Killer.exitNow()
            }
        }
        button("Close frontend now") {
            Killer.closeFrontend(this, null) { _, _ ->
                finishAndRemoveTask()
                Killer.exitNow()
            }
        }

        button("Diagnostics (shows what the last close did)") {
            Thread {
                val report = Killer.diagnostics(this)
                runOnUiThread {
                    val tv = TextView(this).apply {
                        text = report
                        textSize = 12f
                        setTextIsSelectable(true)
                        setPadding(pad, pad, pad, pad)
                    }
                    AlertDialog.Builder(this)
                        .setTitle("Diagnostics")
                        .setView(ScrollView(this).apply { addView(tv) })
                        .setPositiveButton("OK", null)
                        .show()
                }
            }.start()
        }

        text(
            "How to use:\n" +
                "- In your frontend, add two apps: \"Close Game\" and \"Close App\".\n" +
                "- \"Close Game\" silently force-stops the app from step 2 (remembered until you change it).\n" +
                "- \"Close App\" silently force-stops your frontend.\n" +
                "- Both are invisible, never open Settings, and Game Closer exits right after.\n" +
                "- Button codes: while playing, enter the face-button code listed above in order (no other gamepad button in between, under 3 seconds per press) to close the game or the frontend with no menu. You feel one short buzz when it is recognised. Needs the background watcher turned on.\n\n" +
                "Works on AYN Odin/Thor firmware with no setup, or on any rooted device.\n" +
                "If your frontend is also your home launcher, Android may restart it right after Close App.\n\n" +
                "Intents for frontends that support them:\n" +
                "  com.gamecloser.app.CLOSE_GAME\n" +
                "  com.gamecloser.app.CLOSE_FRONTEND\n" +
                "  optional string extra \"package\" to target a specific app.",
            14f
        )
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        accessLabel.text = "Privileged access: " + Killer.accessState()
        val fe = Killer.frontend(this)
        frontendLabel.text = "Frontend: " + (fe?.let { "${Killer.label(this, it)} ($it)" } ?: "not chosen")
        val tg = Killer.target(this)
        targetLabel.text = "App to close: " + (tg?.let { "${Killer.label(this, it)} ($it)" } ?: "Auto-detect running game")
        val enabled = Settings.Secure.getString(contentResolver, "enabled_accessibility_services")
            ?.contains("$packageName/") == true
        watchLabel.text = if (enabled) {
            "Background watcher: ON"
        } else {
            "Background watcher: OFF (turn on Game Closer in accessibility settings; on Android 13+ you may need App info > menu > Allow restricted settings first)"
        }
    }

    /** Shows a list of launchable apps. [onPick] gets the package, or null if "Auto-detect" was chosen. */
    @Suppress("DEPRECATION")
    private fun pickApp(title: String, offerAuto: Boolean, onPick: (String?) -> Unit) {
        val pm = packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(i, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }

        val labels = ArrayList<String>()
        if (offerAuto) labels.add("Auto-detect running game")
        labels.addAll(apps.map { it.second })

        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, which ->
                if (offerAuto && which == 0) onPick(null)
                else onPick(apps[if (offerAuto) which - 1 else which].first)
                refresh()
            }
            .show()
    }
}
