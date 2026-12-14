package com.example.data

import android.content.Context
import com.example.BuildConfig
import com.example.R
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

internal object DeveloperPasscodeGate {
    private const val SALT = "vmchat.dev.permanent.lock.v1:"
    // Salted SHA-256 digest (hex) for the permanent developer passcode
    private const val EXPECTED_DIGEST_HEX = "ec67ca324bb5496107ee1ec269da05b18d844309c8372be8d41d5252c84081d0"
    const val MAX_FAILED_ATTEMPTS = 5
    const val LOCKOUT_DURATION_MS = 30_000L

    internal fun digestHex(candidate: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((SALT + candidate).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyPassword(candidate: String): Boolean {
        if (candidate.isEmpty()) return false
        val actualBytes = digestHex(candidate).toByteArray(Charsets.US_ASCII)
        val expectedBytes = EXPECTED_DIGEST_HEX.toByteArray(Charsets.US_ASCII)
        return MessageDigest.isEqual(actualBytes, expectedBytes)
    }

    fun canEnterDeveloperMode(user: FirebaseUser?, candidatePassword: String): Boolean {
        return isLiveConfigAdmin(user) && verifyPassword(candidatePassword)
    }
}

data class WebConsoleEntry(
    val timestampMs: Long,
    val level: String,
    val lineNumber: Int,
    val sourceId: String,
    val message: String,
)

data class EndpointProbeResult(
    val label: String,
    val url: String,
    val ok: Boolean,
    val statusCode: Int?,
    val latencyMs: Long,
    val detail: String,
)

data class StorageSnapshot(
    val kvCount: Int = 0,
    val kvBytes: Long = 0L,
    val kvKeys: List<String> = emptyList(),
    val cacheFileCount: Int = 0,
    val cacheBytes: Long = 0L,
)

internal object DeveloperDiagnostics {
    suspend fun probeEndpoint(label: String, rawUrl: String): EndpointProbeResult = withContext(Dispatchers.IO) {
        val cleanUrl = rawUrl.trim()
        if (!cleanUrl.startsWith("https://")) {
            return@withContext EndpointProbeResult(
                label = label,
                url = cleanUrl,
                ok = false,
                statusCode = null,
                latencyMs = 0L,
                detail = "Requires https:// URL",
            )
        }
        val started = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 6000
                readTimeout = 6000
                instanceFollowRedirects = true
            }
            var code = conn.responseCode
            if (code == HttpURLConnection.HTTP_BAD_METHOD) {
                conn.disconnect()
                conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6000
                    readTimeout = 6000
                    instanceFollowRedirects = true
                }
                code = conn.responseCode
            }
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            EndpointProbeResult(
                label = label,
                url = cleanUrl,
                ok = code in 200..499,
                statusCode = code,
                latencyMs = elapsed,
                detail = "HTTP $code in ${elapsed}ms",
            )
        } catch (e: Exception) {
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            EndpointProbeResult(
                label = label,
                url = cleanUrl,
                ok = false,
                statusCode = null,
                latencyMs = elapsed,
                detail = e.localizedMessage ?: e.javaClass.simpleName,
            )
        } finally {
            conn?.disconnect()
        }
    }

    const val DEFAULT_GITHUB_RELEASE_APK_URL =
        "https://github.com/vibahmatic-a11y/matic-88/releases/latest/download/vmchat.apk"

    fun normalizeUpgradeDownloadUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val brokenDefault = "${BuildConfig.VM_SERVER_BASE_URL.trimEnd('/')}/vmchat.apk"
        if (trimmed.equals(brokenDefault, ignoreCase = true) ||
            trimmed.equals("https://vm-chat-sever.onrender.com/vmchat.apk", ignoreCase = true)
        ) {
            return DEFAULT_GITHUB_RELEASE_APK_URL
        }
        if (trimmed.contains("dropbox.com/", ignoreCase = true)) {
            return when {
                trimmed.contains("?dl=0") -> trimmed.replace("?dl=0", "?dl=1")
                trimmed.contains("&dl=0") -> trimmed.replace("&dl=0", "&dl=1")
                else -> trimmed
            }
        }
        return trimmed
    }

    suspend fun verifyUpgradeDownloadUrl(rawUrl: String): EndpointProbeResult = withContext(Dispatchers.IO) {
        val cleanUrl = normalizeUpgradeDownloadUrl(rawUrl)
        if (!cleanUrl.startsWith("https://")) {
            return@withContext EndpointProbeResult(
                label = "Upgrade Link",
                url = cleanUrl,
                ok = false,
                statusCode = null,
                latencyMs = 0L,
                detail = "Must start with https://",
            )
        }
        val started = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(cleanUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Range", "bytes=0-511")
                setRequestProperty("User-Agent", "VMChat-UpgradeCheck/1.0")
                connectTimeout = 8000
                readTimeout = 8000
                instanceFollowRedirects = true
            }
            val code = conn.responseCode
            val contentType = conn.contentType.orEmpty().lowercase()
            val snippet = if (code >= 400 || contentType.contains("text/html") || contentType.contains("text/plain")) {
                val stream = if (code >= 400) conn.errorStream else conn.inputStream
                stream?.use { s ->
                    val buf = ByteArray(512)
                    val read = s.read(buf)
                    if (read > 0) String(buf, 0, read, Charsets.UTF_8) else ""
                }.orEmpty()
            } else {
                ""
            }
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            val looksLikeCannotGet = snippet.contains("Cannot GET", ignoreCase = true)
            val ok = code in 200..399 && !looksLikeCannotGet
            val detail = when {
                looksLikeCannotGet -> "HTTP $code: Cannot GET (file not hosted at this URL)"
                code == 404 -> "HTTP 404: Link not found on server"
                code >= 400 -> "HTTP $code error"
                else -> "Reachable (HTTP $code in ${elapsed}ms)"
            }
            EndpointProbeResult(
                label = "Upgrade Link",
                url = cleanUrl,
                ok = ok,
                statusCode = code,
                latencyMs = elapsed,
                detail = detail,
            )
        } catch (e: Exception) {
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)
            EndpointProbeResult(
                label = "Upgrade Link",
                url = cleanUrl,
                ok = false,
                statusCode = null,
                latencyMs = elapsed,
                detail = e.localizedMessage ?: e.javaClass.simpleName,
            )
        } finally {
            conn?.disconnect()
        }
    }

    fun inspectLocalStorage(context: Context): StorageSnapshot {
        val kvDir = File(context.filesDir, "vmchat_kv")
        val kvFiles = kvDir.listFiles()?.filter { it.isFile } ?: emptyList()
        val kvBytes = kvFiles.sumOf { it.length() }
        val kvKeys = kvFiles.map { it.name.removeSuffix(".json") }.sorted()

        val cacheDir = File(context.filesDir, "vmchat_cache")
        val cacheFiles = cacheDir.walkTopDown().filter { it.isFile }.toList()
        val cacheBytes = cacheFiles.sumOf { it.length() }

        return StorageSnapshot(
            kvCount = kvFiles.size,
            kvBytes = kvBytes,
            kvKeys = kvKeys,
            cacheFileCount = cacheFiles.size,
            cacheBytes = cacheBytes,
        )
    }

    fun deleteDeviceKvEntry(context: Context, keyName: String): Boolean {
        val safeName = keyName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val file = File(File(context.filesDir, "vmchat_kv"), "$safeName.json")
        return file.exists() && file.delete()
    }

    fun clearAppCacheStorage(context: Context): Int {
        val cacheDir = File(context.filesDir, "vmchat_cache")
        if (!cacheDir.exists()) return 0
        var removed = 0
        cacheDir.walkBottomUp().forEach { entry ->
            if (entry != cacheDir && entry.delete()) {
                if (!entry.isDirectory) removed++
            }
        }
        return removed
    }

    fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${"%.1f".format(bytes / 1024.0)} KB"
            else -> "${"%.2f".format(bytes / (1024.0 * 1024.0))} MB"
        }
    }

    fun buildDiagnosticsReport(
        context: Context,
        user: FirebaseUser?,
        liveConfig: LiveConfig,
        storage: StorageSnapshot,
    ): String {
        val dbId = context.getString(R.string.firestore_database_id)
        return buildString {
            appendLine("=== VM Chat Developer Diagnostics ===")
            appendLine("App: ${BuildConfig.APPLICATION_ID} v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Developer UID: ${user?.uid ?: "none"}")
            appendLine("Developer Email: ${user?.email ?: "none"} (verified=${user?.isEmailVerified == true})")
            appendLine("Firestore DB: $dbId")
            appendLine("Server URL: ${liveConfig.serverBaseUrl}")
            appendLine("Airtel Live: ${liveConfig.airtelLiveEnabled} | Code=${liveConfig.merchantCode} | Phone=${liveConfig.merchantNumber}")
            appendLine("Flags: maintenance=${liveConfig.maintenanceMode}, forceUpdate=${liveConfig.forceUpdate}, calls=${liveConfig.callsEnabled}, shop=${liveConfig.shopEnabled}")
            appendLine("Latest Version: ${liveConfig.latestVersionName} (${liveConfig.latestVersionCode})")
            appendLine("Storage KV: ${storage.kvCount} keys (${formatBytes(storage.kvBytes)})")
            appendLine("Storage Media Cache: ${storage.cacheFileCount} files (${formatBytes(storage.cacheBytes)})")
        }
    }
}
