package com.universal.messenger.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.universal.messenger.MainActivity

object AwwalNotificationChannels {
    const val MESSAGE_DELIVERY = "awwal_message_delivery"
    const val AGENT_ACTIVITY = "awwal_agent_activity"
    const val APP_UPDATES = "awwal_app_updates"
}

class AwwalNotificationCenter(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        val notificationManager = context.getSystemService(NotificationManager::class.java) ?: return
        val delivery = NotificationChannel(
            AwwalNotificationChannels.MESSAGE_DELIVERY,
            "Message delivery",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Failed sends and offline retry updates."
        }
        val activity = NotificationChannel(
            AwwalNotificationChannels.AGENT_ACTIVITY,
            "Agent activity",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Background agent responses when chat is not open."
        }
        val updates = NotificationChannel(
            AwwalNotificationChannels.APP_UPDATES,
            "App updates",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Android confirmation needed to finish an Awwal update."
        }
        notificationManager.createNotificationChannels(listOf(delivery, activity, updates))
    }

    fun canPostNotifications(): Boolean {
        val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        return permissionGranted && manager.areNotificationsEnabled()
    }

    fun notifyMessageQueued(agentName: String, preview: String) {
        if (!canPostNotifications()) return
        val content = preview.take(120).ifBlank { "Message queued for retry" }
        val notification = NotificationCompat.Builder(context, AwwalNotificationChannels.MESSAGE_DELIVERY)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Message queued · $agentName")
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()
        postNotification(NOTIFY_QUEUED, notification)
    }

    fun notifyMessageFailed(agentName: String, preview: String) {
        if (!canPostNotifications()) return
        val content = preview.take(120).ifBlank { "Message failed to send" }
        val notification = NotificationCompat.Builder(context, AwwalNotificationChannels.MESSAGE_DELIVERY)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Send failed · $agentName")
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()
        postNotification(NOTIFY_FAILED, notification)
    }

    fun notifyRetryScheduled(count: Int) {
        if (!canPostNotifications() || count <= 0) return
        val label = if (count == 1) "1 message" else "$count messages"
        val notification = NotificationCompat.Builder(context, AwwalNotificationChannels.MESSAGE_DELIVERY)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Retry scheduled")
            .setContentText("WorkManager will retry $label when the network is available.")
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()
        postNotification(NOTIFY_RETRY, notification)
    }

    fun notifyUpdateConfirmation(confirmation: Intent): Boolean {
        if (!canPostNotifications()) return false
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFY_UPDATE_CONFIRMATION,
            confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, AwwalNotificationChannels.APP_UPDATES)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Finish updating Awwal")
            .setContentText("Android needs your confirmation to install the verified update.")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        return try {
            manager.notify(NOTIFY_UPDATE_CONFIRMATION, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun cancelUpdateConfirmation() {
        manager.cancel(NOTIFY_UPDATE_CONFIRMATION)
    }

    private fun postNotification(id: Int, notification: Notification) {
        if (!canPostNotifications()) return
        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // Notification permission can be revoked between the preflight check and notify().
        }
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val NOTIFY_QUEUED = 4101
        private const val NOTIFY_FAILED = 4102
        private const val NOTIFY_RETRY = 4103
        private const val NOTIFY_UPDATE_CONFIRMATION = 4104

        fun from(context: Context): AwwalNotificationCenter = AwwalNotificationCenter(context.applicationContext)
    }
}
