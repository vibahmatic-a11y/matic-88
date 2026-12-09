package com.example

import android.Manifest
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
import java.util.concurrent.ConcurrentHashMap

internal object VmNotificationHelper {

    const val CHANNEL_IMPORTANT_MESSAGES = "vmchat_important_messages"
    const val CHANNEL_IMPORTANT_UPDATES = "vmchat_important_updates"

    private val allowedCategories = setOf("message", "call", "update", "order")
    private val recentTags = ConcurrentHashMap<String, Long>()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val messagesChannel = NotificationChannel(
            CHANNEL_IMPORTANT_MESSAGES,
            context.getString(R.string.notif_channel_messages_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notif_channel_messages_desc)
            enableVibration(true)
        }

        val updatesChannel = NotificationChannel(
            CHANNEL_IMPORTANT_UPDATES,
            context.getString(R.string.notif_channel_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_updates_desc)
        }

        manager.createNotificationChannels(listOf(messagesChannel, updatesChannel))
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun isImportantCategory(category: String): Boolean {
        return allowedCategories.contains(category.trim().lowercase())
    }

    fun notifyImportant(
        context: Context,
        title: String,
        body: String,
        category: String = "message",
        tag: String = "",
    ): Boolean {
        val cleanCategory = category.trim().lowercase()
        if (!isImportantCategory(cleanCategory)) return false

        val cleanTitle = title.trim().take(80)
        val cleanBody = body.trim().take(240)
        if (cleanTitle.isBlank() || cleanBody.isBlank()) return false

        ensureChannels(context)
        if (!canPostNotifications(context)) return false

        val dedupKey = "${cleanCategory}|${tag.trim()}|$cleanTitle|$cleanBody"
        val now = System.currentTimeMillis()
        val lastAt = recentTags[dedupKey]
        if (lastAt != null && now - lastAt < 8_000L) {
            return false
        }
        recentTags[dedupKey] = now
        if (recentTags.size > 120) {
            val cutoff = now - 60_000L
            recentTags.entries.removeIf { it.value < cutoff }
        }

        val channelId = if (cleanCategory == "message" || cleanCategory == "call") {
            CHANNEL_IMPORTANT_MESSAGES
        } else {
            CHANNEL_IMPORTANT_UPDATES
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (tag.isNotBlank()) putExtra("vm_notif_tag", tag)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            (tag.ifBlank { cleanTitle }).hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val priority = if (cleanCategory == "message" || cleanCategory == "call") {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(cleanTitle)
            .setContentText(cleanBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(cleanBody))
            .setPriority(priority)
            .setCategory(
                when (cleanCategory) {
                    "call" -> NotificationCompat.CATEGORY_CALL
                    "message" -> NotificationCompat.CATEGORY_MESSAGE
                    else -> NotificationCompat.CATEGORY_STATUS
                }
            )
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        val notificationId = 3000 + ((tag.ifBlank { "${cleanCategory}_$cleanTitle" }).hashCode() and 0x0FFF)
        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
