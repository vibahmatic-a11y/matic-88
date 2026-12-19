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
    const val CHANNEL_IMPORTANT_MESSAGES_SILENT = "vmchat_important_messages_silent"
    const val CHANNEL_IMPORTANT_UPDATES = "vmchat_important_updates"

    private val allowedCategories = setOf("message", "call", "update", "order")
    private val recentTags = ConcurrentHashMap<String, Long>()
    @Volatile var soundEnabled: Boolean = true
        private set
    @Volatile var showPreview: Boolean = true
        private set
    @Volatile var mutedChatIds: Set<String> = emptySet()
        private set

    fun updateNotificationPrefs(sound: Boolean, preview: Boolean, mutedIds: Set<String>) {
        soundEnabled = sound
        showPreview = preview
        mutedChatIds = mutedIds.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun isChatMuted(chatId: String): Boolean {
        val clean = chatId.trim()
        return clean.isNotEmpty() && mutedChatIds.contains(clean)
    }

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

        val silentMessagesChannel = NotificationChannel(
            CHANNEL_IMPORTANT_MESSAGES_SILENT,
            "${context.getString(R.string.notif_channel_messages_name)} (Silent)",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_messages_desc)
            setSound(null, null)
            enableVibration(false)
        }

        val updatesChannel = NotificationChannel(
            CHANNEL_IMPORTANT_UPDATES,
            context.getString(R.string.notif_channel_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notif_channel_updates_desc)
        }

        manager.createNotificationChannels(listOf(messagesChannel, silentMessagesChannel, updatesChannel))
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

        val cleanTag = tag.trim()
        if (cleanCategory == "message" && cleanTag.startsWith("chat_")) {
            val chatId = cleanTag.removePrefix("chat_")
            if (isChatMuted(chatId)) return false
        }

        val cleanTitle = title.trim().take(80)
        val rawBody = body.trim().take(240)
        if (cleanTitle.isBlank() || rawBody.isBlank()) return false
        val cleanBody = if (cleanCategory == "message" && !showPreview) "New message" else rawBody

        ensureChannels(context)
        if (!canPostNotifications(context)) return false

        val dedupKey = "${cleanCategory}|$cleanTag|$cleanTitle|$rawBody"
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

        val channelId = when {
            cleanCategory == "call" -> CHANNEL_IMPORTANT_MESSAGES
            cleanCategory == "message" && soundEnabled -> CHANNEL_IMPORTANT_MESSAGES
            cleanCategory == "message" -> CHANNEL_IMPORTANT_MESSAGES_SILENT
            else -> CHANNEL_IMPORTANT_UPDATES
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (cleanTag.isNotBlank()) putExtra("vm_notif_tag", cleanTag)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            (cleanTag.ifBlank { cleanTitle }).hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val priority = when {
            cleanCategory == "call" -> NotificationCompat.PRIORITY_HIGH
            cleanCategory == "message" && soundEnabled -> NotificationCompat.PRIORITY_HIGH
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

        val builder = NotificationCompat.Builder(context, channelId)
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

        if (cleanCategory == "message" && !soundEnabled) {
            builder.setSilent(true)
        }

        val notification = builder.build()

        val notificationId = 3000 + ((cleanTag.ifBlank { "${cleanCategory}_$cleanTitle" }).hashCode() and 0x0FFF)
        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
