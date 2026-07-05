package com.universal.messenger.notifications

import android.annotation.SuppressLint
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.app.Notification
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.universal.messenger.MainActivity

internal fun canPostNotificationForSdk(sdkInt: Int, permissionGranted: Boolean): Boolean =
    sdkInt < Build.VERSION_CODES.TIRAMISU || permissionGranted

object AwwalNotificationChannels {
    const val MESSAGE_DELIVERY = "awwal_message_delivery"
    const val AGENT_ACTIVITY = "awwal_agent_activity"
}

class AwwalNotificationCenter(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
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
        notificationManager.createNotificationChannels(listOf(delivery, activity))
    }

    fun canPostNotifications(): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        return canPostNotificationForSdk(Build.VERSION.SDK_INT, granted)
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
        notifySafely(NOTIFY_QUEUED, notification)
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
        notifySafely(NOTIFY_FAILED, notification)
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
        notifySafely(NOTIFY_RETRY, notification)
    }

    @SuppressLint("MissingPermission")
    private fun notifySafely(id: Int, notification: Notification) {
        if (!canPostNotifications()) return
        runCatching { manager.notify(id, notification) }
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

        fun from(context: Context): AwwalNotificationCenter = AwwalNotificationCenter(context.applicationContext)
    }
}
