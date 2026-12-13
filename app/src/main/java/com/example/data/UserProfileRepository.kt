package com.example.data

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import kotlin.math.abs

private val DIRECTORY_AVATAR_GRADIENTS = listOf(
    "linear-gradient(135deg,#d9468f,#ff7a59)",
    "linear-gradient(135deg,#e8711a,#f2a516)",
    "linear-gradient(135deg,#2f7fe0,#18b6d9)",
    "linear-gradient(135deg,#8a5fd1,#c35fb5)",
    "linear-gradient(135deg,#14a37f,#2dc9a0)",
    "linear-gradient(135deg,#d04a5a,#f08a4b)",
)

internal fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { byte -> "%02x".format(byte) }
}

internal fun normalizeEmailForLookup(rawEmail: String?): String {
    val trimmed = rawEmail?.trim()?.lowercase().orEmpty()
    return if (trimmed.length >= 5 && trimmed.contains('@') && trimmed.contains('.')) trimmed else ""
}

internal fun computeEmailHash(rawEmail: String?): String {
    val normalized = normalizeEmailForLookup(rawEmail)
    return if (normalized.isNotEmpty()) sha256Hex(normalized) else ""
}

internal fun computePhoneLookupVariants(rawPhone: String?): List<String> {
    val digits = rawPhone.orEmpty().filter { it.isDigit() }
    if (digits.length < 6) return emptyList()
    val variants = linkedSetOf<String>()
    variants.add(digits)
    if (digits.startsWith("0") && digits.length >= 9) {
        variants.add(digits.drop(1))
    }
    if (digits.length >= 9) {
        variants.add("nsn:${digits.takeLast(9)}")
    }
    return variants.take(4)
}

internal fun computePhoneHashes(rawPhone: String?): List<String> {
    return computePhoneLookupVariants(rawPhone).map { sha256Hex(it) }
}

internal fun sanitizeDirectoryUsername(raw: String?, uid: String): String {
    val cleaned = raw.orEmpty()
        .trim()
        .lowercase()
        .replace(Regex("[^a-z0-9_]"), "_")
        .replace(Regex("_+"), "_")
        .trim('_')
        .take(32)
    if (cleaned.isNotEmpty()) return cleaned
    val uidSuffix = uid.lowercase().replace(Regex("[^a-z0-9_]"), "").take(8).ifEmpty { "member" }
    return "user_$uidSuffix"
}

internal fun pickDirectoryAvatarColor(uid: String): String {
    var hash = 0
    for (ch in uid) {
        hash = hash * 31 + ch.code
    }
    return DIRECTORY_AVATAR_GRADIENTS[abs(hash) % DIRECTORY_AVATAR_GRADIENTS.size]
}

internal fun isAllowedDirectoryPhotoUrl(raw: String?): Boolean {
    val trimmed = raw?.trim().orEmpty()
    return trimmed.isEmpty() ||
        trimmed.startsWith("https://") ||
        trimmed.startsWith("data:image/")
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val phoneNumber: String? = null,
    val photoUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

class UserProfileRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) {
            "User must be signed in before accessing Firestore."
        }
        return uid
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        require(userId.isNotBlank()) { "userId must not be blank" }
        val uid = requireUserId()
        check(uid == userId) { "Refusing cross-user profile observation." }
        val docPath = "users/$userId"
        emitAll(
            db.collection("users")
                .document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docPath)
                    }
                    throw error
                }
        )
    }

    suspend fun syncSignedInUser(user: FirebaseUser): Result<Unit> {
        val docPath = "users/${user.uid}"
        return try {
            val uid = requireUserId()
            check(uid == user.uid) { "Signed-in user changed; refusing cross-user profile sync." }

            val safePhone = user.phoneNumber?.trim()?.takeIf { it.length in 7..24 }
            val safeName = (
                user.displayName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: user.email?.substringBefore('@')?.trim()?.takeIf { it.isNotEmpty() }
                    ?: safePhone?.let { "VM ${it.takeLast(4)}" }
                    ?: "VM User"
                ).take(80)
            val safeEmail = user.email?.trim()?.takeIf { it.isNotEmpty() }?.take(160)
            val safePhotoUrl = user.photoUrl?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.take(500)

            val docRef = db.collection("users").document(uid)
            val cached = try {
                docRef.get(Source.CACHE).await()
            } catch (_: Exception) {
                null
            }
            val existing = if (cached != null && cached.exists()) cached else docRef.get().await()

            if (!existing.exists()) {
                val createPayload = mapOf<String, Any?>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "phoneNumber" to safePhone,
                    "photoUrl" to safePhotoUrl,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(createPayload).await()
            } else {
                val unchanged = existing.getString("displayName") == safeName &&
                    existing.getString("email") == safeEmail &&
                    existing.getString("phoneNumber") == safePhone &&
                    existing.getString("photoUrl") == safePhotoUrl
                if (!unchanged) {
                    val updatePayload = mapOf<String, Any?>(
                        "displayName" to safeName,
                        "email" to safeEmail,
                        "phoneNumber" to safePhone,
                        "photoUrl" to safePhotoUrl,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ).filterValues { it != null }
                    docRef.update(updatePayload).await()
                }
            }

            syncUserDirectoryForAuthUser(
                targetUid = uid,
                displayName = safeName,
                email = safeEmail,
                phoneNumber = safePhone,
                photoUrl = safePhotoUrl,
            )

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private suspend fun syncUserDirectoryForAuthUser(
        targetUid: String,
        displayName: String,
        email: String?,
        phoneNumber: String?,
        photoUrl: String?,
    ) {
        val dirRef = db.collection("user_directory").document(targetUid)
        val existingDir = try {
            dirRef.get().await()
        } catch (_: Exception) {
            null
        }

        val emailHash = computeEmailHash(email)
        val phoneHashes = computePhoneHashes(phoneNumber)
        val safeHandleSeed = email?.substringBefore('@')
            ?: displayName.takeIf { it != "VM User" }
            ?: phoneNumber?.takeLast(4)?.let { "vm_$it" }
        val username = sanitizeDirectoryUsername(safeHandleSeed, targetUid)
        val safePhoto = photoUrl?.takeIf { isAllowedDirectoryPhotoUrl(it) }.orEmpty().take(90000)

        if (existingDir == null || !existingDir.exists()) {
            val createPayload = mapOf<String, Any>(
                "userId" to targetUid,
                "displayName" to displayName.ifBlank { "VM User" }.take(80),
                "username" to username,
                "about" to "Hey there! I am using VM Chat.",
                "avatarColor" to pickDirectoryAvatarColor(targetUid),
                "photoUrl" to safePhoto,
                "discoverable" to true,
                "emailHash" to emailHash,
                "phoneHashes" to phoneHashes,
                "online" to true,
                "lastSeen" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            dirRef.set(createPayload).await()
        } else {
            val updates = mutableMapOf<String, Any>()
            val existingDirName = existingDir.getString("displayName").orEmpty().trim()
            val cleanIncomingName = displayName.trim().take(80)
            val isGenericExisting = existingDirName.isEmpty() ||
                existingDirName == "VM User" ||
                existingDirName.startsWith("VM ")
            val isGenericIncoming = cleanIncomingName.isEmpty() ||
                cleanIncomingName == "VM User" ||
                cleanIncomingName.startsWith("VM ")
            if (cleanIncomingName.isNotEmpty() && isGenericExisting && !isGenericIncoming && existingDirName != cleanIncomingName) {
                updates["displayName"] = cleanIncomingName
            }
            if (existingDir.getBoolean("discoverable") != true) {
                updates["discoverable"] = true
            }
            if (emailHash.isNotEmpty() && existingDir.getString("emailHash").orEmpty() != emailHash) {
                updates["emailHash"] = emailHash
            }
            val currentPhoneHashes = (existingDir.get("phoneHashes") as? List<*>)
                ?.filterIsInstance<String>()
                .orEmpty()
            if (phoneHashes.isNotEmpty() && currentPhoneHashes != phoneHashes) {
                updates["phoneHashes"] = phoneHashes
            }
            if (safePhoto.isNotEmpty() && existingDir.getString("photoUrl").isNullOrBlank()) {
                updates["photoUrl"] = safePhoto
            }
            updates["online"] = true
            updates["lastSeen"] = FieldValue.serverTimestamp()
            updates["updatedAt"] = FieldValue.serverTimestamp()
            dirRef.update(updates).await()
        }
    }

    suspend fun syncDirectoryProfile(
        displayName: String,
        username: String,
        about: String,
        avatarColor: String,
        photoUrl: String,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            return Result.failure(IllegalStateException("User must be signed in."))
        }
        val docPath = "user_directory/$uid"
        return try {
            val currentUser = auth.currentUser
            val safeName = displayName.trim().take(80).ifBlank { "VM User" }
            val safeHandle = sanitizeDirectoryUsername(username, uid)
            val safeAbout = about.trim().take(160)
            val safeColor = avatarColor.trim().take(100).ifBlank { pickDirectoryAvatarColor(uid) }
            val safePhoto = photoUrl.trim().takeIf { isAllowedDirectoryPhotoUrl(it) }.orEmpty().take(90000)
            val emailHash = computeEmailHash(currentUser?.email)
            val phoneHashes = computePhoneHashes(currentUser?.phoneNumber)

            val dirRef = db.collection("user_directory").document(uid)
            val existing = dirRef.get().await()
            if (!existing.exists()) {
                val createPayload = mapOf<String, Any>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "username" to safeHandle,
                    "about" to safeAbout,
                    "avatarColor" to safeColor,
                    "photoUrl" to safePhoto,
                    "discoverable" to true,
                    "emailHash" to emailHash,
                    "phoneHashes" to phoneHashes,
                    "online" to true,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                dirRef.set(createPayload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to safeName,
                    "username" to safeHandle,
                    "about" to safeAbout,
                    "avatarColor" to safeColor,
                    "photoUrl" to safePhoto,
                    "discoverable" to true,
                    "online" to true,
                    "lastSeen" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (emailHash.isNotEmpty()) updates["emailHash"] = emailHash
                if (phoneHashes.isNotEmpty()) updates["phoneHashes"] = phoneHashes
                dirRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun backfillDirectoryFromUsersForAdmin(user: FirebaseUser?): Result<Int> {
        if (!isLiveConfigAdmin(user)) {
            return Result.success(0)
        }
        return try {
            val usersSnap = db.collection("users")
                .limit(100)
                .get()
                .await()
            val dirSnap = db.collection("user_directory")
                .whereEqualTo("discoverable", true)
                .limit(100)
                .get()
                .await()
            val existingIds = dirSnap.documents.mapTo(HashSet()) { it.id }

            var createdCount = 0
            for (doc in usersSnap.documents) {
                val profile = doc.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: continue
                val targetUid = profile.userId.ifBlank { doc.id }.trim()
                if (targetUid.isBlank() || existingIds.contains(targetUid)) continue

                val dirDoc = try {
                    db.collection("user_directory").document(targetUid).get().await()
                } catch (_: Exception) {
                    null
                }
                if (dirDoc != null && dirDoc.exists()) continue

                val safeName = profile.displayName.trim().take(80).ifBlank { "VM User" }
                val handleSeed = profile.email?.substringBefore('@')
                    ?: safeName.takeIf { it != "VM User" }
                    ?: profile.phoneNumber?.takeLast(4)?.let { "vm_$it" }
                val createPayload = mapOf<String, Any>(
                    "userId" to targetUid,
                    "displayName" to safeName,
                    "username" to sanitizeDirectoryUsername(handleSeed, targetUid),
                    "about" to "Hey there! I am using VM Chat.",
                    "avatarColor" to pickDirectoryAvatarColor(targetUid),
                    "photoUrl" to profile.photoUrl.orEmpty().takeIf { isAllowedDirectoryPhotoUrl(it) }.orEmpty().take(90000),
                    "discoverable" to true,
                    "emailHash" to computeEmailHash(profile.email),
                    "phoneHashes" to computePhoneHashes(profile.phoneNumber),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                db.collection("user_directory").document(targetUid).set(createPayload).await()
                createdCount++
            }
            Result.success(createdCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "user_directory")
            Result.failure(e)
        }
    }
}
