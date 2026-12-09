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
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class UserActivityRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val isOnline: Boolean = false,
    val isTyping: Boolean = false,
    val activeChatId: String = "",
    val activeTargetName: String = "",
    val typingPreview: String = "",
    val screen: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

class DeveloperRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireAdmin() {
        val user = auth.currentUser
        check(user != null && isLiveConfigAdmin(user)) {
            "Only verified developer ($LIVE_CONFIG_ADMIN_EMAIL) can access moderation records."
        }
    }

    suspend fun fetchRegisteredUsers(limit: Long = 150L): Result<List<UserProfile>> {
        return try {
            requireAdmin()
            val snapshot = db.collection("users")
                .limit(limit.coerceIn(1L, 250L))
                .get()
                .await()

            val users = snapshot.documents
                .mapNotNull { doc ->
                    doc.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .sortedByDescending { it.createdAt?.seconds ?: 0L }

            Result.success(users)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "users")
            Result.failure(e)
        }
    }

    suspend fun fetchDirectoryUsersForModeration(limit: Long = 150L): Result<List<DirectoryUser>> {
        return try {
            requireAdmin()
            val snapshot = db.collection("user_directory")
                .limit(limit.coerceIn(1L, 250L))
                .get()
                .await()

            val directoryUsers = snapshot.documents
                .mapNotNull { doc ->
                    doc.toObject(
                        DirectoryUser::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .sortedBy { it.displayName.lowercase() }

            Result.success(directoryUsers)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "user_directory")
            Result.failure(e)
        }
    }

    suspend fun fetchUserActivities(limit: Long = 150L): Result<List<UserActivityRecord>> {
        return try {
            requireAdmin()
            val snapshot = db.collection("user_activity")
                .limit(limit.coerceIn(1L, 250L))
                .get()
                .await()

            val records = snapshot.documents
                .mapNotNull { doc ->
                    doc.toObject(
                        UserActivityRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }

            Result.success(records)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "user_activity")
            Result.failure(e)
        }
    }

    suspend fun fetchAllChatsForModeration(limit: Long = 150L): Result<List<CloudChatRoom>> {
        return try {
            requireAdmin()
            val snapshot = db.collection("chats")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limit.coerceIn(1L, 250L))
                .get()
                .await()

            val rooms = snapshot.documents
                .mapNotNull { doc ->
                    doc.toObject(
                        CloudChatRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .sortedByDescending { it.sortTimestampMs() }

            Result.success(rooms)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "chats")
            Result.failure(e)
        }
    }

    suspend fun fetchUserChatsForModeration(
        targetUserId: String,
        limit: Long = 150L,
    ): Result<List<CloudChatRoom>> {
        val cleanUid = targetUserId.trim()
        return try {
            requireAdmin()
            if (cleanUid.isEmpty()) return Result.success(emptyList())
            val snapshot = db.collection("chats")
                .whereArrayContains("memberIds", cleanUid)
                .limit(limit.coerceIn(1L, 250L))
                .get()
                .await()

            val rooms = snapshot.documents
                .mapNotNull { doc ->
                    doc.toObject(
                        CloudChatRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .sortedByDescending { it.sortTimestampMs() }

            Result.success(rooms)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "chats")
            Result.failure(e)
        }
    }

    suspend fun fetchChatMessagesForModeration(
        chatId: String,
        limit: Long = 200L,
    ): Result<List<CloudChatMessage>> {
        val cleanChatId = chatId.trim()
        val path = "chats/$cleanChatId/messages"
        return try {
            requireAdmin()
            if (cleanChatId.isEmpty()) return Result.success(emptyList())
            val snapshot = db.collection("chats")
                .document(cleanChatId)
                .collection("messages")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limit.coerceIn(1L, 500L))
                .get()
                .await()

            val messages = snapshot.documents
                .mapNotNull { doc ->
                    doc.toObject(
                        CloudChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .sortedBy { it.createdAtMs() }

            Result.success(messages)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }
}
