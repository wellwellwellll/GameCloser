package com.gamecloser.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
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
    private lateinit var comboGameLabel: TextView
    private lateinit var comboFrontLabel: TextView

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

        comboGameLabel = text("")
        button("3. Record button code: Close Game") {
            recordCombo(Combo.GAME, "Close Game code")
        }

        comboFrontLabel = text("")
        button("4. Record button code: Close Frontend") {
            recordCombo(Combo.FRONT, "Close Frontend code")
        }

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
                "- Button codes (steps 3 and 4): while playing, enter the recorded buttons in order (no other button in between, under 3 seconds per press) to close the game or the frontend with no menu. You feel one short buzz when it is recognised. Needs the background watcher turned on.\n\n" +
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
        comboGameLabel.text = "Close Game code: " + Combo.label(Combo.get(this, Combo.GAME))
        comboFrontLabel.text = "Close Frontend code: " + Combo.label(Combo.get(this, Combo.FRONT))
        val enabled = Settings.Secure.getString(contentResolver, "enabled_accessibility_services")
            ?.contains("$packageName/") == true
        watchLabel.text = if (enabled) {
            "Background watcher: ON"
        } else {
            "Background watcher: OFF (turn on Game Closer in accessibility settings; on Android 13+ you may need App info > menu > Allow restricted settings first)"
        }
    }

    /**
     * Records a button code: press the buttons one after another, in order.
     * It saves by itself after 3 seconds without a press (or tap "Save now").
     */
    private fun recordCombo(key: String, title: String) {
        val seq = ArrayList<Int>()
        val handler = Handler(Looper.getMainLooper())
        lateinit var dialog: AlertDialog
        val hint = "Press the buttons one after another, in order. It saves after 3 seconds without a press.\n\n"

        fun saveIfValid() {
            if (seq.size >= Combo.MIN_LEN) {
                Combo.set(this, key, seq.toList())
            }
            refresh()
        }
        val autoSave = Runnable {
            if (seq.size >= Combo.MIN_LEN) {
                saveIfValid()
                dialog.dismiss()
            } else {
                seq.clear()
                dialog.setMessage(hint + "Use at least ${Combo.MIN_LEN} presses. Try again.")
            }
        }

        dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(hint + "(nothing pressed yet)")
            .setPositiveButton("Save now") { _, _ ->
                handler.removeCallbacks(autoSave)
                saveIfValid()
            }
            .setNeutralButton("Clear") { _, _ ->
                handler.removeCallbacks(autoSave)
                Combo.set(this, key, emptyList())
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnDismissListener { handler.removeCallbacks(autoSave) }
        dialog.setOnKeyListener { _, code, ev ->
            if (code == KeyEvent.KEYCODE_BACK) return@setOnKeyListener false // Back cancels
            if (ev.action == KeyEvent.ACTION_DOWN && ev.repeatCount == 0 && seq.size < Combo.MAX_LEN) {
                seq.add(code)
                dialog.setMessage(hint + Combo.label(seq))
                handler.removeCallbacks(autoSave)
                handler.postDelayed(autoSave, 3000)
            }
            true
        }
        dialog.show()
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
