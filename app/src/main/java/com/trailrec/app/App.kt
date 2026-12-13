package com.trailrec.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.trailrec.app.data.AppDatabase
import com.trailrec.app.data.AppSettings

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        AppDatabase.init(this)
        AppSettings.init(this)
        val nm = getSystemService(NotificationManager::class.java)
        val ch = NotificationChannel(CHANNEL_TRACKING, "轨迹记录", NotificationManager.IMPORTANCE_LOW).apply {
            description = "记录轨迹时显示的常驻通知"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    companion object {
        const val CHANNEL_TRACKING = "tracking"
    }
}
