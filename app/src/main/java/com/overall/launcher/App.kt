package com.overall.launcher

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import com.overall.launcher.ui.MainActivity

class App : Application() {

    lateinit var prefs: Prefs
        private set
    lateinit var repo: AppRepository
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        Fonts.adoptBuiltInGoogleSans(prefs)
        prefs.sp.edit().remove("diag_last").apply()   // left over from the 0.20–0.21 diagnostic builds
        repo = AppRepository(this)
        createChannels()
        watchPackages()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Keep the icons through ordinary "you're in the background" trims: dropping them is
        // what made the launcher slow to draw after a while unused. Only give some back when
        // the phone is genuinely short of memory.
        if (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_COMPLETE) repo.trimCaches()
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, "Launcher running", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Keeps the edge launcher available. You can turn this notification off."
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_NEW_APPS, "New apps", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Tells you which category a newly installed app went into."
            }
        )
    }

    private fun watchPackages() {
        val la = getSystemService(LauncherApps::class.java)
        la.registerCallback(object : LauncherApps.Callback() {
            override fun onPackageAdded(packageName: String, user: UserHandle) {
                repo.refresh()
                repo.notifyChanged()
                if (prefs.notifyNewApps) announceNewApp(packageName, user)
            }

            override fun onPackageRemoved(packageName: String, user: UserHandle) = changed()
            override fun onPackageChanged(packageName: String, user: UserHandle) = changed()
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed()
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = changed()

            private fun changed() {
                repo.refresh()
                repo.notifyChanged()
            }
        }, Handler(Looper.getMainLooper()))
    }

    private fun announceNewApp(pkg: String, user: UserHandle) {
        val nm = getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return
        val entry = repo.allApps().firstOrNull { it.packageName == pkg && it.user == user } ?: return
        val cat = repo.categoryName(repo.categoryOf(entry))
        val pi = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_PAGE, "APPS"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, CH_NEW_APPS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("${entry.label} → $cat")
            .setContentText("Tap to move it somewhere else.")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            nm.notify(pkg.hashCode(), n)
        } catch (e: SecurityException) {
            // Notification permission not granted; nothing to do.
        }
    }

    companion object {
        const val CH_SERVICE = "service"
        const val CH_NEW_APPS = "new_apps"
    }
}

val Context.app: App get() = applicationContext as App

/**
 * Starts the standard-mode overlay service if the user has it enabled and granted the overlay
 * permission. In accessibility mode the accessibility service hosts the overlay instead.
 */
fun Context.startEdgeService(): Boolean {
    if (app.prefs.overlayMode == Prefs.MODE_ACCESSIBILITY) {
        stopEdgeService()
        return OverallAccessibilityService.instance != null
    }
    if (!app.prefs.enabled || !Settings.canDrawOverlays(this)) return false
    return try {
        startForegroundService(Intent(this, EdgeService::class.java))
        true
    } catch (e: Exception) {
        false
    }
}

fun Context.stopEdgeService() {
    stopService(Intent(this, EdgeService::class.java))
}
