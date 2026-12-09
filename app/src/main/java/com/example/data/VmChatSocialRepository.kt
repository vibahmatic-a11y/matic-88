package com.example.data

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal fun buildDirectPairKey(uidA: String, uidB: String): String {
    return listOf(uidA.trim(), uidB.trim()).sorted().joinToString("_")
}

internal fun buildDirectChatId(uidA: String, uidB: String): String {
    val pair = listOf(uidA.trim(), uidB.trim()).sorted()
    val cleanA = pair[0].replace(Regex("[^a-zA-Z0-9_-]"), "")
    val cleanB = pair[1].replace(Regex("[^a-zA-Z0-9_-]"), "")
    val candidate = "dm_${cleanA}_${cleanB}"
    return if (cleanA.isNotEmpty() && cleanB.isNotEmpty() && candidate.length <= 120) {
        candidate
    } else {
        "dm_${sha256Hex("${pair[0]}:${pair[1]}").take(40)}"
    }
}

internal fun buildGroupChatId(): String {
    return "grp_${UUID.randomUUID().toString().replace("-", "").take(20)}"
}

internal fun buildMessageId(): String {
    val ts = System.currentTimeMillis().toString(36)
    val rand = UUID.randomUUID().toString().replace("-", "").take(12)
    return "msg_${ts}_$rand"
}

@Keep
@IgnoreExtraProperties
data class DirectoryUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val about: String = "Hey there! I am using VM Chat.",
    val avatarColor: String = "",
    val photoUrl: String = "",
    val discoverable: Boolean = true,
    val emailHash: String = "",
    val phoneHashes: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toJsonObject(): JSONObject {
        val uid = userId.ifBlank { id }
        val resolvedColor = avatarColor.ifBlank { pickDirectoryAvatarColor(uid) }
        val createdMs = createdAt?.toDate()?.time ?: 0L
        val updatedMs = updatedAt?.toDate()?.time ?: createdMs
        return JSONObject().apply {
            put("uid", uid)
            put("displayName", displayName.ifBlank { "VM User" })
            put("username", username.ifBlank { sanitizeDirectoryUsername(displayName, uid) })
            put("about", about.ifBlank { "Hey there! I am using VM Chat." })
            put("avatarColor", resolvedColor)
            put("photoData", photoUrl)
            put("photoUrl", photoUrl)
            put("discoverable", discoverable)
            put("emailHash", emailHash)
            put("phoneHashes", JSONArray(phoneHashes))
            put("online", false)
            put("createdAt", createdMs)
            put("updatedAt", updatedMs)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CloudChatRoom(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val type: String = "direct",
    val title: String = "",
    val description: String = "",
    val avatarColor: String = "",
    val createdBy: String = "",
    val memberIds: List<String> = emptyList(),
    val adminIds: List<String> = emptyList(),
    val directPairKey: String = "",
    val lastSenderId: String = "",
    val lastSenderName: String = "",
    val lastMessageText: String = "",
    val lastMessageType: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun sortTimestampMs(): Long {
        val lastMsg = lastMessageAt?.toDate()?.time ?: 0L
        val updated = updatedAt?.toDate()?.time ?: 0L
        val created = createdAt?.toDate()?.time ?: 0L
        return maxOf(lastMsg, updated, created)
    }

    fun toJsonObject(): JSONObject {
        val resolvedId = chatId.ifBlank { id }
        val createdMs = createdAt?.toDate()?.time ?: 0L
        val updatedMs = updatedAt?.toDate()?.time ?: createdMs
        val lastMsgMs = lastMessageAt?.toDate()?.time ?: updatedMs
        return JSONObject().apply {
            put("id", resolvedId)
            put("type", type.ifBlank { "direct" })
            put("title", title)
            put("description", description)
            put("avatarColor", avatarColor)
            put("createdBy", createdBy)
            put("memberIds", JSONArray(memberIds))
            put("adminIds", JSONArray(adminIds))
            put("directPairKey", directPairKey)
            put("lastSenderId", lastSenderId)
            put("lastSenderName", lastSenderName)
            put("lastMessageEncrypted", lastMessageText)
            put("lastMessageText", lastMessageText)
            put("lastMessageIv", "plain")
            put("lastMessageType", lastMessageType)
            put("lastMessageAt", lastMsgMs)
            put("createdAt", createdMs)
            put("updatedAt", updatedMs)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CloudChatMessage(
    @DocumentId val id: String = "",
    val messageId: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberIds: List<String> = emptyList(),
    val type: String = "text",
    val body: String = "",
    val mediaUrl: String = "",
    val viewOnce: Boolean = false,
    val deletedForAll: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun createdAtMs(): Long = createdAt?.toDate()?.time ?: 0L

    fun toJsonObject(): JSONObject {
        val resolvedId = messageId.ifBlank { id }
        val createdMs = createdAtMs()
        return JSONObject().apply {
            put("id", resolvedId)
            put("chatId", chatId)
            put("senderId", senderId)
            put("senderName", senderName.ifBlank { "VM User" })
            put("type", type.ifBlank { "text" })
            put("body", body)
            put("mediaUrl", mediaUrl)
            put("viewOnce", viewOnce)
            put("deletedForAll", deletedForAll)
            put("createdAt", createdMs)
        }
    }
}

class VmChatSocialRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUid(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) { "User must be signed in before accessing chats." }
        return uid
    }

    fun observeDirectoryUsers(): Flow<List<DirectoryUser>> = flow {
        requireUid()
        emitAll(
            db.collection("user_directory")
                .whereEqualTo("discoverable", true)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { doc ->
                            doc.toObject(
                                DirectoryUser::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                        .sortedBy { it.displayName.lowercase() }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    (fsErr ?: error as? Exception)?.let {
                        handleFirestoreError(it, OperationType.LIST, "user_directory")
                    }
                    throw error
                }
        )
    }

    suspend fun fetchDirectoryUsersOnce(): Result<List<DirectoryUser>> {
        return try {
            requireUid()
            val snapshot = db.collection("user_directory")
                .whereEqualTo("discoverable", true)
                .limit(100)
                .get()
                .await()
            val list = snapshot.documents
                .mapNotNull { doc ->
                    doc.toObject(
                        DirectoryUser::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .sortedBy { it.displayName.lowercase() }
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "user_directory")
            Result.failure(e)
        }
    }

    fun observeChats(userId: String): Flow<List<CloudChatRoom>> = flow {
        val uid = requireUid()
        check(uid == userId) { "Refusing cross-user chat list observation." }
        emitAll(
            db.collection("chats")
                .whereArrayContains("memberIds", uid)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { doc ->
                            doc.toObject(
                                CloudChatRoom::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                        .sortedByDescending { it.sortTimestampMs() }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null || error is Exception) {
                        if (auth.currentUser?.uid == userId) {
                            handleFirestoreError((fsErr ?: error as Exception), OperationType.LIST, "chats")
                        }
                    }
                    throw error
                }
        )
    }

    fun observeMessages(chatId: String, userId: String): Flow<List<CloudChatMessage>> = flow {
        require(chatId.isNotBlank()) { "chatId must not be blank" }
        val uid = requireUid()
        check(uid == userId) { "Refusing cross-user message observation." }
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats")
                .document(chatId)
                .collection("messages")
                .whereArrayContains("memberIds", uid)
                .limit(200)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { doc ->
                            doc.toObject(
                                CloudChatMessage::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                        .sortedBy { it.createdAtMs() }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    if (fsErr != null || error is Exception) {
                        if (auth.currentUser?.uid == userId) {
                            handleFirestoreError((fsErr ?: error as Exception), OperationType.LIST, path)
                        }
                    }
                    throw error
                }
        )
    }

    suspend fun createOrGetDirectChat(
        peerUid: String,
        peerName: String,
        peerColor: String,
    ): Result<CloudChatRoom> {
        return try {
            val uid = requireUid()
            val cleanPeer = peerUid.trim()
            require(cleanPeer.isNotBlank() && cleanPeer != uid) {
                "Choose another user for 1-on-1 chat."
            }
            val pairKey = buildDirectPairKey(uid, cleanPeer)
            val deterministicId = buildDirectChatId(uid, cleanPeer)

            val existingSnap = db.collection("chats")
                .whereArrayContains("memberIds", uid)
                .limit(100)
                .get()
                .await()
            val existingRoom = existingSnap.documents
                .mapNotNull {
                    it.toObject(
                        CloudChatRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .firstOrNull { room ->
                    room.type == "direct" &&
                        (room.directPairKey == pairKey || room.memberIds.contains(cleanPeer))
                }
            if (existingRoom != null) {
                return Result.success(existingRoom)
            }

            val safeTitle = peerName.trim().take(80).ifBlank { "Direct Chat" }
            val safeColor = peerColor.trim().take(100).ifBlank { pickDirectoryAvatarColor(cleanPeer) }
            val members = listOf(uid, cleanPeer)
            val createPayload = mapOf<String, Any>(
                "chatId" to deterministicId,
                "type" to "direct",
                "title" to safeTitle,
                "description" to "",
                "avatarColor" to safeColor,
                "createdBy" to uid,
                "memberIds" to members,
                "adminIds" to members,
                "directPairKey" to pairKey,
                "lastSenderId" to "",
                "lastSenderName" to "",
                "lastMessageText" to "",
                "lastMessageType" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val chatRef = db.collection("chats").document(deterministicId)
            try {
                chatRef.set(createPayload).await()
            } catch (writeErr: FirebaseFirestoreException) {
                // Handle concurrent creation race where peer created the deterministic ID first
                val retrySnap = db.collection("chats")
                    .whereArrayContains("memberIds", uid)
                    .limit(100)
                    .get()
                    .await()
                val raced = retrySnap.documents
                    .mapNotNull {
                        it.toObject(
                            CloudChatRoom::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                    .firstOrNull { it.chatId == deterministicId || it.directPairKey == pairKey }
                if (raced != null) return Result.success(raced)
                throw writeErr
            }

            val createdDoc = chatRef.get().await()
                .toObject(CloudChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: CloudChatRoom(
                    id = deterministicId,
                    chatId = deterministicId,
                    type = "direct",
                    title = safeTitle,
                    avatarColor = safeColor,
                    createdBy = uid,
                    memberIds = members,
                    adminIds = members,
                    directPairKey = pairKey,
                )
            Result.success(createdDoc)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "chats")
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        type: String,
        title: String,
        description: String,
        avatarColor: String,
        memberIds: List<String>,
    ): Result<CloudChatRoom> {
        return try {
            val uid = requireUid()
            val cleanType = if (type == "community") "community" else "group"
            val cleanTitle = title.trim().take(80).ifBlank { "VM Group" }
            val cleanDesc = description.trim().take(240)
            val cleanColor = avatarColor.trim().take(100).ifBlank { pickDirectoryAvatarColor(uid) }
            val distinctMembers = (listOf(uid) + memberIds.map { it.trim() }.filter { it.isNotBlank() })
                .distinct()
                .take(50)
            val chatId = buildGroupChatId()
            val createPayload = mapOf<String, Any>(
                "chatId" to chatId,
                "type" to cleanType,
                "title" to cleanTitle,
                "description" to cleanDesc,
                "avatarColor" to cleanColor,
                "createdBy" to uid,
                "memberIds" to distinctMembers,
                "adminIds" to listOf(uid),
                "directPairKey" to "",
                "lastSenderId" to "",
                "lastSenderName" to "",
                "lastMessageText" to "",
                "lastMessageType" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val chatRef = db.collection("chats").document(chatId)
            chatRef.set(createPayload).await()
            val createdDoc = chatRef.get().await()
                .toObject(CloudChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: CloudChatRoom(
                    id = chatId,
                    chatId = chatId,
                    type = cleanType,
                    title = cleanTitle,
                    description = cleanDesc,
                    avatarColor = cleanColor,
                    createdBy = uid,
                    memberIds = distinctMembers,
                    adminIds = listOf(uid),
                )
            Result.success(createdDoc)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "chats")
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        chatId: String,
        type: String,
        body: String,
        mediaUrl: String,
        viewOnce: Boolean,
        previewText: String,
    ): Result<CloudChatMessage> {
        val cleanChatId = chatId.trim()
        val path = "chats/$cleanChatId/messages"
        return try {
            val uid = requireUid()
            val currentUser = auth.currentUser
            val chatRef = db.collection("chats").document(cleanChatId)
            val chatDoc = chatRef.get().await()
            val chatRoom = chatDoc.toObject(
                CloudChatRoom::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: error("Chat room not found.")

            val memberIds = chatRoom.memberIds
            check(memberIds.contains(uid)) { "Not a member of this chat." }

            val myDirName = try {
                db.collection("user_directory").document(uid).get().await().getString("displayName")
            } catch (_: Exception) {
                null
            }
            val senderName = (
                myDirName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: currentUser?.displayName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: currentUser?.email?.substringBefore('@')?.trim()?.takeIf { it.isNotEmpty() }
                    ?: currentUser?.phoneNumber?.takeLast(4)?.let { "VM $it" }
                    ?: "VM User"
                ).take(80)

            val allowedTypes = setOf(
                "text", "image", "video", "audio", "audio_clip", "file", "poll", "event", "sticker", "system"
            )
            val safeType = if (allowedTypes.contains(type)) type else "text"
            val safeBody = body.take(650000)
            val trimmedMedia = mediaUrl.trim().take(650000)
            val safeMediaUrl = if (
                trimmedMedia.isEmpty() ||
                trimmedMedia.startsWith("https://") ||
                trimmedMedia.startsWith("data:") ||
                trimmedMedia.startsWith("local-")
            ) {
                trimmedMedia
            } else {
                ""
            }

            val messageId = buildMessageId()
            val msgPayload = mapOf<String, Any>(
                "messageId" to messageId,
                "chatId" to cleanChatId,
                "senderId" to uid,
                "senderName" to senderName,
                "memberIds" to memberIds,
                "type" to safeType,
                "body" to safeBody,
                "mediaUrl" to safeMediaUrl,
                "viewOnce" to viewOnce,
                "deletedForAll" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val msgRef = chatRef.collection("messages").document(messageId)
            msgRef.set(msgPayload).await()

            val safePreview = previewText.trim().take(2000).ifBlank {
                when (safeType) {
                    "image" -> "📷 Photo"
                    "video" -> "🎬 Video"
                    "audio", "audio_clip" -> "🎤 Voice note"
                    "file" -> "📎 File"
                    else -> "Message"
                }
            }
            chatRef.update(
                mapOf(
                    "lastSenderId" to uid,
                    "lastSenderName" to senderName,
                    "lastMessageText" to safePreview,
                    "lastMessageType" to safeType.take(32),
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            val savedMsg = try {
                msgRef.get().await().toObject(
                    CloudChatMessage::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            } catch (_: Exception) {
                null
            } ?: CloudChatMessage(
                id = messageId,
                messageId = messageId,
                chatId = cleanChatId,
                senderId = uid,
                senderName = senderName,
                memberIds = memberIds,
                type = safeType,
                body = safeBody,
                mediaUrl = safeMediaUrl,
                viewOnce = viewOnce,
                deletedForAll = false,
            )
            Result.success(savedMsg)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun markMessageDeletedForAll(chatId: String, messageId: String): Result<Unit> {
        val cleanChatId = chatId.trim()
        val cleanMsgId = messageId.trim()
        val path = "chats/$cleanChatId/messages/$cleanMsgId"
        return try {
            requireUid()
            db.collection("chats")
                .document(cleanChatId)
                .collection("messages")
                .document(cleanMsgId)
                .update(
                    mapOf(
                        "body" to """{"text":"This message was deleted"}""",
                        "deletedForAll" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun reportUserActivity(
        screen: String,
        isOnline: Boolean,
        isTyping: Boolean,
        activeChatId: String,
        activeTargetName: String,
        typingPreview: String,
    ) {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        val currentUser = auth.currentUser
        val docRef = db.collection("user_activity").document(uid)
        val path = "user_activity/$uid"
        try {
            val dirName = try {
                db.collection("user_directory").document(uid).get().await().getString("displayName")
            } catch (_: Exception) {
                null
            }
            val displayName = (
                dirName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: currentUser?.displayName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: currentUser?.email?.substringBefore('@')?.trim()?.takeIf { it.isNotEmpty() }
                    ?: currentUser?.phoneNumber?.takeLast(4)?.let { "VM $it" }
                    ?: "VM User"
                ).take(80)

            val cleanScreen = screen.trim().take(40).ifBlank { "chats" }
            val cleanChatId = activeChatId.trim().take(128)
            val cleanTarget = activeTargetName.trim().take(80)
            val cleanPreview = if (isTyping) typingPreview.trim().take(200) else ""

            val exists = docRef.get().await().exists()
            if (!exists) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "displayName" to displayName,
                        "isOnline" to isOnline,
                        "isTyping" to isTyping,
                        "activeChatId" to cleanChatId,
                        "activeTargetName" to cleanTarget,
                        "typingPreview" to cleanPreview,
                        "screen" to cleanScreen,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to displayName,
                        "isOnline" to isOnline,
                        "isTyping" to isTyping,
                        "activeChatId" to cleanChatId,
                        "activeTargetName" to cleanTarget,
                        "typingPreview" to cleanPreview,
                        "screen" to cleanScreen,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
        }
    }
}
