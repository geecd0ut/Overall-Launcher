package com.overall.launcher

import android.accessibilityservice.AccessibilityService
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.LauncherApps
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast

/**
 * Owns the edge overlay windows. Used by either host:
 *  - [EdgeService] in standard mode (TYPE_APPLICATION_OVERLAY, needs "display over other apps"),
 *  - [OverallAccessibilityService] in accessibility mode (TYPE_ACCESSIBILITY_OVERLAY, no system notice).
 *
 * Each enabled edge gets one window. While idle it's a thin invisible strip; when touched it is
 * resized to full screen (keeping the same touch gesture) and the launcher is drawn; when the
 * finger lifts it shrinks back to a strip.
 *
 * The windows are hosted by a bare Dialog only because that's the public way to get a window
 * "background blur" (blurring whatever is behind the window, inside its own bounds). The
 * older blur-behind flag goes through the system's shared dim layer, and on some phones it
 * only showed up over Overall Launcher's own settings.
 */
class OverlayController(
    /** A context whose WindowManager can add [windowType] windows. */
    private val ctx: Context,
    private val windowType: Int,
) : LauncherView.Host, SharedPreferences.OnSharedPreferenceChangeListener {

    private val wm: WindowManager = ctx.getSystemService(WindowManager::class.java)
    private class Strip(val dialog: Dialog, val view: LauncherView)
    private val strips = HashMap<LauncherView.Side, Strip>()
    private val views get() = strips.mapValues { it.value.view }
    private val main = Handler(Looper.getMainLooper())
    private val prefs = ctx.app.prefs
    private val rebuildRunnable = Runnable { rebuild() }
    private val warmRunnable = Runnable { views.values.firstOrNull()?.prewarm() }
    private val appsChanged: () -> Unit = { scheduleWarm(0) }
    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = scheduleWarm(0)
    }
    private var started = false

    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) = scheduleRebuild()
        @Deprecated("Deprecated in Java")
        override fun onLowMemory() {}
    }

    fun start() {
        if (started) return
        started = true
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
        ctx.registerComponentCallbacks(configCallbacks)
        ctx.app.repo.addListener(appsChanged)
        ctx.registerReceiver(screenOn, IntentFilter(Intent.ACTION_SCREEN_ON), Context.RECEIVER_NOT_EXPORTED)
        rebuild()
    }

    fun stop() {
        if (!started) return
        started = false
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        ctx.unregisterComponentCallbacks(configCallbacks)
        ctx.app.repo.removeListener(appsChanged)
        try {
            ctx.unregisterReceiver(screenOn)
        } catch (e: Exception) {
        }
        main.removeCallbacks(rebuildRunnable)
        main.removeCallbacks(warmRunnable)
        removeAll()
    }

    /** Call from the host's own onConfigurationChanged too (fold/unfold, rotation). */
    fun onConfigurationChanged() = scheduleRebuild()

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (key == null) return
        when {
            key.startsWith("hs_") || key == "orientation" || key == "show_hotspots" -> scheduleRebuild()
            else -> {
                views.values.forEach { it.reloadStyle() }
                scheduleWarm(400)   // re-render icons in the new look before the next open
            }
        }
    }

    private fun scheduleWarm(delayMs: Long) {
        main.removeCallbacks(warmRunnable)
        main.postDelayed(warmRunnable, delayMs)
    }

    private fun scheduleRebuild() {
        main.removeCallbacks(rebuildRunnable)
        main.postDelayed(rebuildRunnable, 150)
    }

    private fun currentScreen() = Prefs.screenOf(ctx)

    private fun rebuild() {
        if (!started) return
        // Don't yank the window out from under an open launcher.
        if (views.values.any { it.isOpen }) {
            scheduleRebuild()
            return
        }
        removeAll()
        val orientation = ctx.resources.configuration.orientation
        when (prefs.orientation) {
            Prefs.ORIENT_PORTRAIT -> if (orientation != Configuration.ORIENTATION_PORTRAIT) return
            Prefs.ORIENT_LANDSCAPE -> if (orientation != Configuration.ORIENTATION_LANDSCAPE) return
        }
        val screen = currentScreen()
        prefs.noteScreen(screen)
        val hs = prefs.hotspot(screen)
        if (hs.leftOn) addStrip(LauncherView.Side.LEFT, hs)
        if (hs.rightOn) addStrip(LauncherView.Side.RIGHT, hs)
        scheduleWarm(0)
    }

    private fun addStrip(side: LauncherView.Side, hs: Hotspot) {
        val v = LauncherView(ctx, side, this)
        try {
            // Pass the theme straight in: Dialog(context) alone falls back to the system dialog
            // theme, whose (empty) title bar sat across the top and pushed the launcher down.
            val d = Dialog(ContextThemeWrapper(ctx, android.R.style.Theme_Translucent_NoTitleBar), android.R.style.Theme_Translucent_NoTitleBar)
            d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            d.setCancelable(false)
            d.setCanceledOnTouchOutside(false)
            d.setContentView(v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val w = d.window!!
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setDecorFitsSystemWindows(false)
            w.setWindowAnimations(0)
            w.attributes = stripParams(side, hs)
            // The dialog's built-in layout pads itself clear of the status and navigation bars,
            // which left the dimming short of the screen edges. The launcher wants the whole
            // screen, so swallow the insets and drop that padding.
            w.decorView.setOnApplyWindowInsetsListener { _, _ -> WindowInsets.CONSUMED }
            var parent = v.parent
            while (parent is android.view.View) {
                parent.fitsSystemWindows = false
                parent.setPadding(0, 0, 0, 0)
                parent = parent.parent
            }
            d.show()
            strips[side] = Strip(d, v)
        } catch (e: Exception) {
            Toast.makeText(ctx, "Overall Launcher couldn't add its edge strip: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun removeAll() {
        for (s in strips.values) {
            try {
                s.dialog.dismiss()
            } catch (e: Exception) {
            }
        }
        strips.clear()
    }

    private fun windowOf(v: LauncherView) = strips[v.side]?.takeIf { it.view === v }?.dialog?.window

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private fun baseParams(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
        title = "Overall Launcher"
    }

    private fun stripParams(side: LauncherView.Side, hs: Hotspot): WindowManager.LayoutParams {
        val metrics = wm.currentWindowMetrics
        val h = metrics.bounds.height()
        var top = (hs.top * h).toInt()
        var height = ((hs.bottom - hs.top) * h).toInt().coerceAtLeast(dp(48))
        // With gesture navigation Android only honors ~200dp of Back-gesture exclusion per
        // edge; anything past that still triggers Back on a quick swipe. Trim the strip to
        // that limit, centered on the range the user picked.
        val gestures = metrics.windowInsets.getInsets(WindowInsets.Type.systemGestures())
        val backZone = if (side == LauncherView.Side.LEFT) gestures.left else gestures.right
        val cap = dp(EXCLUSION_LIMIT_DP)
        if (backZone > 0 && height > cap) {
            top += (height - cap) / 2
            height = cap
        }
        return baseParams(dp(hs.widthDp), height).apply {
            gravity = Gravity.TOP or (if (side == LauncherView.Side.LEFT) Gravity.LEFT else Gravity.RIGHT)
            x = 0
            y = top
        }
    }

    // ---- LauncherView.Host ----

    override fun screenBounds(): Rect = wm.currentWindowMetrics.bounds

    override fun expand(v: LauncherView) {
        val w = windowOf(v) ?: return
        val p = baseParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
        }
        try {
            w.attributes = p
            // Blurs everything behind the (now full-screen) window. Android drops it to plain
            // dimming in battery saver and some power modes.
            w.setBackgroundBlurRadius(dp(prefs.blurDp))
        } catch (e: Exception) {
        }
    }

    override fun collapse(v: LauncherView) {
        val w = windowOf(v) ?: return
        try {
            w.setBackgroundBlurRadius(0)
            w.attributes = stripParams(v.side, prefs.hotspot(currentScreen()))
        } catch (e: Exception) {
        }
        // Background blur only reliably appears the first time a window grows to full screen,
        // so once the launcher has closed, swap in a fresh strip for next time (it takes a few
        // milliseconds, and waits if you're already swiping again).
        if (prefs.blurDp > 0) {
            main.removeCallbacks(rebuildRunnable)
            main.postDelayed(rebuildRunnable, 350)
        }
    }

    override fun launch(entry: AppEntry) {
        try {
            ctx.getSystemService(LauncherApps::class.java).startMainActivity(entry.component, entry.user, null, null)
        } catch (e: Exception) {
            Toast.makeText(ctx, "Couldn't open ${entry.label}", Toast.LENGTH_SHORT).show()
        }
    }

    /** Back / Home / Recents need Overall Launcher's accessibility service, whichever mode the overlay runs in. */
    override fun navAvailable(): Boolean = OverallAccessibilityService.instance != null

    override fun navAction(action: LauncherView.Nav) {
        val svc = OverallAccessibilityService.instance ?: return
        svc.performGlobalAction(
            when (action) {
                LauncherView.Nav.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
                LauncherView.Nav.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
                LauncherView.Nav.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            }
        )
    }

    companion object {
        const val EXCLUSION_LIMIT_DP = 196 // a hair under Android's 200dp to allow for rounding
    }
}
