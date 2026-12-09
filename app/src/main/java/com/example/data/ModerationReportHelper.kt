package com.example.data

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ExtractedMediaInfo(
    val hasMedia: Boolean,
    val mediaType: String,
    val mediaRef: String,
    val fileName: String,
    val isInlineImageDataUri: Boolean,
    val isRemoteUrl: Boolean,
    val isLocalDeviceOnly: Boolean,
)

data class UserChatPartnerItem(
    val chatId: String,
    val room: CloudChatRoom,
    val partnerUids: List<String>,
    val partnerTitle: String,
    val partnerSubtitle: String,
    val lastMessagePreview: String,
    val lastMessageAtMs: Long,
)

object ModerationReportHelper {

    private val MEDIA_TYPES = setOf("image", "video", "audio", "audio_clip", "file", "sticker")
    private const val MAX_CLIPBOARD_CHARS = 450_000

    fun extractReadableMessageBody(
        rawBody: String,
        mediaUrl: String,
        deletedForAll: Boolean,
    ): String {
        val trimmed = rawBody.trim()
        val decodedBody = if (trimmed.startsWith("{")) {
            try {
                val obj = JSONObject(trimmed)
                val txt = obj.optString("text", "").trim()
                val caption = obj.optString("caption", "").trim()
                val question = obj.optString("question", "").trim()
                val title = obj.optString("title", "").trim()
                val fileName = obj.optString("fileName", obj.optString("name", "")).trim()
                when {
                    txt.isNotEmpty() -> txt
                    caption.isNotEmpty() -> caption
                    question.isNotEmpty() -> "Poll: $question"
                    title.isNotEmpty() -> "Event: $title"
                    fileName.isNotEmpty() -> "File: $fileName"
                    else -> ""
                }
            } catch (_: Exception) {
                ""
            }
        } else if (trimmed.startsWith("data:")) {
            ""
        } else {
            trimmed.take(2000)
        }

        if (deletedForAll) {
            return if (decodedBody.isNotBlank() && decodedBody != "This message was deleted") {
                "[Deleted for everyone] $decodedBody"
            } else {
                "[Deleted for everyone]"
            }
        }
        if (decodedBody.isNotBlank()) return decodedBody
        return if (mediaUrl.isNotBlank()) "[Media attachment]" else "[Empty]"
    }

    fun extractMediaInfo(msg: CloudChatMessage): ExtractedMediaInfo {
        val cleanType = msg.type.trim().lowercase()
        var resolvedRef = msg.mediaUrl.trim()
        var resolvedName = ""

        val trimmedBody = msg.body.trim()
        if (trimmedBody.startsWith("{")) {
            try {
                val obj = JSONObject(trimmedBody)
                if (resolvedRef.isBlank()) {
                    resolvedRef = obj.optString("mediaUrl", "")
                        .ifBlank { obj.optString("url", "") }
                        .ifBlank { obj.optString("src", "") }
                        .ifBlank { obj.optString("dataUrl", "") }
                        .trim()
                }
                resolvedName = obj.optString("fileName", obj.optString("name", "")).trim()
            } catch (_: Exception) {
            }
        } else if (resolvedRef.isBlank() && trimmedBody.startsWith("data:")) {
            resolvedRef = trimmedBody
        }

        val hasMedia = cleanType in MEDIA_TYPES || resolvedRef.isNotBlank()
        val isInlineImage = resolvedRef.startsWith("data:image/", ignoreCase = true)
        val isRemote = resolvedRef.startsWith("https://", ignoreCase = true) ||
            resolvedRef.startsWith("http://", ignoreCase = true)
        val isLocal = resolvedRef.startsWith("local-", ignoreCase = true)

        return ExtractedMediaInfo(
            hasMedia = hasMedia,
            mediaType = cleanType.ifBlank { if (isInlineImage) "image" else "text" },
            mediaRef = resolvedRef,
            fileName = resolvedName,
            isInlineImageDataUri = isInlineImage,
            isRemoteUrl = isRemote,
            isLocalDeviceOnly = isLocal,
        )
    }

    fun resolveUserDisplayName(
        uid: String,
        usersById: Map<String, UserProfile>,
        directoryById: Map<String, DirectoryUser>,
        activitiesById: Map<String, UserActivityRecord> = emptyMap(),
    ): String {
        val cleanUid = uid.trim()
        val profile = usersById[cleanUid]
        val dir = directoryById[cleanUid]
        val act = activitiesById[cleanUid]
        return profile?.displayName?.takeIf { it.isNotBlank() }
            ?: dir?.displayName?.takeIf { it.isNotBlank() }
            ?: act?.displayName?.takeIf { it.isNotBlank() }
            ?: profile?.email?.takeIf { it.isNotBlank() }
            ?: profile?.phoneNumber?.takeIf { it.isNotBlank() }
            ?: cleanUid.take(10).ifBlank { "VM User" }
    }

    fun resolveUserIdentityLine(
        uid: String,
        usersById: Map<String, UserProfile>,
        directoryById: Map<String, DirectoryUser>,
    ): String {
        val cleanUid = uid.trim()
        val profile = usersById[cleanUid]
        val dir = directoryById[cleanUid]
        val name = resolveUserDisplayName(cleanUid, usersById, directoryById)
        val parts = mutableListOf<String>()
        profile?.email?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        profile?.phoneNumber?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        dir?.username?.takeIf { it.isNotBlank() }?.let { parts.add("@$it") }
        parts.add("UID:$cleanUid")
        return "$name (${parts.joinToString(" | ")})"
    }

    fun buildUserPartners(
        targetUserId: String,
        chats: List<CloudChatRoom>,
        usersById: Map<String, UserProfile>,
        directoryById: Map<String, DirectoryUser>,
        activitiesById: Map<String, UserActivityRecord> = emptyMap(),
    ): List<UserChatPartnerItem> {
        val cleanTarget = targetUserId.trim()
        return chats
            .filter { room -> room.memberIds.contains(cleanTarget) }
            .sortedByDescending { it.sortTimestampMs() }
            .map { room ->
                val roomId = room.chatId.ifBlank { room.id }
                val others = room.memberIds.filter { it != cleanTarget }
                val effectivePartners = if (others.isNotEmpty()) others else room.memberIds

                val title: String
                val subtitle: String
                if (room.type == "direct") {
                    val peerUid = effectivePartners.firstOrNull().orEmpty()
                    val peerProfile = usersById[peerUid]
                    val peerDir = directoryById[peerUid]
                    title = if (peerUid.isBlank() || (others.isEmpty() && room.memberIds.contains(cleanTarget))) {
                        "Saved / Self Chat"
                    } else {
                        resolveUserDisplayName(peerUid, usersById, directoryById, activitiesById)
                    }
                    subtitle = buildList {
                        peerProfile?.email?.takeIf { it.isNotBlank() }?.let { add(it) }
                        peerProfile?.phoneNumber?.takeIf { it.isNotBlank() }?.let { add(it) }
                        peerDir?.username?.takeIf { it.isNotBlank() }?.let { add("@$it") }
                        if (peerUid.isNotBlank()) add("UID: $peerUid")
                    }.joinToString(" · ")
                } else {
                    val memberNames = effectivePartners.map { mid ->
                        resolveUserDisplayName(mid, usersById, directoryById, activitiesById)
                    }
                    title = "${room.type.uppercase()}: ${room.title.ifBlank { "Untitled Room" }}"
                    subtitle = "Members (${room.memberIds.size}): ${memberNames.joinToString(", ")}"
                }

                val lastPreview = buildString {
                    if (room.lastSenderName.isNotBlank()) append("${room.lastSenderName}: ")
                    append(room.lastMessageText.ifBlank { "No recent preview" })
                }

                UserChatPartnerItem(
                    chatId = roomId,
                    room = room,
                    partnerUids = effectivePartners,
                    partnerTitle = title,
                    partnerSubtitle = subtitle,
                    lastMessagePreview = lastPreview,
                    lastMessageAtMs = room.sortTimestampMs(),
                )
            }
    }

    fun summarizeMediaRefForText(media: ExtractedMediaInfo): String {
        if (!media.hasMedia) return ""
        val ref = media.mediaRef
        val prefix = buildString {
            append("[MEDIA type=${media.mediaType}")
            if (media.fileName.isNotBlank()) append(" file=${media.fileName}")
            append("] ")
        }
        return when {
            ref.isBlank() -> "${prefix}No remote URL recorded"
            ref.startsWith("data:", ignoreCase = true) -> {
                val mime = ref.substringAfter("data:", "").substringBefore(';').ifBlank { "binary" }
                val approxKb = (ref.length * 3) / 4096
                "${prefix}Inline $mime (~${approxKb.coerceAtLeast(1)} KB; open Media viewer in Console to preview/save)"
            }
            media.isLocalDeviceOnly -> "${prefix}Local device file only: $ref"
            else -> "$prefix$ref"
        }
    }

    fun formatTimestampUtc(timeMs: Long): String {
        if (timeMs <= 0L) return "Unknown time"
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(timeMs))
    }

    fun formatChatTranscriptForExport(
        room: CloudChatRoom?,
        chatId: String,
        messages: List<CloudChatMessage>,
        usersById: Map<String, UserProfile>,
        directoryById: Map<String, DirectoryUser>,
    ): String {
        val resolvedChatId = room?.chatId?.ifBlank { room.id } ?: chatId
        val ordered = messages.sortedBy { it.createdAtMs() }
        val mediaItems = ordered.mapNotNull { msg ->
            val info = extractMediaInfo(msg)
            if (info.hasMedia) msg to info else null
        }

        return buildString {
            appendLine("=== VM CHAT CONVERSATION COPY ===")
            appendLine("Generated: ${formatTimestampUtc(System.currentTimeMillis())}")
            appendLine("Chat ID: $resolvedChatId")
            if (room != null) {
                appendLine("Type: ${room.type.ifBlank { "direct" }}")
                if (room.title.isNotBlank()) appendLine("Title: ${room.title}")
                appendLine("Participants (${room.memberIds.size}):")
                room.memberIds.forEach { uid ->
                    appendLine("  - ${resolveUserIdentityLine(uid, usersById, directoryById)}")
                }
            }
            appendLine("Messages Loaded: ${ordered.size} | Media Attachments: ${mediaItems.size}")
            appendLine("--------------------------------------------------")
            if (ordered.isEmpty()) {
                appendLine("[No messages stored in Firestore for this chat]")
            } else {
                ordered.forEach { msg ->
                    val senderDisplay = msg.senderName.ifBlank {
                        resolveUserDisplayName(msg.senderId, usersById, directoryById)
                    }
                    val flags = buildList {
                        if (msg.type != "text") add(msg.type.uppercase())
                        if (msg.viewOnce) add("VIEW-ONCE")
                        if (msg.deletedForAll) add("DELETED-FOR-ALL")
                    }
                    val flagLabel = if (flags.isNotEmpty()) " [${flags.joinToString(", ")}]" else ""
                    val bodyText = extractReadableMessageBody(msg.body, msg.mediaUrl, msg.deletedForAll)
                    appendLine("[${formatTimestampUtc(msg.createdAtMs())}] $senderDisplay (UID:${msg.senderId})$flagLabel:")
                    appendLine("  $bodyText")
                    val mediaInfo = extractMediaInfo(msg)
                    if (mediaInfo.hasMedia) {
                        appendLine("  ${summarizeMediaRefForText(mediaInfo)}")
                    }
                }
            }
            if (mediaItems.isNotEmpty()) {
                appendLine("--------------------------------------------------")
                appendLine("MEDIA INVENTORY (${mediaItems.size}):")
                mediaItems.forEachIndexed { idx, (msg, mediaInfo) ->
                    val senderDisplay = msg.senderName.ifBlank {
                        resolveUserDisplayName(msg.senderId, usersById, directoryById)
                    }
                    appendLine(
                        "  ${idx + 1}. [${formatTimestampUtc(msg.createdAtMs())}] " +
                            "$senderDisplay (UID:${msg.senderId}) -> ${summarizeMediaRefForText(mediaInfo)}"
                    )
                }
            }
        }.take(MAX_CLIPBOARD_CHARS)
    }

    fun formatUserDossierForExport(
        targetUserId: String,
        userProfile: UserProfile?,
        directoryUser: DirectoryUser?,
        partners: List<UserChatPartnerItem>,
        messagesByChatId: Map<String, List<CloudChatMessage>>,
        usersById: Map<String, UserProfile>,
        directoryById: Map<String, DirectoryUser>,
    ): String {
        val cleanUid = targetUserId.trim()
        return buildString {
            appendLine("==================================================")
            appendLine("VM CHAT USER INVESTIGATION COPY / SAFETY DOSSIER")
            appendLine("Generated: ${formatTimestampUtc(System.currentTimeMillis())}")
            appendLine("==================================================")
            appendLine("TARGET USER:")
            appendLine("  Name: ${resolveUserDisplayName(cleanUid, usersById, directoryById)}")
            appendLine("  UID: $cleanUid")
            appendLine("  Email: ${userProfile?.email ?: "Not set"}")
            appendLine("  Phone: ${userProfile?.phoneNumber ?: "Not set"}")
            directoryUser?.username?.takeIf { it.isNotBlank() }?.let {
                appendLine("  Username: @$it")
            }
            appendLine()
            appendLine("PEOPLE & CONVERSATIONS (${partners.size}):")
            if (partners.isEmpty()) {
                appendLine("  No cloud conversations found for this user.")
            } else {
                partners.forEachIndexed { index, item ->
                    appendLine("  ${index + 1}. ${item.partnerTitle} (Chat ID: ${item.chatId})")
                    if (item.partnerSubtitle.isNotBlank()) {
                        appendLine("     ${item.partnerSubtitle}")
                    }
                    appendLine("     Last activity: ${formatTimestampUtc(item.lastMessageAtMs)} | ${item.lastMessagePreview}")
                }
            }
            appendLine()
            partners.forEach { item ->
                val msgs = messagesByChatId[item.chatId]
                if (msgs != null) {
                    appendLine(
                        formatChatTranscriptForExport(
                            room = item.room,
                            chatId = item.chatId,
                            messages = msgs,
                            usersById = usersById,
                            directoryById = directoryById,
                        )
                    )
                    appendLine()
                }
            }
        }.take(MAX_CLIPBOARD_CHARS)
    }
}
