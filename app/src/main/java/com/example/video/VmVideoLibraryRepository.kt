package com.example.video

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

enum class VideoSourceType(val label: String) {
    MEDIA_STORE("Device"),
    APP_FILE("VM Chat"),
    SAF_FOLDER("Auto Folder"),
    PICKED("Imported"),
    STREAM_URL("Stream"),
}

data class VmVideoItem(
    val id: String,
    val uriString: String,
    val title: String,
    val folderName: String,
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val mimeType: String = "video/mp4",
    val width: Int = 0,
    val height: Int = 0,
    val dateAddedMs: Long = 0L,
    val sourceType: VideoSourceType = VideoSourceType.MEDIA_STORE,
    val lastPositionMs: Long = 0L,
) {
    val resolutionLabel: String
        get() = when {
            height >= 2160 || width >= 3840 -> "4K"
            height >= 1440 || width >= 2560 -> "2K"
            height >= 1080 -> "1080p"
            height >= 720 -> "720p"
            height > 0 -> "${height}p"
            else -> ""
        }
}

data class ConnectedVideoFolder(
    val uriString: String,
    val displayName: String,
)

data class VideoScanResult(
    val videos: List<VmVideoItem>,
    val folders: List<ConnectedVideoFolder>,
)

object VmVideoLibraryRepository {

    private const val PREFS_NAME = "vm_video_player_prefs"
    private const val KEY_SAF_FOLDERS = "saf_folder_uris"
    private const val KEY_PICKED_VIDEOS = "picked_video_uris"
    private const val KEY_STREAM_URLS = "stream_video_urls"
    private const val KEY_POSITIONS = "playback_positions_json"

    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "3g2", "ts", "m2ts", "mts",
        "flv", "f4v", "wmv", "asf", "mpg", "mpeg", "vob", "ogv", "ogm", "divx", "xvid",
        "rm", "rmvb", "mxf", "wtv", "dat"
    )

    internal fun isVideoFileName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in VIDEO_EXTENSIONS
    }

    internal fun guessStreamManifestMimeType(urlOrName: String): String? {
        val clean = urlOrName.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return when {
            clean.endsWith(".m3u8") -> "application/x-mpegURL"
            clean.endsWith(".mpd") -> "application/dash+xml"
            clean.endsWith(".ism") || clean.endsWith(".isml") || clean.contains("/manifest") -> "application/vnd.ms-sstr+xml"
            else -> null
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "00:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        return when {
            bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
            bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getConnectedFolders(context: Context): List<ConnectedVideoFolder> {
        val raw = prefs(context).getStringSet(KEY_SAF_FOLDERS, emptySet()).orEmpty()
        val persistedSet = try {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri.toString() }
                .toSet()
        } catch (_: Exception) {
            emptySet()
        }
        return raw.filter { persistedSet.isEmpty() || persistedSet.contains(it) }
            .map { uriStr ->
                val uri = uriStr.toUri()
                val label = uri.lastPathSegment
                    ?.substringAfter(':')
                    ?.substringAfterLast('/')
                    ?.ifBlank { "Device Folder" }
                    ?: "Device Folder"
                ConnectedVideoFolder(uriString = uriStr, displayName = label)
            }
            .sortedBy { it.displayName.lowercase(Locale.US) }
    }

    fun addConnectedFolder(context: Context, treeUri: Uri): Boolean {
        return try {
            try {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            val current = prefs(context).getStringSet(KEY_SAF_FOLDERS, emptySet()).orEmpty().toMutableSet()
            current.add(treeUri.toString())
            prefs(context).edit { putStringSet(KEY_SAF_FOLDERS, current) }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun removeConnectedFolder(context: Context, uriString: String) {
        val current = prefs(context).getStringSet(KEY_SAF_FOLDERS, emptySet()).orEmpty().toMutableSet()
        current.remove(uriString)
        prefs(context).edit { putStringSet(KEY_SAF_FOLDERS, current) }
        try {
            context.contentResolver.releasePersistableUriPermission(
                uriString.toUri(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
    }

    fun addPickedVideos(context: Context, uris: List<Uri>): Int {
        if (uris.isEmpty()) return 0
        val current = prefs(context).getStringSet(KEY_PICKED_VIDEOS, emptySet()).orEmpty().toMutableSet()
        var added = 0
        for (uri in uris) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            if (current.add(uri.toString())) {
                added++
            }
        }
        prefs(context).edit { putStringSet(KEY_PICKED_VIDEOS, current) }
        return added
    }

    fun addStreamUrl(context: Context, rawTitle: String, rawUrl: String): Result<Unit> {
        val cleanUrl = rawUrl.trim()
        if (!cleanUrl.startsWith("https://", ignoreCase = true) &&
            !cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("rtsp://", ignoreCase = true)
        ) {
            return Result.failure(IllegalArgumentException("Enter a valid http://, https://, or rtsp:// stream URL."))
        }
        val cleanTitle = rawTitle.trim().take(80).ifBlank {
            cleanUrl.toUri().lastPathSegment?.substringBefore('?')?.ifBlank { null } ?: "Network Video Stream"
        }
        val arr = try {
            JSONArray(prefs(context).getString(KEY_STREAM_URLS, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        val next = JSONArray()
        next.put(
            JSONObject()
                .put("title", cleanTitle)
                .put("url", cleanUrl)
                .put("addedAt", System.currentTimeMillis())
        )
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            if (item.optString("url") != cleanUrl) {
                next.put(item)
            }
        }
        prefs(context).edit { putString(KEY_STREAM_URLS, next.toString()) }
        return Result.success(Unit)
    }

    fun removeVideoReference(context: Context, item: VmVideoItem) {
        when (item.sourceType) {
            VideoSourceType.PICKED -> {
                val current = prefs(context).getStringSet(KEY_PICKED_VIDEOS, emptySet()).orEmpty().toMutableSet()
                current.remove(item.uriString)
                prefs(context).edit { putStringSet(KEY_PICKED_VIDEOS, current) }
            }
            VideoSourceType.STREAM_URL -> {
                val arr = try {
                    JSONArray(prefs(context).getString(KEY_STREAM_URLS, "[]"))
                } catch (_: Exception) {
                    JSONArray()
                }
                val next = JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optString("url") != item.uriString) next.put(obj)
                }
                prefs(context).edit { putString(KEY_STREAM_URLS, next.toString()) }
            }
            else -> Unit
        }
    }

    fun savePlaybackPosition(
        context: Context,
        videoId: String,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (videoId.isBlank()) return
        val normalizedPos = if (durationMs > 5_000L && positionMs >= (durationMs * 0.96).toLong()) {
            0L
        } else {
            positionMs.coerceAtLeast(0L)
        }
        val obj = loadPositionsJson(context)
        obj.put(videoId, normalizedPos)
        prefs(context).edit { putString(KEY_POSITIONS, obj.toString()) }
    }

    private fun loadPositionsJson(context: Context): JSONObject {
        return try {
            JSONObject(prefs(context).getString(KEY_POSITIONS, "{}") ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }
    }

    suspend fun scanAllVideosAutomatically(context: Context): VideoScanResult = withContext(Dispatchers.IO) {
        val positions = loadPositionsJson(context)
        val collected = LinkedHashMap<String, VmVideoItem>()
        val folders = getConnectedFolders(context)

        // 1. Auto-scan all persisted SAF folders recursively
        for (folder in folders) {
            scanSafFolderRecursively(
                context = context,
                treeUri = folder.uriString.toUri(),
                folderLabel = folder.displayName,
                positions = positions,
                outMap = collected,
            )
        }

        // 2. Auto-scan app-visible MediaStore videos (zero-permission on scoped storage)
        scanMediaStoreAppVideos(context, positions, collected)

        // 3. Auto-scan VM Chat local app directories & offline cache
        scanAppLocalDirectories(context, positions, collected)

        // 4. Hydrate user-imported Picked videos
        val pickedUris = prefs(context).getStringSet(KEY_PICKED_VIDEOS, emptySet()).orEmpty()
        for (uriStr in pickedUris) {
            if (collected.containsKey(uriStr)) continue
            val item = inspectContentUriVideo(context, uriStr.toUri(), VideoSourceType.PICKED, "Imported", positions)
            if (item != null) {
                collected[item.uriString] = item
            }
        }

        // 5. Hydrate saved network stream URLs
        val streamsArr = try {
            JSONArray(prefs(context).getString(KEY_STREAM_URLS, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        for (i in 0 until streamsArr.length()) {
            val obj = streamsArr.optJSONObject(i) ?: continue
            val url = obj.optString("url", "").trim()
            if (url.isEmpty() || collected.containsKey(url)) continue
            val title = obj.optString("title", "Stream").ifBlank { "Network Stream" }
            collected[url] = VmVideoItem(
                id = url,
                uriString = url,
                title = title,
                folderName = "Network Stream",
                dateAddedMs = obj.optLong("addedAt", System.currentTimeMillis()),
                sourceType = VideoSourceType.STREAM_URL,
                lastPositionMs = positions.optLong(url, 0L),
            )
        }

        // 6. Always include built-in VM Chat promo demo video so users can test immediately
        addBundledDemoVideo(context, positions, collected)

        val sorted = collected.values.sortedByDescending { it.dateAddedMs }
        VideoScanResult(videos = sorted, folders = folders)
    }

    private fun addBundledDemoVideo(
        context: Context,
        positions: JSONObject,
        outMap: MutableMap<String, VmVideoItem>,
    ) {
        try {
            val rawUri = "android.resource://${context.packageName}/${com.example.R.raw.vm_chat_promo_demo}"
            if (outMap.containsKey(rawUri)) return
            val sizeBytes = try {
                context.resources.openRawResourceFd(com.example.R.raw.vm_chat_promo_demo)?.use { afd ->
                    afd.length.coerceAtLeast(0L)
                } ?: 0L
            } catch (_: Exception) {
                0L
            }
            outMap[rawUri] = VmVideoItem(
                id = rawUri,
                uriString = rawUri,
                title = "VM Chat Official Intro (Test Video)",
                folderName = "VM Chat Built-in",
                sizeBytes = sizeBytes,
                mimeType = "video/mp4",
                dateAddedMs = 1L,
                sourceType = VideoSourceType.APP_FILE,
                lastPositionMs = positions.optLong(rawUri, 0L),
            )
        } catch (_: Exception) {
        }
    }

    private fun scanMediaStoreAppVideos(
        context: Context,
        positions: JSONObject,
        outMap: MutableMap<String, VmVideoItem>,
    ) {
        try {
            val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME
            } else {
                MediaStore.Video.Media.DISPLAY_NAME
            }
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.MIME_TYPE,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT,
                MediaStore.Video.Media.DATE_ADDED,
                bucketCol,
            )
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val durIdx = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val wIdx = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val hIdx = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val dateIdx = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
                val bucketIdx = cursor.getColumnIndex(bucketCol)

                var count = 0
                while (cursor.moveToNext() && count < 300) {
                    count++
                    val id = cursor.getLong(idIdx)
                    val contentUri = Uri.withAppendedPath(uri, id.toString()).toString()
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else "Video $id"
                    val dur = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty().ifBlank { "video/mp4" } else "video/mp4"
                    val w = if (wIdx >= 0) cursor.getInt(wIdx) else 0
                    val h = if (hIdx >= 0) cursor.getInt(hIdx) else 0
                    val dateSec = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                    val folder = if (bucketIdx >= 0) cursor.getString(bucketIdx).orEmpty().ifBlank { "Device" } else "Device"
                    outMap[contentUri] = VmVideoItem(
                        id = contentUri,
                        uriString = contentUri,
                        title = name.ifBlank { "Video $id" },
                        folderName = folder,
                        durationMs = dur,
                        sizeBytes = size,
                        mimeType = mime,
                        width = w,
                        height = h,
                        dateAddedMs = dateSec * 1000L,
                        sourceType = VideoSourceType.MEDIA_STORE,
                        lastPositionMs = positions.optLong(contentUri, 0L),
                    )
                }
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun scanAppLocalDirectories(
        context: Context,
        positions: JSONObject,
        outMap: MutableMap<String, VmVideoItem>,
    ) {
        val candidateDirs = listOfNotNull(
            File(context.filesDir, "vmchat_cache"),
            File(context.filesDir, "vmchat_videos"),
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
        )
        for (root in candidateDirs) {
            if (!root.exists()) continue
            root.walkTopDown()
                .maxDepth(4)
                .filter { it.isFile && it.length() > 1024L }
                .forEach { file ->
                    val mimeFile = File(file.parentFile, "${file.name}.mime")
                    val mime = try {
                        if (mimeFile.exists()) mimeFile.readText().trim() else ""
                    } catch (_: Exception) {
                        ""
                    }
                    if (isVideoFileName(file.name) || mime.startsWith("video/", ignoreCase = true)) {
                        val fileUri = Uri.fromFile(file).toString()
                        if (!outMap.containsKey(fileUri)) {
                            outMap[fileUri] = VmVideoItem(
                                id = fileUri,
                                uriString = fileUri,
                                title = file.nameWithoutExtension.ifBlank { file.name },
                                folderName = "VM Chat Saved",
                                sizeBytes = file.length(),
                                mimeType = mime.ifBlank { "video/mp4" },
                                dateAddedMs = file.lastModified(),
                                sourceType = VideoSourceType.APP_FILE,
                                lastPositionMs = positions.optLong(fileUri, 0L),
                            )
                        }
                    }
                }
        }
    }

    private fun scanSafFolderRecursively(
        context: Context,
        treeUri: Uri,
        folderLabel: String,
        positions: JSONObject,
        outMap: MutableMap<String, VmVideoItem>,
    ) {
        try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val queue = ArrayDeque<Pair<String, String>>()
            queue.add(rootDocId to folderLabel)
            var visitedDirs = 0
            var foundCount = 0

            while (queue.isNotEmpty() && visitedDirs < 60 && foundCount < 400) {
                val (docId, currentFolderName) = queue.removeFirst()
                visitedDirs++
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                )
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext() && foundCount < 400) {
                        val childId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                        val mod = if (modIdx >= 0) cursor.getLong(modIdx) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (!name.startsWith(".")) {
                                queue.add(childId to name.ifBlank { currentFolderName })
                            }
                        } else if (mime.startsWith("video/", ignoreCase = true) || isVideoFileName(name)) {
                            foundCount++
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()
                            if (!outMap.containsKey(docUri)) {
                                outMap[docUri] = VmVideoItem(
                                    id = docUri,
                                    uriString = docUri,
                                    title = name.substringBeforeLast('.').ifBlank { name.ifBlank { "Video" } },
                                    folderName = currentFolderName,
                                    sizeBytes = size,
                                    mimeType = mime.ifBlank { "video/mp4" },
                                    dateAddedMs = mod,
                                    sourceType = VideoSourceType.SAF_FOLDER,
                                    lastPositionMs = positions.optLong(docUri, 0L),
                                )
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun inspectContentUriVideo(
        context: Context,
        uri: Uri,
        sourceType: VideoSourceType,
        folderName: String,
        positions: JSONObject,
    ): VmVideoItem? {
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Video"
        var size = 0L
        val mime = try {
            context.contentResolver.getType(uri)
        } catch (_: Exception) {
            null
        } ?: "video/mp4"

        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        displayName = c.getString(nameIdx).orEmpty().ifBlank { displayName }
                    }
                    if (sizeIdx >= 0) {
                        size = c.getLong(sizeIdx)
                    }
                }
            }
        } catch (_: Exception) {
            return null
        }

        val uriStr = uri.toString()
        return VmVideoItem(
            id = uriStr,
            uriString = uriStr,
            title = displayName.substringBeforeLast('.').ifBlank { displayName },
            folderName = folderName,
            sizeBytes = size,
            mimeType = mime,
            dateAddedMs = System.currentTimeMillis(),
            sourceType = sourceType,
            lastPositionMs = positions.optLong(uriStr, 0L),
        )
    }

    suspend fun loadThumbnailAndStats(
        context: Context,
        item: VmVideoItem,
    ): Pair<Bitmap?, Triple<Long, Int, Int>> = withContext(Dispatchers.IO) {
        if (item.sourceType == VideoSourceType.STREAM_URL) {
            return@withContext null to Triple(item.durationMs, item.width, item.height)
        }
        val retriever = MediaMetadataRetriever()
        try {
            val uri = item.uriString.toUri()
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: item.durationMs
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                ?: item.width
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                ?: item.height
            val timeUs = if (dur > 2_000L) 1_000_000L else 0L
            val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 180)
            } else {
                @Suppress("DEPRECATION")
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
            bmp to Triple(dur, w, h)
        } catch (_: Exception) {
            null to Triple(item.durationMs, item.width, item.height)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
}
