package com.achauhan.sessioncap.data

import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.os.Process
import android.provider.Settings

enum class Perm(val title: String, val body: String) {
    USAGE("Usage access", "Needed to see which app is open. Usage data never leaves this phone."),
    OVERLAY("Display over other apps", "Needed to show the block screen."),
    NOTIFICATIONS("Notifications", "For the 5-minute warning."),
    BATTERY("Unrestricted battery", "Stops One UI from putting SessionCap to sleep. Open App info → Battery → Unrestricted."),
}

object Perms {
    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    fun missing(context: Context): List<Perm> = buildList {
        if (!hasUsageAccess(context)) add(Perm.USAGE)
        if (!Settings.canDrawOverlays(context)) add(Perm.OVERLAY)
        if (!context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) add(Perm.NOTIFICATIONS)
        if (!context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)) {
            add(Perm.BATTERY)
        }
    }

    fun openSettings(context: Context, perm: Perm) {
        val pkgUri = Uri.fromParts("package", context.packageName, null)
        val intent = when (perm) {
            Perm.USAGE -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, pkgUri)
            Perm.OVERLAY -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri)
            Perm.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            Perm.BATTERY -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(intent.action))
        }
    }
}
