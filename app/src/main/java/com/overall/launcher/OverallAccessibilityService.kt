package com.overall.launcher

import android.accessibilityservice.AccessibilityService
import android.content.SharedPreferences
import android.content.res.Configuration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Optional accessibility service. It does two things, and nothing else:
 *  - in accessibility mode, it hosts the edge overlay (accessibility overlays don't get
 *    Android's "displaying over other apps" notice),
 *  - in either mode, it lets the nav arc press Back, Home and Recents.
 * It doesn't read screen content; the event filter is set to the bare minimum.
 */
class OverallAccessibilityService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {

    private var controller: OverlayController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        app.prefs.sp.registerOnSharedPreferenceChangeListener(this)
        applyMode()
    }

    private fun applyMode() {
        val want = app.prefs.enabled && app.prefs.overlayMode == Prefs.MODE_ACCESSIBILITY
        if (want && controller == null) {
            stopEdgeService()
            controller = OverlayController(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY).also { it.start() }
        } else if (!want && controller != null) {
            controller?.stop()
            controller = null
            startEdgeService()
        }
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (key == "overlay_mode" || key == "enabled") applyMode()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onConfigurationChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        cleanUp()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanUp()
        super.onDestroy()
    }

    private fun cleanUp() {
        if (instance === this) instance = null
        app.prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        controller?.stop()
        controller = null
    }

    companion object {
        @Volatile
        var instance: OverallAccessibilityService? = null
            private set
    }
}
