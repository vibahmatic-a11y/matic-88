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

internal fun buildShopListingId(): String {
    return "mk_${UUID.randomUUID().toString().replace("-", "").take(20)}"
}

internal fun buildBusinessProductId(): String {
    return "prod_${UUID.randomUUID().toString().replace("-", "").take(20)}"
}

private fun sanitizeFirestoreId(raw: String): String {
    return raw.trim().replace(Regex("[^a-zA-Z0-9_-]"), "").take(120)
}

@Keep
@IgnoreExtraProperties
data class CloudShopListing(
    @DocumentId val id: String = "",
    val listingId: String = "",
    val sellerUid: String = "",
    val sellerName: String = "",
    val sellerAvatarColor: String = "#0d9d14",
    val title: String = "",
    val description: String = "",
    val category: String = "Other",
    val priceUgx: Long = 0L,
    val district: String = "Kampala",
    val area: String = "",
    val sellerPhone: String = "",
    val whatsappPhone: String = "",
    val photos: List<String> = emptyList(),
    val status: String = "active",
    val viewsCount: Long = 0L,
    val savesCount: Long = 0L,
    val inquiriesCount: Long = 0L,
    val reportsCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun createdAtMs(): Long = createdAt?.toDate()?.time ?: 0L

    fun updatedAtMs(): Long = updatedAt?.toDate()?.time ?: createdAtMs()

    fun toJsonObject(): JSONObject {
        val resolvedId = listingId.ifBlank { id }
        val createdMs = createdAtMs()
        val updatedMs = updatedAtMs().let { if (it > 0L) it else createdMs }
        return JSONObject().apply {
            put("id", resolvedId)
            put("sellerUid", sellerUid)
            put("sellerName", sellerName.ifBlank { "VM Seller" })
            put("sellerAvatarColor", sellerAvatarColor.ifBlank { "#0d9d14" })
            put("title", title)
            put("description", description)
            put("category", category.ifBlank { "Other" })
            put("priceUgx", priceUgx.coerceAtLeast(0L))
            put("district", district.ifBlank { "Kampala" })
            put("area", area)
            put("sellerPhone", sellerPhone)
            put("whatsappPhone", whatsappPhone)
            put("photos", JSONArray(photos))
            put("status", status.ifBlank { "active" })
            put("viewsCount", viewsCount.coerceAtLeast(0L))
            put("savesCount", savesCount.coerceAtLeast(0L))
            put("inquiriesCount", inquiriesCount.coerceAtLeast(0L))
            put("reportsCount", reportsCount.coerceAtLeast(0L))
            put("createdAt", createdMs)
            put("updatedAt", updatedMs)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CloudBusinessProfile(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val businessName: String = "",
    val category: String = "Retail",
    val description: String = "",
    val location: String = "",
    val contactPhone: String = "",
    val businessHours: String = "",
    val welcomeMessage: String = "",
    val awayMessage: String = "",
    val automatedRepliesEnabled: Boolean = false,
    val quickReplies: List<String> = emptyList(),
    val avatarColor: String = "#0d9d14",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toJsonObject(): JSONObject {
        val resolvedUid = ownerUid.ifBlank { id }
        val createdMs = createdAt?.toDate()?.time ?: 0L
        val updatedMs = updatedAt?.toDate()?.time ?: createdMs
        return JSONObject().apply {
            put("id", resolvedUid)
            put("ownerUid", resolvedUid)
            put("businessName", businessName.ifBlank { "VM Business" })
            put("category", category.ifBlank { "Retail" })
            put("description", description)
            put("location", location)
            put("contactPhone", contactPhone)
            put("businessHours", businessHours)
            put("welcomeMessage", welcomeMessage)
            put("awayMessage", awayMessage)
            put("automatedRepliesEnabled", automatedRepliesEnabled)
            put("quickReplies", JSONArray(quickReplies))
            put("avatarColor", avatarColor.ifBlank { "#0d9d14" })
            put("createdAt", createdMs)
            put("updatedAt", updatedMs)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CloudBusinessProduct(
    @DocumentId val id: String = "",
    val productId: String = "",
    val businessId: String = "",
    val ownerUid: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "General",
    val priceUgx: Long = 0L,
    val inStock: Boolean = true,
    val badgeColor: String = "#0d9d14",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun createdAtMs(): Long = createdAt?.toDate()?.time ?: 0L

    fun toJsonObject(): JSONObject {
        val resolvedId = productId.ifBlank { id }
        val createdMs = createdAtMs()
        val updatedMs = updatedAt?.toDate()?.time ?: createdMs
        return JSONObject().apply {
            put("id", resolvedId)
            put("businessId", businessId.ifBlank { ownerUid })
            put("ownerUid", ownerUid)
            put("title", title)
            put("description", description)
            put("category", category.ifBlank { "General" })
            put("priceUgx", priceUgx.coerceAtLeast(100L))
            put("inStock", inStock)
            put("badgeColor", badgeColor.ifBlank { "#0d9d14" })
            put("createdAt", createdMs)
            put("updatedAt", updatedMs)
        }
    }
}

class VmShopRepository(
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
        check(!uid.isNullOrBlank()) { "User must be signed in before accessing VM Shop." }
        return uid
    }

    fun observePublicShopListings(): Flow<List<CloudShopListing>> = flow {
        requireUid()
        emitAll(
            db.collection("shop_listings")
                .whereIn("status", listOf("active", "sold"))
                .limit(150)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { doc ->
                            doc.toObject(
                                CloudShopListing::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                        .sortedByDescending { it.createdAtMs() }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    (fsErr ?: error as? Exception)?.let {
                        handleFirestoreError(it, OperationType.LIST, "shop_listings")
                    }
                    throw error
                }
        )
    }

    fun observeMyShopListings(userId: String): Flow<List<CloudShopListing>> = flow {
        val uid = requireUid()
        check(uid == userId) { "Refusing cross-user shop listing query." }
        emitAll(
            db.collection("shop_listings")
                .whereEqualTo("sellerUid", uid)
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { doc ->
                            doc.toObject(
                                CloudShopListing::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                        .sortedByDescending { it.createdAtMs() }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    (fsErr ?: error as? Exception)?.let {
                        handleFirestoreError(it, OperationType.LIST, "shop_listings")
                    }
                    throw error
                }
        )
    }

    fun observeBusinessProfiles(): Flow<List<CloudBusinessProfile>> = flow {
        requireUid()
        emitAll(
            db.collection("business_profiles")
                .limit(100)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { doc ->
                            doc.toObject(
                                CloudBusinessProfile::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                        .sortedBy { it.businessName.lowercase() }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    (fsErr ?: error as? Exception)?.let {
                        handleFirestoreError(it, OperationType.LIST, "business_profiles")
                    }
                    throw error
                }
        )
    }

    fun observeBusinessProducts(): Flow<List<CloudBusinessProduct>> = flow {
        requireUid()
        emitAll(
            db.collection("business_products")
                .limit(200)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents
                        .mapNotNull { doc ->
                            doc.toObject(
                                CloudBusinessProduct::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                        }
                        .sortedByDescending { it.createdAtMs() }
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    (fsErr ?: error as? Exception)?.let {
                        handleFirestoreError(it, OperationType.LIST, "business_products")
                    }
                    throw error
                }
        )
    }

    suspend fun upsertShopListing(rawJson: String): Result<String> {
        val obj = JSONObject(rawJson)
        val rawId = obj.optString("id", obj.optString("listingId", ""))
        val listingId = sanitizeFirestoreId(rawId).ifBlank { buildShopListingId() }
        val path = "shop_listings/$listingId"
        return try {
            val uid = requireUid()
            val photosArr = obj.optJSONArray("photos") ?: JSONArray()
            val photos = List(photosArr.length()) { idx -> photosArr.optString(idx, "").trim() }
                .filter {
                    it.length >= 10 && it.length <= 220000 &&
                        (it.startsWith("https://") || it.startsWith("data:image/"))
                }
                .take(4)
            require(photos.isNotEmpty()) { "Add at least 1 valid product photo." }

            val title = obj.optString("title", "").trim().take(90)
            require(title.length >= 3) { "Product name must be at least 3 characters." }
            val description = obj.optString("description", "").trim().take(1500)
            require(description.length >= 10) { "Description must be at least 10 characters." }
            val category = obj.optString("category", "Other").trim().take(60).ifBlank { "Other" }
            val priceUgx = obj.optLong("priceUgx", 0L).coerceIn(100L, 2_000_000_000L)
            val district = obj.optString("district", "Kampala").trim().take(60).let {
                if (it.length >= 2) it else "Kampala"
            }
            val area = obj.optString("area", "Town").trim().take(80).let {
                if (it.length >= 2) it else "Center"
            }
            val sellerPhone = obj.optString("sellerPhone", "").replace(Regex("[^\\d+]"), "").trim().take(20)
            require(sellerPhone.length >= 7) { "Enter a valid seller phone number." }
            val whatsappPhone = obj.optString("whatsappPhone", "").replace(Regex("[^\\d+]"), "").trim().take(20)
            val sellerName = obj.optString("sellerName", "VM Seller").trim().take(60).ifBlank { "VM Seller" }
            val sellerAvatarColor = obj.optString("sellerAvatarColor", "#0d9d14").trim().take(40).ifBlank { "#0d9d14" }
            val requestedStatus = obj.optString("status", "active").trim()
            val status = if (requestedStatus in listOf("active", "sold", "hidden")) requestedStatus else "active"

            val docRef = db.collection("shop_listings").document(listingId)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val createPayload = mapOf<String, Any>(
                    "listingId" to listingId,
                    "sellerUid" to uid,
                    "sellerName" to sellerName,
                    "sellerAvatarColor" to sellerAvatarColor,
                    "title" to title,
                    "description" to description,
                    "category" to category,
                    "priceUgx" to priceUgx,
                    "district" to district,
                    "area" to area,
                    "sellerPhone" to sellerPhone,
                    "whatsappPhone" to whatsappPhone,
                    "photos" to photos,
                    "status" to "active",
                    "viewsCount" to 0L,
                    "savesCount" to 0L,
                    "inquiriesCount" to 0L,
                    "reportsCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf<String, Any>(
                    "sellerName" to sellerName,
                    "sellerAvatarColor" to sellerAvatarColor,
                    "title" to title,
                    "description" to description,
                    "category" to category,
                    "priceUgx" to priceUgx,
                    "district" to district,
                    "area" to area,
                    "sellerPhone" to sellerPhone,
                    "whatsappPhone" to whatsappPhone,
                    "photos" to photos,
                    "status" to status,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            }
            Result.success(listingId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateShopListingStatus(listingId: String, status: String): Result<Unit> {
        val cleanId = sanitizeFirestoreId(listingId)
        val path = "shop_listings/$cleanId"
        return try {
            requireUid()
            require(cleanId.isNotBlank()) { "Invalid listing ID" }
            val safeStatus = if (status in listOf("active", "sold", "hidden")) status else "active"
            db.collection("shop_listings").document(cleanId).update(
                mapOf(
                    "status" to safeStatus,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteShopListing(listingId: String): Result<Unit> {
        val cleanId = sanitizeFirestoreId(listingId)
        val path = "shop_listings/$cleanId"
        return try {
            requireUid()
            require(cleanId.isNotBlank()) { "Invalid listing ID" }
            db.collection("shop_listings").document(cleanId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun incrementShopListingCounter(
        listingId: String,
        field: String,
        delta: Long = 1L,
        autoHideThreshold: Boolean = false,
    ): Result<Unit> {
        val cleanId = sanitizeFirestoreId(listingId)
        val path = "shop_listings/$cleanId"
        return try {
            requireUid()
            if (cleanId.isBlank()) return Result.success(Unit)
            val allowed = setOf("viewsCount", "savesCount", "inquiriesCount", "reportsCount")
            if (!allowed.contains(field)) return Result.success(Unit)
            val docRef = db.collection("shop_listings").document(cleanId)
            if (autoHideThreshold && field == "reportsCount") {
                db.runTransaction { tx ->
                    val snap = tx.get(docRef)
                    if (!snap.exists()) return@runTransaction
                    val current = (snap.getLong("reportsCount") ?: 0L) + 1L
                    val nextStatus = if (current >= 3L) "hidden" else (snap.getString("status") ?: "active")
                    tx.update(
                        docRef,
                        mapOf(
                            "reportsCount" to current,
                            "status" to nextStatus,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }.await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    field to FieldValue.increment(delta),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertBusinessProfile(rawJson: String): Result<Unit> {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("User not signed in"))
        val cleanUid = sanitizeFirestoreId(uid)
        val path = "business_profiles/$cleanUid"
        return try {
            val obj = JSONObject(rawJson)
            val businessName = obj.optString("businessName", "My VM Business").trim().take(80).ifBlank { "My VM Business" }
            val category = obj.optString("category", "Retail").trim().take(40).ifBlank { "Retail" }
            val description = obj.optString("description", "").trim().take(300)
            val location = obj.optString("location", "").trim().take(100)
            val contactPhone = obj.optString("contactPhone", "").trim().take(30)
            val businessHours = obj.optString("businessHours", "").trim().take(80)
            val welcomeMessage = obj.optString("welcomeMessage", "").trim().take(280)
            val awayMessage = obj.optString("awayMessage", "").trim().take(280)
            val automatedRepliesEnabled = obj.optBoolean("automatedRepliesEnabled", false)
            val avatarColor = obj.optString("avatarColor", "#0d9d14").trim().take(40).ifBlank { "#0d9d14" }
            val quickArr = obj.optJSONArray("quickReplies") ?: JSONArray()
            val quickReplies = List(quickArr.length()) { idx ->
                quickArr.optString(idx, "").trim().take(160)
            }.filter { it.isNotEmpty() }.take(10)

            val docRef = db.collection("business_profiles").document(cleanUid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                docRef.set(
                    mapOf(
                        "ownerUid" to cleanUid,
                        "businessName" to businessName,
                        "category" to category,
                        "description" to description,
                        "location" to location,
                        "contactPhone" to contactPhone,
                        "businessHours" to businessHours,
                        "welcomeMessage" to welcomeMessage,
                        "awayMessage" to awayMessage,
                        "automatedRepliesEnabled" to automatedRepliesEnabled,
                        "quickReplies" to quickReplies,
                        "avatarColor" to avatarColor,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "businessName" to businessName,
                        "category" to category,
                        "description" to description,
                        "location" to location,
                        "contactPhone" to contactPhone,
                        "businessHours" to businessHours,
                        "welcomeMessage" to welcomeMessage,
                        "awayMessage" to awayMessage,
                        "automatedRepliesEnabled" to automatedRepliesEnabled,
                        "quickReplies" to quickReplies,
                        "avatarColor" to avatarColor,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertBusinessProduct(rawJson: String): Result<String> {
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("User not signed in"))
        val cleanUid = sanitizeFirestoreId(uid)
        val obj = JSONObject(rawJson)
        val rawId = obj.optString("productId", obj.optString("id", ""))
        val productId = sanitizeFirestoreId(rawId).ifBlank { buildBusinessProductId() }
        val path = "business_products/$productId"
        return try {
            val title = obj.optString("title", "").trim().take(80)
            require(title.isNotEmpty()) { "Product title is required." }
            val description = obj.optString("description", "").trim().take(240)
            val category = obj.optString("category", "General").trim().take(40).ifBlank { "General" }
            val priceUgx = obj.optLong("priceUgx", 100L).coerceIn(100L, 50_000_000L)
            val inStock = obj.optBoolean("inStock", true)
            val badgeColor = obj.optString("badgeColor", "#0d9d14").trim().take(40).ifBlank { "#0d9d14" }

            val docRef = db.collection("business_products").document(productId)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                docRef.set(
                    mapOf(
                        "productId" to productId,
                        "businessId" to cleanUid,
                        "ownerUid" to cleanUid,
                        "title" to title,
                        "description" to description,
                        "category" to category,
                        "priceUgx" to priceUgx,
                        "inStock" to inStock,
                        "badgeColor" to badgeColor,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "title" to title,
                        "description" to description,
                        "category" to category,
                        "priceUgx" to priceUgx,
                        "inStock" to inStock,
                        "badgeColor" to badgeColor,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(productId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBusinessProduct(productId: String): Result<Unit> {
        val cleanId = sanitizeFirestoreId(productId)
        val path = "business_products/$cleanId"
        return try {
            requireUid()
            require(cleanId.isNotBlank()) { "Invalid product ID" }
            db.collection("business_products").document(cleanId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
