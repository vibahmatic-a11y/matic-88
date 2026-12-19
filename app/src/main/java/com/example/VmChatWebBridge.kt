package com.example

import android.app.DownloadManager
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.credentials.CredentialManager
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.auth.signOutWithCredentialClear
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal const val ASSET_ORIGIN = "https://appassets.androidplatform.net"
internal const val START_URL = "$ASSET_ORIGIN/VM-Chat.html"
internal const val PROXY_PATH = "/__vm_proxy__"
internal const val CACHE_PATH_PREFIX = "/__vm_cache__/"

internal fun applyVideoFullscreenOrientation(activity: ComponentActivity?, landscape: Boolean) {
    val act = activity ?: return
    act.runOnUiThread {
        try {
            act.requestedOrientation = if (landscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            val win = act.window ?: return@runOnUiThread
            val controller = WindowCompat.getInsetsController(win, win.decorView)
            if (landscape) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        } catch (_: Exception) {
        }
    }
}

internal fun guessMimeType(path: String): String {
    val clean = path.substringBefore('?').substringBefore('#').lowercase()
    return when {
        clean.endsWith(".html") || clean.endsWith(".htm") -> "text/html"
        clean.endsWith(".js") || clean.endsWith(".mjs") -> "application/javascript"
        clean.endsWith(".css") -> "text/css"
        clean.endsWith(".json") -> "application/json"
        clean.endsWith(".svg") -> "image/svg+xml"
        clean.endsWith(".png") -> "image/png"
        clean.endsWith(".jpg") || clean.endsWith(".jpeg") -> "image/jpeg"
        clean.endsWith(".webp") -> "image/webp"
        clean.endsWith(".ico") -> "image/x-icon"
        clean.endsWith(".woff2") -> "font/woff2"
        clean.endsWith(".woff") -> "font/woff"
        clean.endsWith(".ttf") -> "font/ttf"
        clean.endsWith(".mp4") -> "video/mp4"
        clean.endsWith(".webm") -> "video/webm"
        clean.endsWith(".mov") -> "video/quicktime"
        clean.endsWith(".mp3") -> "audio/mpeg"
        clean.endsWith(".m4a") -> "audio/mp4"
        clean.endsWith(".ogg") -> "audio/ogg"
        clean.endsWith(".wav") -> "audio/wav"
        clean.endsWith(".pdf") -> "application/pdf"
        clean.endsWith(".zip") -> "application/zip"
        clean.endsWith(".wasm") -> "application/wasm"
        else -> "application/octet-stream"
    }
}

private fun sanitizeCacheSegment(raw: String): String {
    return raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(120).ifBlank { "default" }
}

private fun appCacheFile(context: Context, bucket: String, key: String): File {
    val dir = File(File(context.filesDir, "vmchat_cache"), sanitizeCacheSegment(bucket)).apply { mkdirs() }
    return File(dir, sanitizeCacheSegment(key))
}

private fun deviceKvFile(context: Context, key: String): File {
    val dir = File(context.filesDir, "vmchat_kv").apply { mkdirs() }
    return File(dir, "${sanitizeCacheSegment(key)}.json")
}

internal fun handleAppCacheRequest(context: Context, request: WebResourceRequest): WebResourceResponse {
    val path = request.url.path.orEmpty()
    val rel = path.removePrefix(CACHE_PATH_PREFIX)
    val slashIdx = rel.indexOf('/')
    if (slashIdx <= 0 || slashIdx >= rel.length - 1) {
        return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }
    val bucket = rel.substring(0, slashIdx)
    val key = rel.substring(slashIdx + 1)
    val file = appCacheFile(context, bucket, key)
    if (!file.exists() || !file.isFile) {
        return WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }

    val mimeFile = File(file.parentFile, "${file.name}.mime")
    val mimeType = try {
        if (mimeFile.exists()) mimeFile.readText().trim().ifBlank { guessMimeType(key) } else guessMimeType(key)
    } catch (_: Exception) {
        guessMimeType(key)
    }

    val totalLength = file.length()
    val rangeHeader = request.requestHeaders?.get("Range") ?: request.requestHeaders?.get("range")
    if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=") && totalLength > 0) {
        try {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val parts = spec.split('-')
            val rawStart = parts.getOrNull(0)?.trim().orEmpty()
            val rawEnd = parts.getOrNull(1)?.trim().orEmpty()
            val (start, end) = if (rawStart.isEmpty() && rawEnd.isNotEmpty()) {
                val suffixLength = rawEnd.toLong().coerceAtLeast(1L)
                val computedStart = (totalLength - suffixLength).coerceAtLeast(0L)
                computedStart to (totalLength - 1)
            } else {
                val parsedStart = rawStart.toLongOrNull() ?: 0L
                val parsedEnd = (rawEnd.toLongOrNull() ?: (totalLength - 1)).coerceAtMost(totalLength - 1)
                parsedStart to parsedEnd
            }
            if (start in 0..end && start < totalLength) {
                val chunkLength = end - start + 1
                val raf = RandomAccessFile(file, "r")
                raf.seek(start)
                val boundedStream = object : InputStream() {
                    private var remaining = chunkLength
                    override fun read(): Int {
                        if (remaining <= 0) return -1
                        val b = raf.read()
                        if (b >= 0) remaining--
                        return b
                    }

                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (remaining <= 0) return -1
                        val toRead = minOf(len.toLong(), remaining).toInt()
                        val readBytes = raf.read(b, off, toRead)
                        if (readBytes > 0) remaining -= readBytes
                        return readBytes
                    }

                    override fun close() {
                        raf.close()
                    }
                }
                val headers = mapOf(
                    "Access-Control-Allow-Origin" to "*",
                    "Accept-Ranges" to "bytes",
                    "Content-Range" to "bytes $start-$end/$totalLength",
                    "Content-Length" to chunkLength.toString(),
                    "Cache-Control" to "public, max-age=31536000",
                )
                return WebResourceResponse(mimeType, null, 206, "Partial Content", headers, boundedStream)
            }
        } catch (_: Exception) {
            // Fall back to full file response
        }
    }

    val headers = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Accept-Ranges" to "bytes",
        "Content-Length" to totalLength.toString(),
        "Cache-Control" to "public, max-age=31536000",
    )
    return WebResourceResponse(mimeType, null, 200, "OK", headers, file.inputStream())
}

internal fun normalizeChooserAcceptTypes(rawAcceptTypes: Array<String>?): Array<String> {
    if (rawAcceptTypes.isNullOrEmpty()) return arrayOf("*/*")
    val mimeMap = MimeTypeMap.getSingleton()
    val resolved = rawAcceptTypes
        .flatMap { it.split(',') }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .mapNotNull { token ->
            when {
                token == "*/*" -> "*/*"
                token.contains('/') -> token
                token.startsWith('.') && token.length > 1 -> {
                    mimeMap.getMimeTypeFromExtension(token.drop(1).lowercase())
                }
                else -> null
            }
        }
        .distinct()
    return if (resolved.isEmpty()) arrayOf("*/*") else resolved.toTypedArray()
}

private fun isPublicExternalUrl(rawUrl: String): URL? {
    val parsed = try {
        URL(rawUrl)
    } catch (_: Exception) {
        return null
    }
    val scheme = parsed.protocol.lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (!parsed.userInfo.isNullOrEmpty()) return null
    val host = parsed.host.lowercase().trim('[', ']', '.')
    if (host.isBlank() || host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")) {
        return null
    }
    return try {
        val addrs = InetAddress.getAllByName(host)
        if (addrs.isEmpty()) return null
        val unsafe = addrs.any { addr ->
            addr.isAnyLocalAddress ||
                addr.isLoopbackAddress ||
                addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress ||
                addr.isMulticastAddress
        }
        if (unsafe) null else parsed
    } catch (_: Exception) {
        null
    }
}

internal fun handleCorsProxyRequest(request: WebResourceRequest): WebResourceResponse {
    val targetUrl = request.url.getQueryParameter("url")?.trim().orEmpty()
    if (targetUrl.isBlank()) {
        return WebResourceResponse(
            "application/json",
            "UTF-8",
            400,
            "Bad Request",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream("""{"error":"Missing url parameter"}""".toByteArray())
        )
    }

    val method = request.method?.uppercase()?.takeIf { it == "HEAD" || it == "GET" } ?: "GET"
    var currentUrl = targetUrl
    var conn: HttpURLConnection? = null

    try {
        for (hop in 0..5) {
            val safeUrl = isPublicExternalUrl(currentUrl)
                ?: return WebResourceResponse(
                    "application/json",
                    "UTF-8",
                    403,
                    "Forbidden",
                    mapOf("Access-Control-Allow-Origin" to "*"),
                    ByteArrayInputStream("""{"error":"Blocked or invalid target URL"}""".toByteArray())
                )

            val nextConn = (safeUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = method
                connectTimeout = 15000
                readTimeout = 45000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                )
                setRequestProperty("Accept", "*/*")
                setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                val targetHost = safeUrl.host.lowercase()
                if (targetHost == "youtube.com" || targetHost.endsWith(".youtube.com") ||
                    targetHost == "googlevideo.com" || targetHost.endsWith(".googlevideo.com") ||
                    targetHost == "ytimg.com" || targetHost.endsWith(".ytimg.com")
                ) {
                    setRequestProperty("Referer", "https://www.youtube.com/")
                    setRequestProperty("Origin", "https://www.youtube.com")
                }
                val range = request.requestHeaders?.get("Range") ?: request.requestHeaders?.get("range")
                if (!range.isNullOrBlank()) {
                    setRequestProperty("Range", range)
                }
            }
            val code = nextConn.responseCode
            if (code in 300..399) {
                val loc = nextConn.getHeaderField("Location")
                nextConn.disconnect()
                if (loc.isNullOrBlank()) {
                    return WebResourceResponse(
                        "application/json",
                        "UTF-8",
                        502,
                        "Bad Gateway",
                        mapOf("Access-Control-Allow-Origin" to "*"),
                        ByteArrayInputStream("""{"error":"Invalid redirect from upstream"}""".toByteArray())
                    )
                }
                currentUrl = URL(safeUrl, loc).toString()
                continue
            }
            conn = nextConn
            break
        }

        val activeConn = conn ?: return WebResourceResponse(
            "application/json",
            "UTF-8",
            502,
            "Bad Gateway",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream("""{"error":"Too many redirects"}""".toByteArray())
        )

        val statusCode = activeConn.responseCode.coerceIn(200, 599)
        val reason = activeConn.responseMessage?.takeIf { it.isNotBlank() } ?: "OK"
        val rawContentType = activeConn.contentType ?: guessMimeType(currentUrl)
        val cleanMime = rawContentType.substringBefore(';').trim().ifBlank { "application/octet-stream" }

        val headers = mutableMapOf(
            "Access-Control-Allow-Origin" to "*",
            "Access-Control-Expose-Headers" to "Content-Length, Content-Range, Content-Type, Content-Disposition, Accept-Ranges",
            "Cache-Control" to "no-store"
        )
        activeConn.getHeaderField("Content-Length")?.let { headers["Content-Length"] = it }
        activeConn.getHeaderField("Content-Range")?.let { headers["Content-Range"] = it }
        activeConn.getHeaderField("Accept-Ranges")?.let { headers["Accept-Ranges"] = it }
        activeConn.getHeaderField("Content-Disposition")?.let { headers["Content-Disposition"] = it }
        headers["Content-Type"] = rawContentType

        val bodyStream = if (method == "HEAD") {
            activeConn.disconnect()
            ByteArrayInputStream(ByteArray(0))
        } else if (statusCode >= 400) {
            activeConn.errorStream ?: ByteArrayInputStream(ByteArray(0))
        } else {
            activeConn.inputStream
        }

        return WebResourceResponse(cleanMime, "UTF-8", statusCode, reason, headers, bodyStream)
    } catch (e: Exception) {
        conn?.disconnect()
        val msg = JSONObject.quote(e.localizedMessage ?: "Network proxy error")
        return WebResourceResponse(
            "application/json",
            "UTF-8",
            502,
            "Bad Gateway",
            mapOf("Access-Control-Allow-Origin" to "*"),
            ByteArrayInputStream("""{"error":$msg}""".toByteArray())
        )
    }
}

private data class ActivePhoneFileTransfer(
    val safeName: String,
    val mimeType: String,
    val outputStream: OutputStream,
    val mediaStoreUri: Uri?,
    val fallbackFile: File?,
)

private data class ActiveAppCacheTransfer(
    val tempFile: File,
    val finalFile: File,
    val mimeFile: File,
    val mimeType: String,
    val outputStream: OutputStream,
)

internal class VmChatAndroidBridge(
    private val activity: ComponentActivity,
    private val credentialManager: CredentialManager,
    private val authScope: CoroutineScope,
    private val userJsonProvider: () -> String,
    private val idTokenProvider: () -> String,
    private val liveConfigJsonProvider: () -> String = { "{}" },
    private val directoryUsersJsonProvider: () -> String = { "[]" },
    private val cloudChatsJsonProvider: () -> String = { "[]" },
    private val cloudMessagesJsonProvider: (String) -> String = { "[]" },
    private val onRefreshDirectoryUsers: () -> String = { "[]" },
    private val onSyncDirectoryProfile: (String) -> Unit = {},
    private val onCreateDirectChat: (String, String, String) -> String = { _, _, _ -> """{"error":"Unavailable"}""" },
    private val onCreateGroupChat: (String) -> String = { """{"error":"Unavailable"}""" },
    private val onSubscribeChatMessages: (String) -> Unit = {},
    private val onUnsubscribeChatMessages: (String) -> Unit = {},
    private val onSendChatMessage: (String, String, String, String, Boolean, String) -> String = { _, _, _, _, _, _ -> """{"error":"Unavailable"}""" },
    private val onSendChatMessageAsync: (String, String, String, String, String, Boolean, String) -> Unit = { _, _, _, _, _, _, _ -> },
    private val onDeleteChatMessageForAll: (String, String) -> Unit = { _, _ -> },
    private val onEditChatMessage: (String, String, String) -> Unit = { _, _, _ -> },
    private val onToggleChatMessageReaction: (String, String, String) -> Unit = { _, _, _ -> },
    private val onLoadOlderChatMessagesAsync: (String, String, Long, Long) -> Unit = { _, _, _, _ -> },
    private val onSyncNotificationPrefs: (String) -> Unit = {},
    private val onMarkChatRead: (String) -> Unit = {},
    private val onSetReadReceiptsEnabled: (Boolean) -> Unit = {},
    private val onReportUserActivity: (String, Boolean, Boolean, String, String, String) -> Unit = { _, _, _, _, _, _ -> },
    private val onActiveChatChanged: (String) -> Unit = {},
    private val onOpenVideoPlayer: () -> Unit = {},
    private val shopListingsJsonProvider: () -> String = { "[]" },
    private val businessProfilesJsonProvider: () -> String = { "[]" },
    private val businessProductsJsonProvider: () -> String = { "[]" },
    private val onUpsertShopListing: (String) -> String = { """{"ok":false,"error":"Unavailable"}""" },
    private val onUpdateShopListingStatus: (String, String) -> Unit = { _, _ -> },
    private val onDeleteShopListing: (String) -> Unit = {},
    private val onIncrementShopListingCounter: (String, String, Long, Boolean) -> Unit = { _, _, _, _ -> },
    private val onUpsertBusinessProfile: (String) -> String = { """{"ok":false,"error":"Unavailable"}""" },
    private val onUpsertBusinessProduct: (String) -> String = { """{"ok":false,"error":"Unavailable"}""" },
    private val onDeleteBusinessProduct: (String) -> Unit = {},
) {
    private val activeTransfers = ConcurrentHashMap<String, ActivePhoneFileTransfer>()
    private val activeCacheTransfers = ConcurrentHashMap<String, ActiveAppCacheTransfer>()

    fun closeAllTransfers() {
        val entries = activeTransfers.entries.toList()
        for ((key, transfer) in entries) {
            activeTransfers.remove(key)
            try {
                transfer.outputStream.close()
            } catch (_: Exception) {
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && transfer.mediaStoreUri != null) {
                try {
                    activity.contentResolver.delete(transfer.mediaStoreUri, null, null)
                } catch (_: Exception) {
                }
            }
        }
        val cacheEntries = activeCacheTransfers.entries.toList()
        for ((key, transfer) in cacheEntries) {
            activeCacheTransfers.remove(key)
            try {
                transfer.outputStream.close()
            } catch (_: Exception) {
            }
            transfer.tempFile.delete()
        }
    }

    fun resetCallAudioState() {
        setCallAudioState(active = false, speakerOn = false)
    }

    @JavascriptInterface
    fun putDeviceStore(key: String, jsonValue: String): Boolean {
        return try {
            val file = deviceKvFile(activity, key)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(jsonValue, Charsets.UTF_8)
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        } catch (_: Exception) {
            false
        }
    }

    @JavascriptInterface
    fun getDeviceStore(key: String): String {
        return try {
            val file = deviceKvFile(activity, key)
            if (file.exists() && file.isFile) file.readText(Charsets.UTF_8) else ""
        } catch (_: Exception) {
            ""
        }
    }

    @JavascriptInterface
    fun removeDeviceStore(key: String) {
        try {
            deviceKvFile(activity, key).delete()
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun beginAppCacheFile(bucket: String, key: String, mimeType: String): String {
        return try {
            val finalFile = appCacheFile(activity, bucket, key)
            val tempFile = File(finalFile.parentFile, "${finalFile.name}.${UUID.randomUUID()}.tmp")
            val mimeFile = File(finalFile.parentFile, "${finalFile.name}.mime")
            val id = UUID.randomUUID().toString()
            activeCacheTransfers[id] = ActiveAppCacheTransfer(
                tempFile = tempFile,
                finalFile = finalFile,
                mimeFile = mimeFile,
                mimeType = mimeType.ifBlank { guessMimeType(key) },
                outputStream = FileOutputStream(tempFile),
            )
            id
        } catch (_: Exception) {
            ""
        }
    }

    @JavascriptInterface
    fun appendAppCacheChunk(transferId: String, base64Chunk: String): Boolean {
        val transfer = activeCacheTransfers[transferId] ?: return false
        if (base64Chunk.isEmpty()) return true
        return try {
            transfer.outputStream.write(Base64.decode(base64Chunk, Base64.DEFAULT))
            true
        } catch (_: Exception) {
            false
        }
    }

    @JavascriptInterface
    fun finishAppCacheFile(transferId: String): Boolean {
        val transfer = activeCacheTransfers.remove(transferId) ?: return false
        return try {
            transfer.outputStream.flush()
            transfer.outputStream.close()
            if (transfer.finalFile.exists()) transfer.finalFile.delete()
            val moved = transfer.tempFile.renameTo(transfer.finalFile)
            if (moved) {
                transfer.mimeFile.writeText(transfer.mimeType, Charsets.UTF_8)
            } else {
                transfer.tempFile.delete()
            }
            moved
        } catch (_: Exception) {
            transfer.tempFile.delete()
            false
        }
    }

    @JavascriptInterface
    fun hasAppCacheFile(bucket: String, key: String): Boolean {
        return try {
            val f = appCacheFile(activity, bucket, key)
            f.exists() && f.isFile && f.length() > 0L
        } catch (_: Exception) {
            false
        }
    }

    @JavascriptInterface
    fun deleteAppCacheFile(bucket: String, key: String) {
        try {
            val f = appCacheFile(activity, bucket, key)
            f.delete()
            File(f.parentFile, "${f.name}.mime").delete()
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun setCallAudioState(active: Boolean, speakerOn: Boolean) {
        activity.runOnUiThread {
            try {
                if (active) {
                    activity.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    activity.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            } catch (_: Exception) {
            }

            val audioManager = activity.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@runOnUiThread
            try {
                if (active) {
                    audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        if (speakerOn) {
                            val speaker = audioManager.availableCommunicationDevices
                                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                            if (speaker != null) {
                                audioManager.setCommunicationDevice(speaker)
                            }
                        } else {
                            audioManager.clearCommunicationDevice()
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        audioManager.isSpeakerphoneOn = speakerOn
                    }
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        audioManager.clearCommunicationDevice()
                    } else {
                        @Suppress("DEPRECATION")
                        audioManager.isSpeakerphoneOn = false
                    }
                    audioManager.mode = AudioManager.MODE_NORMAL
                }
            } catch (_: Exception) {
            }
        }
    }

    @JavascriptInterface
    fun getCurrentFirebaseUserJson(): String = userJsonProvider()

    @JavascriptInterface
    fun getLiveConfigJson(): String = liveConfigJsonProvider()

    @JavascriptInterface
    fun getDirectoryUsersJson(): String = try {
        directoryUsersJsonProvider()
    } catch (_: Exception) {
        "[]"
    }

    @JavascriptInterface
    fun refreshDirectoryUsersJson(): String = try {
        onRefreshDirectoryUsers()
    } catch (_: Exception) {
        directoryUsersJsonProvider()
    }

    @JavascriptInterface
    fun syncDirectoryProfile(profileJson: String) {
        try {
            onSyncDirectoryProfile(profileJson)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun getCloudChatsJson(): String = try {
        cloudChatsJsonProvider()
    } catch (_: Exception) {
        "[]"
    }

    @JavascriptInterface
    fun createDirectChatJson(peerUid: String, peerName: String, peerColor: String): String = try {
        onCreateDirectChat(peerUid, peerName, peerColor)
    } catch (e: Exception) {
        JSONObject().put("error", e.localizedMessage ?: "Failed to create chat").toString()
    }

    @JavascriptInterface
    fun createGroupChatJson(payloadJson: String): String = try {
        onCreateGroupChat(payloadJson)
    } catch (e: Exception) {
        JSONObject().put("error", e.localizedMessage ?: "Failed to create group").toString()
    }

    @JavascriptInterface
    fun subscribeChatMessages(chatId: String) {
        try {
            onSubscribeChatMessages(chatId)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun unsubscribeChatMessages(chatId: String) {
        try {
            onUnsubscribeChatMessages(chatId)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun getChatMessagesJson(chatId: String): String = try {
        cloudMessagesJsonProvider(chatId)
    } catch (_: Exception) {
        "[]"
    }

    @JavascriptInterface
    fun sendChatMessageJson(
        chatId: String,
        type: String,
        body: String,
        mediaUrl: String,
        viewOnce: Boolean,
        previewText: String,
    ): String = try {
        onSendChatMessage(chatId, type, body, mediaUrl, viewOnce, previewText)
    } catch (e: Exception) {
        JSONObject().put("error", e.localizedMessage ?: "Failed to send message").toString()
    }

    @JavascriptInterface
    fun sendChatMessageAsync(
        requestId: String,
        chatId: String,
        type: String,
        body: String,
        mediaUrl: String,
        viewOnce: Boolean,
        previewText: String,
    ) {
        try {
            onSendChatMessageAsync(requestId, chatId, type, body, mediaUrl, viewOnce, previewText)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun deleteChatMessageForAll(chatId: String, messageId: String) {
        try {
            onDeleteChatMessageForAll(chatId, messageId)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun editChatMessage(chatId: String, messageId: String, bodyJson: String) {
        try {
            onEditChatMessage(chatId, messageId, bodyJson)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun toggleChatMessageReaction(chatId: String, messageId: String, emoji: String) {
        try {
            onToggleChatMessageReaction(chatId, messageId, emoji)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun loadOlderChatMessagesAsync(requestId: String, chatId: String, beforeCreatedAtMs: Long, pageSize: Long) {
        try {
            onLoadOlderChatMessagesAsync(requestId, chatId, beforeCreatedAtMs, pageSize)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun syncNotificationPrefsJson(prefsJson: String) {
        try {
            onSyncNotificationPrefs(prefsJson)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun markChatRead(chatId: String) {
        try {
            onMarkChatRead(chatId)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun setReadReceiptsEnabled(enabled: Boolean) {
        try {
            onSetReadReceiptsEnabled(enabled)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun getShopListingsJson(): String = try {
        shopListingsJsonProvider()
    } catch (_: Exception) {
        "[]"
    }

    @JavascriptInterface
    fun upsertShopListingJson(listingJson: String): String = try {
        onUpsertShopListing(listingJson)
    } catch (e: Exception) {
        JSONObject().put("ok", false).put("error", e.localizedMessage ?: "Failed to save product").toString()
    }

    @JavascriptInterface
    fun updateShopListingStatus(listingId: String, status: String) {
        try {
            onUpdateShopListingStatus(listingId, status)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun deleteShopListing(listingId: String) {
        try {
            onDeleteShopListing(listingId)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun incrementShopListingCounter(listingId: String, field: String, delta: Int, autoHideThreshold: Boolean) {
        try {
            onIncrementShopListingCounter(listingId, field, delta.toLong(), autoHideThreshold)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun getBusinessProfilesJson(): String = try {
        businessProfilesJsonProvider()
    } catch (_: Exception) {
        "[]"
    }

    @JavascriptInterface
    fun upsertBusinessProfileJson(profileJson: String): String = try {
        onUpsertBusinessProfile(profileJson)
    } catch (e: Exception) {
        JSONObject().put("ok", false).put("error", e.localizedMessage ?: "Failed to save business profile").toString()
    }

    @JavascriptInterface
    fun getBusinessProductsJson(): String = try {
        businessProductsJsonProvider()
    } catch (_: Exception) {
        "[]"
    }

    @JavascriptInterface
    fun upsertBusinessProductJson(productJson: String): String = try {
        onUpsertBusinessProduct(productJson)
    } catch (e: Exception) {
        JSONObject().put("ok", false).put("error", e.localizedMessage ?: "Failed to save product").toString()
    }

    @JavascriptInterface
    fun deleteBusinessProduct(productId: String) {
        try {
            onDeleteBusinessProduct(productId)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun playBackgroundMusic(
        trackKey: String,
        title: String,
        folder: String,
        cacheKey: String,
        streamUrl: String,
        volume: Float,
    ): Boolean = try {
        VmMusicPlaybackService.playTrack(
            context = activity,
            trackKey = trackKey,
            title = title,
            folder = folder,
            cacheKey = cacheKey,
            streamUrl = streamUrl,
            volume = volume,
        )
    } catch (_: Exception) {
        false
    }

    @JavascriptInterface
    fun playBackgroundPlaylist(
        playlistJson: String,
        startIndex: Int,
        repeatMode: String,
        shuffle: Boolean,
        volume: Float,
    ): Boolean = try {
        VmMusicPlaybackService.playPlaylist(
            context = activity,
            playlistJson = playlistJson,
            startIndex = startIndex,
            repeatMode = repeatMode,
            shuffle = shuffle,
            volume = volume,
        )
    } catch (_: Exception) {
        false
    }

    @JavascriptInterface
    fun updateBackgroundMusicQueueOptions(repeatMode: String, shuffle: Boolean) {
        VmMusicPlaybackService.updateQueueOptions(activity, repeatMode, shuffle)
    }

    @JavascriptInterface
    fun nextBackgroundMusic() {
        VmMusicPlaybackService.sendAction(activity, VmMusicPlaybackService.ACTION_NEXT)
    }

    @JavascriptInterface
    fun prevBackgroundMusic() {
        VmMusicPlaybackService.sendAction(activity, VmMusicPlaybackService.ACTION_PREV)
    }

    @JavascriptInterface
    fun pauseBackgroundMusic() {
        VmMusicPlaybackService.sendAction(activity, VmMusicPlaybackService.ACTION_PAUSE)
    }

    @JavascriptInterface
    fun resumeBackgroundMusic() {
        VmMusicPlaybackService.sendAction(activity, VmMusicPlaybackService.ACTION_RESUME)
    }

    @JavascriptInterface
    fun seekBackgroundMusic(positionMs: Int) {
        VmMusicPlaybackService.sendAction(
            activity,
            VmMusicPlaybackService.ACTION_SEEK,
            positionMs = positionMs,
        )
    }

    @JavascriptInterface
    fun setBackgroundMusicVolume(volume: Float) {
        VmMusicPlaybackService.sendAction(
            activity,
            VmMusicPlaybackService.ACTION_SET_VOLUME,
            volume = volume.coerceIn(0f, 1f),
        )
    }

    @JavascriptInterface
    fun stopBackgroundMusic() {
        VmMusicPlaybackService.sendAction(activity, VmMusicPlaybackService.ACTION_STOP)
    }

    @JavascriptInterface
    fun getBackgroundMusicStateJson(): String = try {
        VmMusicPlaybackService.stateFlow.value.toJsonString()
    } catch (_: Exception) {
        "{}"
    }

    @JavascriptInterface
    fun notifyImportantEvent(title: String, body: String, category: String, tag: String): Boolean {
        return try {
            VmNotificationHelper.notifyImportant(
                context = activity,
                title = title,
                body = body,
                category = category,
                tag = tag,
            )
        } catch (_: Exception) {
            false
        }
    }

    @JavascriptInterface
    fun setActiveOpenChat(chatId: String) {
        try {
            onActiveChatChanged(chatId)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun openVideoPlayer() {
        try {
            onOpenVideoPlayer()
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun setVideoFullscreenOrientation(landscape: Boolean) {
        applyVideoFullscreenOrientation(activity, landscape)
    }

    @JavascriptInterface
    fun reportUserActivity(
        screen: String,
        isOnline: Boolean,
        isTyping: Boolean,
        chatId: String,
        targetName: String,
        preview: String,
    ) {
        try {
            onReportUserActivity(screen, isOnline, isTyping, chatId, targetName, preview)
        } catch (_: Exception) {
        }
    }

    @JavascriptInterface
    fun resolveYouTubeVideoJson(videoId: String): String {
        val cleanId = videoId.trim()
        if (!Regex("^[a-zA-Z0-9_-]{6,20}$").matches(cleanId)) {
            return JSONObject().put("ok", false).put("error", "Invalid video ID").toString()
        }
        return try {
            runBlocking(Dispatchers.IO) {
                withTimeout(9_000L) {
                    val clientSpecs = listOf(
                        Triple("ANDROID_VR", "1.60.19", "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"),
                        Triple("IOS", "19.45.4", "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)"),
                    )
                    for ((clientName, clientVersion, userAgent) in clientSpecs) {
                        var conn: HttpURLConnection? = null
                        try {
                            val endpoint = URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                            conn = (endpoint.openConnection() as HttpURLConnection).apply {
                                requestMethod = "POST"
                                connectTimeout = 5000
                                readTimeout = 6000
                                doOutput = true
                                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                                setRequestProperty("User-Agent", userAgent)
                                setRequestProperty("Origin", "https://www.youtube.com")
                                setRequestProperty("Referer", "https://www.youtube.com/watch?v=$cleanId")
                            }
                            val payload = JSONObject()
                                .put("videoId", cleanId)
                                .put("contentCheckOk", true)
                                .put("racyCheckOk", true)
                                .put(
                                    "context",
                                    JSONObject().put(
                                        "client",
                                        JSONObject()
                                            .put("clientName", clientName)
                                            .put("clientVersion", clientVersion)
                                            .put("hl", "en")
                                            .put("gl", "US")
                                    )
                                )
                                .toString()
                            conn.outputStream.use { os ->
                                os.write(payload.toByteArray(Charsets.UTF_8))
                            }
                            if (conn.responseCode !in 200..299) continue
                            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                            val root = JSONObject(raw)
                            val streamingData = root.optJSONObject("streamingData") ?: continue
                            val videoStreams = JSONArray()
                            val audioStreams = JSONArray()

                            val muxed = streamingData.optJSONArray("formats") ?: JSONArray()
                            for (i in 0 until muxed.length()) {
                                val f = muxed.optJSONObject(i) ?: continue
                                val url = f.optString("url", "")
                                val mime = f.optString("mimeType", "")
                                if (url.startsWith("https://") && mime.contains("mp4", ignoreCase = true)) {
                                    videoStreams.put(
                                        JSONObject()
                                            .put("url", url)
                                            .put("quality", f.optString("qualityLabel", f.optString("quality", "360p")))
                                            .put("sizeBytes", f.optLong("contentLength", 0L))
                                            .put("mimeType", "video/mp4")
                                    )
                                }
                            }

                            val adaptive = streamingData.optJSONArray("adaptiveFormats") ?: JSONArray()
                            for (i in 0 until adaptive.length()) {
                                val f = adaptive.optJSONObject(i) ?: continue
                                val url = f.optString("url", "")
                                val mime = f.optString("mimeType", "")
                                if (url.startsWith("https://") && mime.startsWith("audio/", ignoreCase = true)) {
                                    val bitrateKbps = (f.optLong("bitrate", 128_000L) / 1000L).coerceAtLeast(32L)
                                    audioStreams.put(
                                        JSONObject()
                                            .put("url", url)
                                            .put("quality", "${bitrateKbps}kbps")
                                            .put("sizeBytes", f.optLong("contentLength", 0L))
                                            .put("mimeType", mime.substringBefore(';').ifBlank { "audio/mp4" })
                                    )
                                }
                            }

                            if (videoStreams.length() > 0 || audioStreams.length() > 0) {
                                val details = root.optJSONObject("videoDetails")
                                return@withTimeout JSONObject()
                                    .put("ok", true)
                                    .put("title", details?.optString("title", "") ?: "")
                                    .put("author", details?.optString("author", "") ?: "")
                                    .put("durationSec", details?.optString("lengthSeconds", "")?.toIntOrNull() ?: 0)
                                    .put("videoStreams", videoStreams)
                                    .put("audioStreams", audioStreams)
                                    .toString()
                            }
                        } catch (_: Exception) {
                            // Try next InnerTube client
                        } finally {
                            conn?.disconnect()
                        }
                    }
                    JSONObject().put("ok", false).toString()
                }
            }
        } catch (_: Exception) {
            JSONObject().put("ok", false).toString()
        }
    }

    @JavascriptInterface
    fun getFirebaseIdToken(): String = fetchFirebaseIdToken(forceRefresh = false)

    @JavascriptInterface
    fun refreshFirebaseIdToken(): String = fetchFirebaseIdToken(forceRefresh = true)

    private fun fetchFirebaseIdToken(forceRefresh: Boolean): String {
        val currentUser = try {
            Firebase.auth.currentUser
        } catch (_: Exception) {
            null
        }
        if (currentUser != null) {
            try {
                val freshToken = Tasks.await(currentUser.getIdToken(forceRefresh), 5L, TimeUnit.SECONDS)?.token
                if (!freshToken.isNullOrBlank()) {
                    return freshToken
                }
            } catch (_: Exception) {
            }
        }
        return idTokenProvider()
    }

    @JavascriptInterface
    fun readClipboardText(): String {
        return try {
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = clipboard?.primaryClip ?: return ""
            if (clip.itemCount <= 0) return ""
            clip.getItemAt(0)?.coerceToText(activity)?.toString()?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    @JavascriptInterface
    fun openDownloadsFolder() {
        activity.runOnUiThread {
            try {
                val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                activity.startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(
                    activity,
                    "Files are stored in Phone Storage: Downloads/VMChat",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    @JavascriptInterface
    fun requestGoogleSignIn() {
        activity.runOnUiThread {
            onGoogleSignInClicked(
                context = activity,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onAuthError = { msg ->
                    Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                },
                scope = authScope,
                onAuthCancelled = {},
            )
        }
    }

    @JavascriptInterface
    fun signOut() {
        activity.runOnUiThread {
            signOutWithCredentialClear(
                credentialManager = credentialManager,
                scope = authScope,
            )
        }
    }

    @JavascriptInterface
    fun beginPhoneFile(filename: String, mimeType: String): String {
        val safeName = filename.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().ifBlank { "vmchat-file.dat" }
        val cleanMime = mimeType.ifBlank { guessMimeType(safeName) }
        val transferId = UUID.randomUUID().toString()

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, cleanMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VMChat")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = activity.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                val os = uri?.let { resolver.openOutputStream(it) }
                if (uri != null && os != null) {
                    activeTransfers[transferId] = ActivePhoneFileTransfer(
                        safeName = safeName,
                        mimeType = cleanMime,
                        outputStream = os,
                        mediaStoreUri = uri,
                        fallbackFile = null,
                    )
                    return transferId
                }
            }

            val dir = File(
                activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: activity.filesDir,
                "VMChat"
            ).apply { mkdirs() }
            val outFile = uniqueFile(dir, safeName)
            val os = FileOutputStream(outFile)
            activeTransfers[transferId] = ActivePhoneFileTransfer(
                safeName = outFile.name,
                mimeType = cleanMime,
                outputStream = os,
                mediaStoreUri = null,
                fallbackFile = outFile,
            )
            transferId
        } catch (_: Exception) {
            ""
        }
    }

    @JavascriptInterface
    fun appendPhoneFileChunk(transferId: String, base64Chunk: String): Boolean {
        val transfer = activeTransfers[transferId] ?: return false
        if (base64Chunk.isEmpty()) return true
        return try {
            val bytes = Base64.decode(base64Chunk, Base64.DEFAULT)
            transfer.outputStream.write(bytes)
            true
        } catch (_: Exception) {
            false
        }
    }

    @JavascriptInterface
    fun finishPhoneFile(transferId: String): String {
        val transfer = activeTransfers.remove(transferId) ?: return ""
        return try {
            transfer.outputStream.flush()
            transfer.outputStream.close()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && transfer.mediaStoreUri != null) {
                val cv = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                activity.contentResolver.update(transfer.mediaStoreUri, cv, null, null)
                activity.runOnUiThread {
                    Toast.makeText(
                        activity,
                        "Saved ${transfer.safeName} to Phone Storage (Downloads/VMChat)",
                        Toast.LENGTH_LONG
                    ).show()
                }
                return "Downloads/VMChat/${transfer.safeName}"
            }
            transfer.fallbackFile?.let { file ->
                MediaScannerConnection.scanFile(
                    activity,
                    arrayOf(file.absolutePath),
                    arrayOf(transfer.mimeType),
                    null
                )
                activity.runOnUiThread {
                    Toast.makeText(
                        activity,
                        "Saved ${file.name} to Phone Storage",
                        Toast.LENGTH_LONG
                    ).show()
                }
                return file.absolutePath
            }
            transfer.safeName
        } catch (_: Exception) {
            activity.runOnUiThread {
                Toast.makeText(activity, "Could not save ${transfer.safeName}", Toast.LENGTH_SHORT).show()
            }
            ""
        }
    }

    @JavascriptInterface
    fun saveBase64File(filename: String, mimeType: String, base64Data: String) {
        val id = beginPhoneFile(filename, mimeType)
        if (id.isBlank()) {
            activity.runOnUiThread {
                Toast.makeText(activity, "Could not save $filename", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val ok = appendPhoneFileChunk(id, base64Data)
        if (ok) {
            finishPhoneFile(id)
        } else {
            activeTransfers.remove(id)?.let { t ->
                try {
                    t.outputStream.close()
                } catch (_: Exception) {
                }
            }
            activity.runOnUiThread {
                Toast.makeText(activity, "Could not save $filename", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var count = 1
        while (candidate.exists() && count < 100) {
            candidate = File(dir, "${base}_$count$ext")
            count++
        }
        return candidate
    }
}
