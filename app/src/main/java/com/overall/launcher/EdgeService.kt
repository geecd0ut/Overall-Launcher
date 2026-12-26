package com.overall.launcher

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Display
import android.view.WindowManager
import com.overall.launcher.ui.MainActivity

/**
 * Standard mode: a foreground service that hosts the edge overlay using "display over other apps".
 * In accessibility mode it stops itself and [OverallAccessibilityService] hosts the overlay instead.
 */
class EdgeService : Service(), SharedPreferences.OnSharedPreferenceChangeListener {

    private var controller: OverlayController? = null
    private val prefs get() = app.prefs

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
        if (!Settings.canDrawOverlays(this) || prefs.overlayMode != Prefs.MODE_STANDARD) {
            stopSelf()
            return
        }
        val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val winCtx: Context = createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        controller = OverlayController(winCtx, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY).also { it.start() }
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        controller?.stop()
        controller = null
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onConfigurationChanged()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        if (key == "enabled" && !prefs.enabled) stopSelf()
        if (key == "overlay_mode" && prefs.overlayMode != Prefs.MODE_STANDARD) stopSelf()
    }

    private fun buildNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, App.CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Overall Launcher is ready")
            .setContentText("Swipe in from the screen edge to launch apps. Tap for settings.")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val NOTIF_ID = 1
    }
}
