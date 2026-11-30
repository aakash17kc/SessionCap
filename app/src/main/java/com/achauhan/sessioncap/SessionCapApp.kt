package com.achauhan.sessioncap

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.achauhan.sessioncap.data.Store

class SessionCapApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(CH_STATUS, "Running", NotificationManager.IMPORTANCE_MIN).apply {
                    setShowBadge(false)
                },
                NotificationChannel(CH_ALERTS, "Session alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
            )
        )
    }

    companion object {
        const val CH_STATUS = "status"
        const val CH_ALERTS = "alerts"
    }
}
