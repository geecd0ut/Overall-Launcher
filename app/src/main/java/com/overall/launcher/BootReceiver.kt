package com.overall.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the launcher after a reboot (if enabled) and after the app is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> if (context.app.prefs.startOnBoot) context.startEdgeService()
            Intent.ACTION_MY_PACKAGE_REPLACED -> context.startEdgeService()
        }
    }
}
