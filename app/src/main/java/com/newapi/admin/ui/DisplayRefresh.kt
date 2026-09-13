package com.newapi.admin.ui

import android.app.Activity
import android.os.Build
import android.view.Display

/**
 * Ask the system for the highest refresh rate the panel supports at the current resolution.
 *
 * Many OEM builds (MIUI/HyperOS, ColorOS, …) keep third-party apps at 60 Hz unless the window
 * explicitly prefers a high-refresh display mode, which makes Compose scrolling look choppy on
 * 90/120/144 Hz screens even though the app itself renders every frame.
 */
fun Activity.requestHighestRefreshRate() {
    try {
        val display: Display = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else @Suppress("DEPRECATION") windowManager.defaultDisplay) ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        if (best.refreshRate <= current.refreshRate + 0.5f && best.modeId == current.modeId) return
        val attrs = window.attributes
        attrs.preferredDisplayModeId = best.modeId
        attrs.preferredRefreshRate = best.refreshRate
        window.attributes = attrs
    } catch (e: Exception) {
        // Purely a hint; never let it break startup.
    }
}
