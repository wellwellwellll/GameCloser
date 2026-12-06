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
import android.widget.Toast
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var shizukuStatus: TextView
    private lateinit var frontendLabel: TextView
    private lateinit var targetLabel: TextView
    private lateinit var fallbackButton: Button

    private val permListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        runOnUiThread { refresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            Shizuku.addRequestPermissionResultListener(permListener)
        } catch (_: Throwable) {
        }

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

        shizukuStatus = text("")
        button("1. Grant Shizuku permission") {
            if (ShizukuShell.ready()) {
                Toast.makeText(this, "Already granted", Toast.LENGTH_SHORT).show()
            } else {
                ShizukuShell.requestPermission(1001)
                if (ShizukuShell.state().startsWith("NOT RUNNING")) {
                    packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                        ?.let { startActivity(it) }
                        ?: Toast.makeText(this, "Install the Shizuku app first", Toast.LENGTH_LONG).show()
                }
            }
            refresh()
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
            Killer.closeGame(this, null) { _, msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
        }
        button("Test: close frontend app") {
            Killer.closeFrontend(this, null) { _, msg -> Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
        }

        text("Optional / advanced", 18f)
        fallbackButton = button("") {
            Killer.setSettingsFallback(this, !Killer.settingsFallback(this))
            refresh()
        }
        button("Accessibility settings (only for the fallback / auto-detect)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        text(
            "How to use:\n" +
                "- Install Shizuku, start it (Wireless debugging), then tap step 1 here. Rooted devices work without Shizuku.\n" +
                "- In your frontend, add two apps: \"Close Game\" and \"Close App\".\n" +
                "- \"Close Game\" silently force-stops the app from step 3 (remembered until you change it).\n" +
                "- \"Close App\" silently force-stops your frontend.\n" +
                "- Both are invisible and never open Settings or change your screens.\n\n" +
                "If your frontend is also your home launcher, Android may restart it right after Close App.\n\n" +
                "Intents for frontends that support them:\n" +
                "  com.gamecloser.app.CLOSE_GAME\n" +
                "  com.gamecloser.app.CLOSE_FRONTEND\n" +
                "  optional string extra \"package\" to target a specific app.",
            14f
        )
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(permListener)
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        shizukuStatus.text = "Shizuku: " + ShizukuShell.state()
        val fe = Killer.frontend(this)
        frontendLabel.text = "Frontend: " + (fe?.let { "${Killer.label(this, it)} ($it)" } ?: "not chosen")
        val tg = Killer.target(this)
        targetLabel.text = "App to close: " + (tg?.let { "${Killer.label(this, it)} ($it)" } ?: "Auto-detect running game")
        fallbackButton.text = "Settings-screen fallback (flashes Settings): " +
            if (Killer.settingsFallback(this)) "ON" else "OFF"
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
