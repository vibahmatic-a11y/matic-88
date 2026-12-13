package com.example.data

import android.content.Context
import androidx.annotation.Keep
import androidx.core.content.edit
import com.example.BuildConfig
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
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

internal const val LIVE_CONFIG_ADMIN_EMAIL = "vibahmatic@gmail.com"
private const val LIVE_CONFIG_PREFS = "vmchat_live_config"
private const val LIVE_CONFIG_JSON_KEY = "cached_live_config_json"
private const val LIVE_CONFIG_DISMISSED_TEXT_KEY = "dismissed_announcement_text"
private const val LIVE_CONFIG_DISMISSED_UPGRADE_CODE_KEY = "dismissed_upgrade_version_code"

@Keep
@IgnoreExtraProperties
data class LiveConfig(
    @DocumentId val id: String = "",
    val latestVersionCode: Long = BuildConfig.VERSION_CODE.toLong(),
    val latestVersionName: String = BuildConfig.VERSION_NAME,
    val updateUrl: String = "",
    val announcementTitle: String = "",
    val announcementText: String = "",
    val airtelLiveEnabled: Boolean = true,
    val merchantCode: String = BuildConfig.AIRTEL_MERCHANT_CODE,
    val merchantNumber: String = BuildConfig.AIRTEL_MERCHANT_NUMBER,
    val serverBaseUrl: String = BuildConfig.VM_SERVER_BASE_URL,
    val updatedBy: String = "",
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "",
    val forceUpdate: Boolean = false,
    val callsEnabled: Boolean = true,
    val shopEnabled: Boolean = true,
    val tickerVisible: Boolean = false,
    val tickerText: String = "",
    val tickerFont: String = "Kalam",
    val tickerTextColor: String = "green",
    val tickerOutline: Boolean = true,
    val tickerOutlineColor: String = "black",
    val tickerScroll: Boolean = true,
    val tickerSpeed: Long = 50L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun hasAvailableUpdate(installedVersionCode: Int = BuildConfig.VERSION_CODE): Boolean {
        return latestVersionCode > installedVersionCode && updateUrl.startsWith("https://")
    }

    fun isForceUpdateRequired(installedVersionCode: Int = BuildConfig.VERSION_CODE): Boolean {
        return forceUpdate && hasAvailableUpdate(installedVersionCode)
    }

    fun toJsonObject(): JSONObject {
        return JSONObject().apply {
            put("latestVersionCode", latestVersionCode)
            put("latestVersionName", latestVersionName)
            put("updateUrl", updateUrl)
            put("announcementTitle", announcementTitle)
            put("announcementText", announcementText)
            put("airtelLiveEnabled", airtelLiveEnabled)
            put("merchantCode", merchantCode)
            put("merchantNumber", merchantNumber)
            put("serverBaseUrl", serverBaseUrl)
            put("updatedBy", updatedBy)
            put("maintenanceMode", maintenanceMode)
            put("maintenanceMessage", maintenanceMessage)
            put("forceUpdate", forceUpdate)
            put("callsEnabled", callsEnabled)
            put("shopEnabled", shopEnabled)
            put("tickerVisible", tickerVisible)
            put("tickerText", tickerText)
            put("tickerFont", tickerFont)
            put("tickerTextColor", tickerTextColor)
            put("tickerOutline", tickerOutline)
            put("tickerOutlineColor", tickerOutlineColor)
            put("tickerScroll", tickerScroll)
            put("tickerSpeed", tickerSpeed)
        }
    }

    fun toJsonString(): String = toJsonObject().toString()

    companion object {
        val ALLOWED_TICKER_FONTS = listOf("Kalam", "Sans", "Serif", "Mono", "Cursive")
        val ALLOWED_TICKER_COLORS = listOf("green", "emerald", "white", "yellow", "cyan", "red", "orange", "pink")
        val ALLOWED_TICKER_OUTLINE_COLORS = listOf("black", "white", "green", "blue", "red")

        fun sanitizeTickerFont(raw: String?): String =
            raw?.trim()?.takeIf { it in ALLOWED_TICKER_FONTS } ?: "Kalam"

        fun sanitizeTickerTextColor(raw: String?): String =
            raw?.trim()?.takeIf { it in ALLOWED_TICKER_COLORS } ?: "green"

        fun sanitizeTickerOutlineColor(raw: String?): String =
            raw?.trim()?.takeIf { it in ALLOWED_TICKER_OUTLINE_COLORS } ?: "black"

        fun fromJsonString(raw: String?): LiveConfig? {
            if (raw.isNullOrBlank()) return null
            return try {
                val obj = JSONObject(raw)
                LiveConfig(
                    latestVersionCode = obj.optLong("latestVersionCode", BuildConfig.VERSION_CODE.toLong())
                        .coerceIn(1L, 100000L),
                    latestVersionName = obj.optString("latestVersionName", BuildConfig.VERSION_NAME)
                        .ifBlank { BuildConfig.VERSION_NAME }
                        .take(32),
                    updateUrl = obj.optString("updateUrl", "")
                        .takeIf { it.isBlank() || it.startsWith("https://") }
                        .orEmpty()
                        .take(500),
                    announcementTitle = obj.optString("announcementTitle", "").take(80),
                    announcementText = obj.optString("announcementText", "").take(400),
                    airtelLiveEnabled = obj.optBoolean("airtelLiveEnabled", true),
                    merchantCode = obj.optString("merchantCode", BuildConfig.AIRTEL_MERCHANT_CODE)
                        .ifBlank { BuildConfig.AIRTEL_MERCHANT_CODE }
                        .take(32),
                    merchantNumber = obj.optString("merchantNumber", BuildConfig.AIRTEL_MERCHANT_NUMBER)
                        .ifBlank { BuildConfig.AIRTEL_MERCHANT_NUMBER }
                        .take(24),
                    serverBaseUrl = obj.optString("serverBaseUrl", BuildConfig.VM_SERVER_BASE_URL)
                        .takeIf { it.startsWith("https://") }
                        ?: BuildConfig.VM_SERVER_BASE_URL,
                    updatedBy = obj.optString("updatedBy", "").take(128),
                    maintenanceMode = obj.optBoolean("maintenanceMode", false),
                    maintenanceMessage = obj.optString("maintenanceMessage", "").take(400),
                    forceUpdate = obj.optBoolean("forceUpdate", false),
                    callsEnabled = obj.optBoolean("callsEnabled", true),
                    shopEnabled = obj.optBoolean("shopEnabled", true),
                    tickerVisible = obj.optBoolean("tickerVisible", false),
                    tickerText = obj.optString("tickerText", "").take(500),
                    tickerFont = sanitizeTickerFont(obj.optString("tickerFont", "Kalam")),
                    tickerTextColor = sanitizeTickerTextColor(obj.optString("tickerTextColor", "green")),
                    tickerOutline = obj.optBoolean("tickerOutline", true),
                    tickerOutlineColor = sanitizeTickerOutlineColor(obj.optString("tickerOutlineColor", "black")),
                    tickerScroll = obj.optBoolean("tickerScroll", true),
                    tickerSpeed = obj.optLong("tickerSpeed", 50L).coerceIn(10L, 150L),
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

fun isLiveConfigAdmin(user: FirebaseUser?): Boolean {
    if (user == null) return false
    return user.isEmailVerified && user.email.equals(LIVE_CONFIG_ADMIN_EMAIL, ignoreCase = true)
}

class LiveConfigRepository(
    context: Context,
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.applicationContext.getString(R.string.firestore_database_id)
    ),
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private val prefs = context.applicationContext.getSharedPreferences(LIVE_CONFIG_PREFS, Context.MODE_PRIVATE)

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) {
            "User must be signed in before accessing live configuration."
        }
        return uid
    }

    fun getCachedConfig(): LiveConfig {
        return LiveConfig.fromJsonString(prefs.getString(LIVE_CONFIG_JSON_KEY, null)) ?: LiveConfig()
    }

    fun saveCachedConfig(config: LiveConfig) {
        prefs.edit { putString(LIVE_CONFIG_JSON_KEY, config.toJsonString()) }
        liveConfigUpdates.tryEmit(config)
    }

    fun getDismissedAnnouncementText(): String {
        return prefs.getString(LIVE_CONFIG_DISMISSED_TEXT_KEY, null).orEmpty()
    }

    fun setDismissedAnnouncementText(text: String) {
        prefs.edit { putString(LIVE_CONFIG_DISMISSED_TEXT_KEY, text) }
    }

    fun getDismissedUpgradeVersionCode(): Long {
        return prefs.getLong(LIVE_CONFIG_DISMISSED_UPGRADE_CODE_KEY, 0L)
    }

    fun setDismissedUpgradeVersionCode(versionCode: Long) {
        prefs.edit { putLong(LIVE_CONFIG_DISMISSED_UPGRADE_CODE_KEY, versionCode) }
    }

    fun observeLiveConfig(): Flow<LiveConfig> = flow {
        val uid = requireUserId()
        val docPath = "app_config/live"
        val firestoreFlow = db.collection("app_config")
            .document("live")
            .snapshots()
            .map { snapshot ->
                val resolved = if (snapshot.exists()) {
                    snapshot.toObject(
                        LiveConfig::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: LiveConfig()
                } else {
                    getCachedConfig()
                }
                if (snapshot.exists()) {
                    prefs.edit { putString(LIVE_CONFIG_JSON_KEY, resolved.toJsonString()) }
                }
                resolved
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, OperationType.GET, docPath)
                }
                emit(getCachedConfig())
            }
        emitAll(merge(firestoreFlow, liveConfigUpdates))
    }

    suspend fun publishLiveConfig(
        latestVersionCode: Long,
        latestVersionName: String,
        updateUrl: String,
        announcementTitle: String,
        announcementText: String,
        airtelLiveEnabled: Boolean,
        merchantCode: String,
        merchantNumber: String,
        serverBaseUrl: String,
    ): Result<Unit> {
        val docPath = "app_config/live"
        return try {
            val user = auth.currentUser
            check(user != null && isLiveConfigAdmin(user)) {
                "Only verified admin ($LIVE_CONFIG_ADMIN_EMAIL) can publish live config updates."
            }
            val uid = user.uid

            val cleanVersionCode = latestVersionCode
            require(cleanVersionCode in 1L..100000L) {
                "Version code must be between 1 and 100000."
            }
            val cleanVersionName = latestVersionName.trim()
            require(cleanVersionName.length in 1..32) {
                "Version name must be between 1 and 32 characters."
            }
            val cleanUpdateUrl = updateUrl.trim()
            require(cleanUpdateUrl.isEmpty() || (cleanUpdateUrl.startsWith("https://") && cleanUpdateUrl.length <= 500)) {
                "Update link must be empty or start with https://"
            }
            val cleanTitle = announcementTitle.trim().take(80)
            val cleanBody = announcementText.trim().take(400)
            val cleanMerchantCode = merchantCode.trim()
            require(cleanMerchantCode.length in 2..32) {
                "Merchant code must be 2 to 32 characters."
            }
            val cleanMerchantNumber = merchantNumber.trim()
            require(cleanMerchantNumber.length in 7..24) {
                "Merchant number must be 7 to 24 characters."
            }
            val cleanServerUrl = serverBaseUrl.trim()
            require(cleanServerUrl.startsWith("https://") && cleanServerUrl.length in 8..250) {
                "Server URL must start with https://"
            }

            val docRef = db.collection("app_config").document("live")
            val existing = docRef.get().await()

            val currentCached = getCachedConfig()
            val prevMaintenanceMode = existing.getBoolean("maintenanceMode") ?: currentCached.maintenanceMode
            val prevMaintenanceMessage = existing.getString("maintenanceMessage") ?: currentCached.maintenanceMessage
            val prevForceUpdate = existing.getBoolean("forceUpdate") ?: currentCached.forceUpdate
            val prevCallsEnabled = existing.getBoolean("callsEnabled") ?: currentCached.callsEnabled
            val prevShopEnabled = existing.getBoolean("shopEnabled") ?: currentCached.shopEnabled
            val prevTickerVisible = existing.getBoolean("tickerVisible") ?: currentCached.tickerVisible
            val prevTickerText = existing.getString("tickerText") ?: currentCached.tickerText
            val prevTickerFont = LiveConfig.sanitizeTickerFont(existing.getString("tickerFont") ?: currentCached.tickerFont)
            val prevTickerColor = LiveConfig.sanitizeTickerTextColor(existing.getString("tickerTextColor") ?: currentCached.tickerTextColor)
            val prevTickerOutline = existing.getBoolean("tickerOutline") ?: currentCached.tickerOutline
            val prevTickerOutlineColor = LiveConfig.sanitizeTickerOutlineColor(existing.getString("tickerOutlineColor") ?: currentCached.tickerOutlineColor)
            val prevTickerScroll = existing.getBoolean("tickerScroll") ?: currentCached.tickerScroll
            val prevTickerSpeed = (existing.getLong("tickerSpeed") ?: currentCached.tickerSpeed).coerceIn(10L, 150L)

            if (!existing.exists()) {
                val createPayload = mapOf<String, Any>(
                    "latestVersionCode" to cleanVersionCode,
                    "latestVersionName" to cleanVersionName,
                    "updateUrl" to cleanUpdateUrl,
                    "announcementTitle" to cleanTitle,
                    "announcementText" to cleanBody,
                    "airtelLiveEnabled" to airtelLiveEnabled,
                    "merchantCode" to cleanMerchantCode,
                    "merchantNumber" to cleanMerchantNumber,
                    "serverBaseUrl" to cleanServerUrl,
                    "updatedBy" to uid,
                    "maintenanceMode" to prevMaintenanceMode,
                    "maintenanceMessage" to prevMaintenanceMessage.trim().take(400),
                    "forceUpdate" to prevForceUpdate,
                    "callsEnabled" to prevCallsEnabled,
                    "shopEnabled" to prevShopEnabled,
                    "tickerVisible" to prevTickerVisible,
                    "tickerText" to prevTickerText.trim().take(500),
                    "tickerFont" to prevTickerFont,
                    "tickerTextColor" to prevTickerColor,
                    "tickerOutline" to prevTickerOutline,
                    "tickerOutlineColor" to prevTickerOutlineColor,
                    "tickerScroll" to prevTickerScroll,
                    "tickerSpeed" to prevTickerSpeed,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf<String, Any>(
                    "latestVersionCode" to cleanVersionCode,
                    "latestVersionName" to cleanVersionName,
                    "updateUrl" to cleanUpdateUrl,
                    "announcementTitle" to cleanTitle,
                    "announcementText" to cleanBody,
                    "airtelLiveEnabled" to airtelLiveEnabled,
                    "merchantCode" to cleanMerchantCode,
                    "merchantNumber" to cleanMerchantNumber,
                    "serverBaseUrl" to cleanServerUrl,
                    "updatedBy" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            }

            saveCachedConfig(
                LiveConfig(
                    id = "live",
                    latestVersionCode = cleanVersionCode,
                    latestVersionName = cleanVersionName,
                    updateUrl = cleanUpdateUrl,
                    announcementTitle = cleanTitle,
                    announcementText = cleanBody,
                    airtelLiveEnabled = airtelLiveEnabled,
                    merchantCode = cleanMerchantCode,
                    merchantNumber = cleanMerchantNumber,
                    serverBaseUrl = cleanServerUrl,
                    updatedBy = uid,
                    maintenanceMode = prevMaintenanceMode,
                    maintenanceMessage = prevMaintenanceMessage,
                    forceUpdate = prevForceUpdate,
                    callsEnabled = prevCallsEnabled,
                    shopEnabled = prevShopEnabled,
                    tickerVisible = prevTickerVisible,
                    tickerText = prevTickerText,
                    tickerFont = prevTickerFont,
                    tickerTextColor = prevTickerColor,
                    tickerOutline = prevTickerOutline,
                    tickerOutlineColor = prevTickerOutlineColor,
                    tickerScroll = prevTickerScroll,
                    tickerSpeed = prevTickerSpeed,
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun publishDeveloperControls(
        baseConfig: LiveConfig,
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        forceUpdate: Boolean,
        callsEnabled: Boolean,
        shopEnabled: Boolean,
    ): Result<Unit> {
        val docPath = "app_config/live"
        return try {
            val user = auth.currentUser
            check(user != null && isLiveConfigAdmin(user)) {
                "Only verified developer ($LIVE_CONFIG_ADMIN_EMAIL) can update developer controls."
            }
            val uid = user.uid
            val cleanMaintMsg = maintenanceMessage.trim().take(400)

            val docRef = db.collection("app_config").document("live")
            val existing = docRef.get().await()

            if (!existing.exists()) {
                val cleanVersionName = baseConfig.latestVersionName.trim().ifBlank { BuildConfig.VERSION_NAME }.take(32)
                val cleanVersionCode = baseConfig.latestVersionCode.coerceIn(1L, 100000L)
                val cleanUpdateUrl = baseConfig.updateUrl.trim().takeIf { it.isEmpty() || it.startsWith("https://") }?.take(500).orEmpty()
                val cleanMerchantCode = baseConfig.merchantCode.trim().ifBlank { BuildConfig.AIRTEL_MERCHANT_CODE }.take(32)
                val cleanMerchantNumber = baseConfig.merchantNumber.trim().ifBlank { BuildConfig.AIRTEL_MERCHANT_NUMBER }.take(24)
                val cleanServerUrl = baseConfig.serverBaseUrl.trim().takeIf { it.startsWith("https://") }?.take(250) ?: BuildConfig.VM_SERVER_BASE_URL

                val createPayload = mapOf<String, Any>(
                    "latestVersionCode" to cleanVersionCode,
                    "latestVersionName" to cleanVersionName,
                    "updateUrl" to cleanUpdateUrl,
                    "announcementTitle" to baseConfig.announcementTitle.trim().take(80),
                    "announcementText" to baseConfig.announcementText.trim().take(400),
                    "airtelLiveEnabled" to baseConfig.airtelLiveEnabled,
                    "merchantCode" to cleanMerchantCode,
                    "merchantNumber" to cleanMerchantNumber,
                    "serverBaseUrl" to cleanServerUrl,
                    "updatedBy" to uid,
                    "maintenanceMode" to maintenanceMode,
                    "maintenanceMessage" to cleanMaintMsg,
                    "forceUpdate" to forceUpdate,
                    "callsEnabled" to callsEnabled,
                    "shopEnabled" to shopEnabled,
                    "tickerVisible" to baseConfig.tickerVisible,
                    "tickerText" to baseConfig.tickerText.trim().take(500),
                    "tickerFont" to LiveConfig.sanitizeTickerFont(baseConfig.tickerFont),
                    "tickerTextColor" to LiveConfig.sanitizeTickerTextColor(baseConfig.tickerTextColor),
                    "tickerOutline" to baseConfig.tickerOutline,
                    "tickerOutlineColor" to LiveConfig.sanitizeTickerOutlineColor(baseConfig.tickerOutlineColor),
                    "tickerScroll" to baseConfig.tickerScroll,
                    "tickerSpeed" to baseConfig.tickerSpeed.coerceIn(10L, 150L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf<String, Any>(
                    "maintenanceMode" to maintenanceMode,
                    "maintenanceMessage" to cleanMaintMsg,
                    "forceUpdate" to forceUpdate,
                    "callsEnabled" to callsEnabled,
                    "shopEnabled" to shopEnabled,
                    "updatedBy" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            }

            saveCachedConfig(
                baseConfig.copy(
                    id = "live",
                    maintenanceMode = maintenanceMode,
                    maintenanceMessage = cleanMaintMsg,
                    forceUpdate = forceUpdate,
                    callsEnabled = callsEnabled,
                    shopEnabled = shopEnabled,
                    updatedBy = uid,
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun publishLiveTicker(
        baseConfig: LiveConfig,
        tickerVisible: Boolean,
        tickerText: String,
        tickerFont: String,
        tickerTextColor: String,
        tickerOutline: Boolean,
        tickerOutlineColor: String,
        tickerScroll: Boolean,
        tickerSpeed: Long,
    ): Result<Unit> {
        val docPath = "app_config/live"
        return try {
            val user = auth.currentUser
            check(user != null && isLiveConfigAdmin(user)) {
                "Only verified developer ($LIVE_CONFIG_ADMIN_EMAIL) can broadcast live ticker text."
            }
            val uid = user.uid
            val cleanText = tickerText.trim().take(500)
            val cleanFont = LiveConfig.sanitizeTickerFont(tickerFont)
            val cleanTextColor = LiveConfig.sanitizeTickerTextColor(tickerTextColor)
            val cleanOutlineColor = LiveConfig.sanitizeTickerOutlineColor(tickerOutlineColor)
            val cleanSpeed = tickerSpeed.coerceIn(10L, 150L)

            val docRef = db.collection("app_config").document("live")
            val existing = docRef.get().await()

            if (!existing.exists() || existing.getTimestamp("createdAt") == null) {
                val cleanVersionName = baseConfig.latestVersionName.trim().ifBlank { BuildConfig.VERSION_NAME }.take(32)
                val cleanVersionCode = baseConfig.latestVersionCode.coerceIn(1L, 100000L)
                val cleanUpdateUrl = baseConfig.updateUrl.trim().takeIf { it.isEmpty() || it.startsWith("https://") }?.take(500).orEmpty()
                val cleanMerchantCode = baseConfig.merchantCode.trim().ifBlank { BuildConfig.AIRTEL_MERCHANT_CODE }.take(32)
                val cleanMerchantNumber = baseConfig.merchantNumber.trim().ifBlank { BuildConfig.AIRTEL_MERCHANT_NUMBER }.take(24)
                val cleanServerUrl = baseConfig.serverBaseUrl.trim().takeIf { it.startsWith("https://") }?.take(250) ?: BuildConfig.VM_SERVER_BASE_URL

                val createPayload = mapOf<String, Any>(
                    "latestVersionCode" to cleanVersionCode,
                    "latestVersionName" to cleanVersionName,
                    "updateUrl" to cleanUpdateUrl,
                    "announcementTitle" to baseConfig.announcementTitle.trim().take(80),
                    "announcementText" to baseConfig.announcementText.trim().take(400),
                    "airtelLiveEnabled" to baseConfig.airtelLiveEnabled,
                    "merchantCode" to cleanMerchantCode,
                    "merchantNumber" to cleanMerchantNumber,
                    "serverBaseUrl" to cleanServerUrl,
                    "updatedBy" to uid,
                    "maintenanceMode" to baseConfig.maintenanceMode,
                    "maintenanceMessage" to baseConfig.maintenanceMessage.trim().take(400),
                    "forceUpdate" to baseConfig.forceUpdate,
                    "callsEnabled" to baseConfig.callsEnabled,
                    "shopEnabled" to baseConfig.shopEnabled,
                    "tickerVisible" to tickerVisible,
                    "tickerText" to cleanText,
                    "tickerFont" to cleanFont,
                    "tickerTextColor" to cleanTextColor,
                    "tickerOutline" to tickerOutline,
                    "tickerOutlineColor" to cleanOutlineColor,
                    "tickerScroll" to tickerScroll,
                    "tickerSpeed" to cleanSpeed,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf<String, Any>(
                    "tickerVisible" to tickerVisible,
                    "tickerText" to cleanText,
                    "tickerFont" to cleanFont,
                    "tickerTextColor" to cleanTextColor,
                    "tickerOutline" to tickerOutline,
                    "tickerOutlineColor" to cleanOutlineColor,
                    "tickerScroll" to tickerScroll,
                    "tickerSpeed" to cleanSpeed,
                    "updatedBy" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            }

            saveCachedConfig(
                baseConfig.copy(
                    id = "live",
                    tickerVisible = tickerVisible,
                    tickerText = cleanText,
                    tickerFont = cleanFont,
                    tickerTextColor = cleanTextColor,
                    tickerOutline = tickerOutline,
                    tickerOutlineColor = cleanOutlineColor,
                    tickerScroll = tickerScroll,
                    tickerSpeed = cleanSpeed,
                    updatedBy = uid,
                )
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun sendOneTapUpgrade(
        baseConfig: LiveConfig,
        updateUrl: String,
        versionName: String,
        upgradeMessage: String,
        forceUpgrade: Boolean,
        urlVerifier: suspend (String) -> EndpointProbeResult = DeveloperDiagnostics::verifyUpgradeDownloadUrl,
    ): Result<LiveConfig> {
        val docPath = "app_config/live"
        return try {
            val user = auth.currentUser
            check(user != null && isLiveConfigAdmin(user)) {
                "Only verified developer ($LIVE_CONFIG_ADMIN_EMAIL) can send app upgrades."
            }
            val uid = user.uid

            val cleanUrl = DeveloperDiagnostics.normalizeUpgradeDownloadUrl(updateUrl).take(500)
            require(cleanUrl.startsWith("https://")) {
                "Enter a valid https:// APK download link (e.g. Google Drive, Dropbox, or GitHub public release)."
            }
            val probe = urlVerifier(cleanUrl)
            require(probe.ok) {
                "Upgrade link check failed (${probe.detail}). Upload your APK first (e.g. Google Drive or Dropbox) and paste that working https:// link."
            }

            val highestKnown = maxOf(baseConfig.latestVersionCode, BuildConfig.VERSION_CODE.toLong())
            val nextVersionCode = (highestKnown + 1L).coerceIn(1L, 100000L)
            val cleanVersionName = versionName.trim()
                .ifBlank { "${BuildConfig.VERSION_NAME}.${nextVersionCode}" }
                .take(32)
            val cleanTitle = "Reinstall VM Chat"
            val cleanBody = upgradeMessage.trim()
                .ifBlank { "VM Chat v$cleanVersionName is ready! Tap Reinstall VM Chat to download and upgrade now." }
                .take(400)

            val docRef = db.collection("app_config").document("live")
            val existing = docRef.get().await()

            val cleanMerchantCode = baseConfig.merchantCode.trim().ifBlank { BuildConfig.AIRTEL_MERCHANT_CODE }.take(32)
            val cleanMerchantNumber = baseConfig.merchantNumber.trim().ifBlank { BuildConfig.AIRTEL_MERCHANT_NUMBER }.take(24)
            val cleanServerUrl = baseConfig.serverBaseUrl.trim().takeIf { it.startsWith("https://") }?.take(250)
                ?: BuildConfig.VM_SERVER_BASE_URL

            if (!existing.exists() || existing.getTimestamp("createdAt") == null) {
                val createPayload = mapOf<String, Any>(
                    "latestVersionCode" to nextVersionCode,
                    "latestVersionName" to cleanVersionName,
                    "updateUrl" to cleanUrl,
                    "announcementTitle" to cleanTitle,
                    "announcementText" to cleanBody,
                    "airtelLiveEnabled" to baseConfig.airtelLiveEnabled,
                    "merchantCode" to cleanMerchantCode,
                    "merchantNumber" to cleanMerchantNumber,
                    "serverBaseUrl" to cleanServerUrl,
                    "updatedBy" to uid,
                    "maintenanceMode" to baseConfig.maintenanceMode,
                    "maintenanceMessage" to baseConfig.maintenanceMessage.trim().take(400),
                    "forceUpdate" to forceUpgrade,
                    "callsEnabled" to baseConfig.callsEnabled,
                    "shopEnabled" to baseConfig.shopEnabled,
                    "tickerVisible" to baseConfig.tickerVisible,
                    "tickerText" to baseConfig.tickerText.trim().take(500),
                    "tickerFont" to LiveConfig.sanitizeTickerFont(baseConfig.tickerFont),
                    "tickerTextColor" to LiveConfig.sanitizeTickerTextColor(baseConfig.tickerTextColor),
                    "tickerOutline" to baseConfig.tickerOutline,
                    "tickerOutlineColor" to LiveConfig.sanitizeTickerOutlineColor(baseConfig.tickerOutlineColor),
                    "tickerScroll" to baseConfig.tickerScroll,
                    "tickerSpeed" to baseConfig.tickerSpeed.coerceIn(10L, 150L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf<String, Any>(
                    "latestVersionCode" to nextVersionCode,
                    "latestVersionName" to cleanVersionName,
                    "updateUrl" to cleanUrl,
                    "announcementTitle" to cleanTitle,
                    "announcementText" to cleanBody,
                    "forceUpdate" to forceUpgrade,
                    "updatedBy" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            }

            // Dismiss upgrade prompt on the sender device so developer isn't nagged by their own push.
            setDismissedUpgradeVersionCode(nextVersionCode)

            val updatedConfig = baseConfig.copy(
                id = "live",
                latestVersionCode = nextVersionCode,
                latestVersionName = cleanVersionName,
                updateUrl = cleanUrl,
                announcementTitle = cleanTitle,
                announcementText = cleanBody,
                forceUpdate = forceUpgrade,
                updatedBy = uid,
            )
            saveCachedConfig(updatedConfig)
            Result.success(updatedConfig)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearActiveUpgrade(baseConfig: LiveConfig): Result<LiveConfig> {
        val docPath = "app_config/live"
        return try {
            val user = auth.currentUser
            check(user != null && isLiveConfigAdmin(user)) {
                "Only verified developer ($LIVE_CONFIG_ADMIN_EMAIL) can clear upgrade prompts."
            }
            val uid = user.uid
            val clearAnnouncement = baseConfig.announcementTitle.equals("Reinstall VM Chat", ignoreCase = true)
            val newTitle = if (clearAnnouncement) "" else baseConfig.announcementTitle.trim().take(80)
            val newBody = if (clearAnnouncement) "" else baseConfig.announcementText.trim().take(400)
            val targetVersionCode = maxOf(
                baseConfig.latestVersionCode.coerceIn(1L, 100000L),
                BuildConfig.VERSION_CODE.toLong(),
            )
            val docRef = db.collection("app_config").document("live")
            val existing = docRef.get().await()

            val cleanMerchantCode = baseConfig.merchantCode.trim().ifBlank { BuildConfig.AIRTEL_MERCHANT_CODE }.take(32)
            val cleanMerchantNumber = baseConfig.merchantNumber.trim().ifBlank { BuildConfig.AIRTEL_MERCHANT_NUMBER }.take(24)
            val cleanServerUrl = baseConfig.serverBaseUrl.trim().takeIf { it.startsWith("https://") }?.take(250)
                ?: BuildConfig.VM_SERVER_BASE_URL

            if (!existing.exists() || existing.getTimestamp("createdAt") == null) {
                val createPayload = mapOf<String, Any>(
                    "latestVersionCode" to targetVersionCode,
                    "latestVersionName" to BuildConfig.VERSION_NAME,
                    "updateUrl" to "",
                    "announcementTitle" to newTitle,
                    "announcementText" to newBody,
                    "airtelLiveEnabled" to baseConfig.airtelLiveEnabled,
                    "merchantCode" to cleanMerchantCode,
                    "merchantNumber" to cleanMerchantNumber,
                    "serverBaseUrl" to cleanServerUrl,
                    "updatedBy" to uid,
                    "maintenanceMode" to baseConfig.maintenanceMode,
                    "maintenanceMessage" to baseConfig.maintenanceMessage.trim().take(400),
                    "forceUpdate" to false,
                    "callsEnabled" to baseConfig.callsEnabled,
                    "shopEnabled" to baseConfig.shopEnabled,
                    "tickerVisible" to baseConfig.tickerVisible,
                    "tickerText" to baseConfig.tickerText.trim().take(500),
                    "tickerFont" to LiveConfig.sanitizeTickerFont(baseConfig.tickerFont),
                    "tickerTextColor" to LiveConfig.sanitizeTickerTextColor(baseConfig.tickerTextColor),
                    "tickerOutline" to baseConfig.tickerOutline,
                    "tickerOutlineColor" to LiveConfig.sanitizeTickerOutlineColor(baseConfig.tickerOutlineColor),
                    "tickerScroll" to baseConfig.tickerScroll,
                    "tickerSpeed" to baseConfig.tickerSpeed.coerceIn(10L, 150L),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf<String, Any>(
                    "updateUrl" to "",
                    "forceUpdate" to false,
                    "announcementTitle" to newTitle,
                    "announcementText" to newBody,
                    "updatedBy" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            }

            val updatedConfig = baseConfig.copy(
                id = "live",
                latestVersionCode = targetVersionCode,
                updateUrl = "",
                announcementTitle = newTitle,
                announcementText = newBody,
                forceUpdate = false,
                updatedBy = uid,
            )
            saveCachedConfig(updatedConfig)
            Result.success(updatedConfig)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private companion object {
        val liveConfigUpdates = MutableSharedFlow<LiveConfig>(extraBufferCapacity = 8)
    }
}
