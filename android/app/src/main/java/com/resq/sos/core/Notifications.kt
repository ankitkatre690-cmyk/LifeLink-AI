package com.resq.sos.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.content.getSystemService

object Channels {
    const val CRASH = "resq.crash"
    const val VOICE = "resq.voice"
    const val ALERTS = "resq.alerts"
    const val TRACKING = "resq.tracking"
}

object Notifications {

    fun createChannels(context: Context) {
        val manager = context.getSystemService<NotificationManager>() ?: return

        fun channel(id: String, name: String, importance: Int, description: String) {
            manager.createNotificationChannel(
                NotificationChannel(id, name, importance).apply { this.description = description },
            )
        }

        channel(Channels.CRASH, "Crash detection", NotificationManager.IMPORTANCE_HIGH, "Impact detected — countdown before the SOS is sent")
        channel(Channels.VOICE, "Women safety listening", NotificationManager.IMPORTANCE_LOW, "Armed and listening for the safety keyword")
        channel(Channels.ALERTS, "Emergency alerts", NotificationManager.IMPORTANCE_HIGH, "Alert delivery and delivery failures")
        channel(Channels.TRACKING, "Live location sharing", NotificationManager.IMPORTANCE_LOW, "Sharing your location while an alert is open")
    }
}
