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
    private lateinit var status: TextView
    private lateinit var frontendLabel: TextView
    private lateinit var targetLabel: TextView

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
        status = text("")
        button("1. Enable accessibility service") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        frontendLabel = text("")
        button("2. Choose your frontend app") {
            pickApp("Which app is your frontend?", offerAuto = false) { pkg ->
                Killer.prefs(this).edit().putString("frontend", pkg).apply()
            }
        }
        targetLabel = text("")
        button("3. Choose app to force close") {
            pickApp("Which app should \"Close Game\" close?", offerAuto = true) { pkg ->
                Killer.setTarget(this, pkg)
            }
        }
        button("Test: close selected app") {
            startActivity(Intent(this, CloseGameActivity::class.java))
        }
        button("Test: close frontend app") {
            startActivity(Intent(this, CloseAppActivity::class.java))
        }
        text(
            "How to use:\n" +
                "- In your frontend, add two apps: \"Close Game\" and \"Close App\" (both are in the app list).\n" +
                "- \"Close Game\" force-stops the app you chose in step 3 (or auto-detects the last running game if you chose Auto-detect). Your choice is remembered until you change it.\n" +
                "- \"Close App\" fully force-stops the frontend.\n\n" +
                "Rooted devices skip the accessibility step and use a real root force stop.\n\n" +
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
        status.text = if (KillerService.instance != null) {
            "Accessibility service: ON"
        } else {
            "Accessibility service: OFF (needed for a reliable close on non-rooted devices)"
        }
        val fe = Killer.frontend(this)
        frontendLabel.text = "Frontend: " + (fe?.let { "${Killer.label(this, it)} ($it)" } ?: "not chosen")
        val tg = Killer.target(this)
        targetLabel.text = "App to close: " + (tg?.let { "${Killer.label(this, it)} ($it)" } ?: "Auto-detect running game")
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
