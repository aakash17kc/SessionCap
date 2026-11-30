package com.achauhan.sessioncap.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class AppEntry(val pkg: String, val label: String)

object Apps {
    private val labels = HashMap<String, String>()
    private val icons = LruCache<String, ImageBitmap>(48)

    fun label(context: Context, pkg: String): String = synchronized(labels) {
        labels.getOrPut(pkg) {
            val pm = context.packageManager
            try {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                pkg
            }
        }
    }

    fun cachedIcon(pkg: String): ImageBitmap? = icons.get(pkg)

    fun icon(context: Context, pkg: String): ImageBitmap? = icons.get(pkg) ?: try {
        context.packageManager.getApplicationIcon(pkg).toBitmap(128, 128).asImageBitmap().also { icons.put(pkg, it) }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    fun launchable(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .map { AppEntry(it, label(context, it)) }
            .sortedBy { it.label.lowercase() }
    }
}
