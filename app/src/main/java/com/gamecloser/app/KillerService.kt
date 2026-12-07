package com.gamecloser.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Detection only: remembers which apps were last in the foreground so "Close Game" can
 * auto-detect the running game. It never clicks or changes anything on screen.
 * Runs in its own process (":watch") so Game Closer exiting after a close doesn't stop it.
 */
class KillerService : AccessibilityService() {
    private val skip = setOf("com.android.systemui", "com.android.settings", "android")

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg in skip) return
        // Only real launchable apps (skips keyboards, overlays, system dialogs)
        if (packageManager.getLaunchIntentForPackage(pkg) == null) return
        RecentFg.touch(this, pkg)
    }

    override fun onInterrupt() {}
}
