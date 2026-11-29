package com.pulseboard.analytics.ui.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.pulseboard.analytics.MainActivity
import com.pulseboard.analytics.R
import com.pulseboard.analytics.data.api.NotificationDto

object Notifications {

    private const val CHANNEL_INSIGHTS = "pulseboard_insights"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_INSIGHTS,
            "Creator insights",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Milestones, view spikes, popular posts and revenue updates"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun post(context: Context, item: NotificationDto) {
        runCatching {
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) return
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                context,
                item.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_INSIGHTS)
                .setSmallIcon(R.drawable.ic_stat_pulse)
                .setContentTitle(item.title.ifBlank { "Pulseboard" })
                .setContentText(item.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(item.body))
                .setAutoCancel(true)
                .setContentIntent(pending)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            manager.notify(item.id.hashCode(), notification)
        }
    }
}
