package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import kotlin.random.Random

data class VmMusicTrackItem(
    val trackKey: String,
    val title: String,
    val folder: String,
    val cacheKey: String,
    val streamUrl: String,
)

data class VmMusicPlaybackState(
    val trackKey: String = "",
    val title: String = "",
    val folder: String = "",
    val isPlaying: Boolean = false,
    val isActive: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val completedSeq: Long = 0L,
    val currentIndex: Int = -1,
    val totalTracks: Int = 0,
    val repeatMode: String = "all",
    val shuffle: Boolean = false,
) {
    fun toJsonString(): String {
        return JSONObject().apply {
            put("trackKey", trackKey)
            put("title", title)
            put("folder", folder)
            put("isPlaying", isPlaying)
            put("isActive", isActive)
            put("positionMs", positionMs)
            put("durationMs", durationMs)
            put("completedSeq", completedSeq)
            put("currentIndex", currentIndex)
            put("totalTracks", totalTracks)
            put("repeatMode", repeatMode)
            put("shuffle", shuffle)
        }.toString()
    }
}

class VmMusicPlaybackService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickerJob: Job? = null
    private var currentVolume: Float = 0.85f
    private var prepared: Boolean = false
    private var completionCounter: Long = 0L

    private var queue: List<VmMusicTrackItem> = emptyList()
    private var queueIndex: Int = -1
    private var repeatMode: String = "all"
    private var shuffleEnabled: Boolean = false
    private val shuffleHistory = ArrayDeque<Int>()
    private var consecutiveErrors: Int = 0

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausePlaybackInternal()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                try {
                    mediaPlayer?.setVolume(currentVolume * 0.3f, currentVolume * 0.3f)
                } catch (_: Exception) {
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                try {
                    mediaPlayer?.setVolume(currentVolume, currentVolume)
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        ensurePlaybackChannel()
        initMediaSession()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_QUEUE -> {
                val queueJson = intent.getStringExtra(EXTRA_QUEUE_JSON).orEmpty()
                val startIndex = intent.getIntExtra(EXTRA_START_INDEX, 0)
                val reqRepeat = normalizeRepeatMode(intent.getStringExtra(EXTRA_REPEAT_MODE))
                val reqShuffle = intent.getBooleanExtra(EXTRA_SHUFFLE, shuffleEnabled)
                currentVolume = intent.getFloatExtra(EXTRA_VOLUME, currentVolume).coerceIn(0f, 1f)
                val parsed = parseQueueJson(queueJson)
                if (parsed.isNotEmpty()) {
                    queue = parsed
                    queueIndex = startIndex.coerceIn(0, parsed.lastIndex)
                    repeatMode = reqRepeat
                    shuffleEnabled = reqShuffle
                    shuffleHistory.clear()
                    consecutiveErrors = 0
                    playQueueIndex(queueIndex)
                }
            }
            ACTION_PLAY -> {
                val trackKey = intent.getStringExtra(EXTRA_TRACK_KEY).orEmpty()
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "VM Music Track" }
                val folder = intent.getStringExtra(EXTRA_FOLDER).orEmpty()
                val cacheKey = intent.getStringExtra(EXTRA_CACHE_KEY).orEmpty()
                val streamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty()
                currentVolume = intent.getFloatExtra(EXTRA_VOLUME, currentVolume).coerceIn(0f, 1f)
                consecutiveErrors = 0
                val existingIdx = queue.indexOfFirst { it.trackKey == trackKey && trackKey.isNotBlank() }
                if (existingIdx >= 0) {
                    queueIndex = existingIdx
                    playQueueIndex(existingIdx)
                } else {
                    queue = listOf(
                        VmMusicTrackItem(
                            trackKey = trackKey,
                            title = title,
                            folder = folder,
                            cacheKey = cacheKey,
                            streamUrl = streamUrl,
                        )
                    )
                    queueIndex = 0
                    shuffleHistory.clear()
                    playQueueIndex(0)
                }
            }
            ACTION_UPDATE_OPTIONS -> {
                repeatMode = normalizeRepeatMode(intent.getStringExtra(EXTRA_REPEAT_MODE))
                shuffleEnabled = intent.getBooleanExtra(EXTRA_SHUFFLE, shuffleEnabled)
                val cur = _stateFlow.value
                if (cur.isActive) {
                    _stateFlow.value = cur.copy(
                        repeatMode = repeatMode,
                        shuffle = shuffleEnabled,
                    )
                }
            }
            ACTION_NEXT -> skipToNextInternal(userInitiated = true)
            ACTION_PREV -> skipToPreviousInternal()
            ACTION_PAUSE -> pausePlaybackInternal()
            ACTION_RESUME -> resumePlaybackInternal()
            ACTION_SEEK -> {
                val posMs = intent.getIntExtra(EXTRA_POSITION_MS, 0).coerceAtLeast(0)
                seekPlaybackInternal(posMs)
            }
            ACTION_SET_VOLUME -> {
                val vol = intent.getFloatExtra(EXTRA_VOLUME, currentVolume).coerceIn(0f, 1f)
                currentVolume = vol
                try {
                    mediaPlayer?.setVolume(vol, vol)
                } catch (_: Exception) {
                }
            }
            ACTION_STOP -> stopPlaybackAndService()
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!stateFlow.value.isPlaying) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        releaseAudioFocus()
        releaseWakeLock()
        releasePlayer()
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Exception) {
        }
        mediaSession = null
        _stateFlow.value = VmMusicPlaybackState()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun initMediaSession() {
        try {
            mediaSession = MediaSession(this, "VmMusicSession").apply {
                setCallback(
                    object : MediaSession.Callback() {
                        override fun onPlay() {
                            resumePlaybackInternal()
                        }

                        override fun onPause() {
                            pausePlaybackInternal()
                        }

                        override fun onSkipToNext() {
                            skipToNextInternal(userInitiated = true)
                        }

                        override fun onSkipToPrevious() {
                            skipToPreviousInternal()
                        }

                        override fun onSeekTo(pos: Long) {
                            seekPlaybackInternal(pos.toInt().coerceAtLeast(0))
                        }

                        override fun onStop() {
                            stopPlaybackAndService()
                        }
                    }
                )
                isActive = true
            }
        } catch (_: Exception) {
            mediaSession = null
        }
    }

    private fun syncMediaSession(title: String, folder: String, isPlaying: Boolean, positionMs: Int, durationMs: Int) {
        val session = mediaSession ?: return
        try {
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, title.ifBlank { "VM Music Player" })
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, folder.ifBlank { "VM Chat" })
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs.toLong().coerceAtLeast(0L))
                    .build()
            )
            val stateCode = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            val actions = PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_STOP
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(actions)
                    .setState(stateCode, positionMs.toLong().coerceAtLeast(0L), if (isPlaying) 1f else 0f)
                    .build()
            )
        } catch (_: Exception) {
        }
    }

    private fun playQueueIndex(index: Int) {
        val item = queue.getOrNull(index) ?: run {
            stopPlaybackAndService()
            return
        }
        queueIndex = index
        startTrack(item, index)
    }

    private fun skipToNextInternal(userInitiated: Boolean) {
        if (queue.isEmpty()) return
        val curIdx = queueIndex.coerceIn(0, queue.lastIndex)
        if (!userInitiated && repeatMode == "one") {
            consecutiveErrors = 0
            playQueueIndex(curIdx)
            return
        }
        if (shuffleEnabled && queue.size > 1) {
            if (shuffleHistory.size >= 40) shuffleHistory.removeFirst()
            shuffleHistory.addLast(curIdx)
            var nextIdx = curIdx
            var attempts = 0
            while (nextIdx == curIdx && attempts < 8) {
                nextIdx = Random.nextInt(queue.size)
                attempts++
            }
            if (nextIdx == curIdx) nextIdx = (curIdx + 1) % queue.size
            playQueueIndex(nextIdx)
            return
        }
        val isLast = curIdx >= queue.lastIndex
        if (!userInitiated && repeatMode == "off" && isLast) {
            tickerJob?.cancel()
            releaseWakeLock()
            val cur = _stateFlow.value
            val dur = cur.durationMs
            _stateFlow.value = cur.copy(
                isPlaying = false,
                positionMs = dur,
                completedSeq = completionCounter,
            )
            syncMediaSession(cur.title, cur.folder, isPlaying = false, positionMs = dur, durationMs = dur)
            updateNotification(cur.title, cur.folder, isPlaying = false)
            return
        }
        val nextIdx = (curIdx + 1) % queue.size
        playQueueIndex(nextIdx)
    }

    private fun skipToPreviousInternal() {
        if (queue.isEmpty()) return
        if (shuffleEnabled && shuffleHistory.isNotEmpty()) {
            val prev = shuffleHistory.removeLast().coerceIn(0, queue.lastIndex)
            consecutiveErrors = 0
            playQueueIndex(prev)
            return
        }
        if (queue.size == 1) {
            seekPlaybackInternal(0)
            if (!_stateFlow.value.isPlaying) {
                resumePlaybackInternal()
            }
            return
        }
        val curIdx = queueIndex.coerceIn(0, queue.lastIndex)
        val prevIdx = (curIdx - 1 + queue.size) % queue.size
        consecutiveErrors = 0
        playQueueIndex(prevIdx)
    }

    private fun startTrack(item: VmMusicTrackItem, index: Int) {
        releasePlayer()
        prepared = false

        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            setVolume(currentVolume, currentVolume)
        }
        mediaPlayer = mp

        _stateFlow.value = VmMusicPlaybackState(
            trackKey = item.trackKey,
            title = item.title,
            folder = item.folder,
            isPlaying = true,
            isActive = true,
            positionMs = 0,
            durationMs = 0,
            completedSeq = completionCounter,
            currentIndex = index,
            totalTracks = queue.size,
            repeatMode = repeatMode,
            shuffle = shuffleEnabled,
        )

        syncMediaSession(item.title, item.folder, isPlaying = true, positionMs = 0, durationMs = 0)
        startForegroundSafely(buildNotification(title = item.title, folder = item.folder, isPlaying = true))
        requestAudioFocus()
        acquireWakeLock()

        mp.setOnPreparedListener { player ->
            prepared = true
            consecutiveErrors = 0
            val duration = try {
                player.duration.coerceAtLeast(0)
            } catch (_: Exception) {
                0
            }
            try {
                player.start()
            } catch (_: Exception) {
            }
            _stateFlow.value = _stateFlow.value.copy(
                isPlaying = true,
                isActive = true,
                durationMs = duration,
                positionMs = 0,
            )
            syncMediaSession(item.title, item.folder, isPlaying = true, positionMs = 0, durationMs = duration)
            updateNotification(item.title, item.folder, isPlaying = true)
            startTicker()
        }

        mp.setOnCompletionListener {
            completionCounter++
            tickerJob?.cancel()
            skipToNextInternal(userInitiated = false)
        }

        mp.setOnErrorListener { _, _, _ ->
            tickerJob?.cancel()
            consecutiveErrors++
            if (queue.size > 1 && consecutiveErrors < queue.size) {
                skipToNextInternal(userInitiated = false)
            } else {
                releaseWakeLock()
                _stateFlow.value = _stateFlow.value.copy(isPlaying = false)
                syncMediaSession(item.title, item.folder, isPlaying = false, positionMs = 0, durationMs = 0)
                updateNotification(item.title, item.folder, isPlaying = false)
            }
            true
        }

        try {
            val cachedFile = resolveCachedMusicFile(this, item.cacheKey)
            if (cachedFile != null && cachedFile.exists() && cachedFile.length() > 0L) {
                FileInputStream(cachedFile).use { fis ->
                    mp.setDataSource(fis.fd)
                }
                mp.prepareAsync()
                return
            }

            if (item.streamUrl.startsWith("https://")) {
                mp.setDataSource(item.streamUrl)
                mp.prepareAsync()
                return
            }

            // Skip missing track if others exist in queue
            consecutiveErrors++
            if (queue.size > 1 && consecutiveErrors < queue.size) {
                skipToNextInternal(userInitiated = false)
            } else {
                stopPlaybackAndService()
            }
        } catch (_: Exception) {
            consecutiveErrors++
            if (queue.size > 1 && consecutiveErrors < queue.size) {
                skipToNextInternal(userInitiated = false)
            } else {
                stopPlaybackAndService()
            }
        }
    }

    private fun pausePlaybackInternal() {
        val player = mediaPlayer
        if (player != null && prepared) {
            try {
                if (player.isPlaying) player.pause()
            } catch (_: Exception) {
            }
        }
        tickerJob?.cancel()
        releaseWakeLock()
        releaseAudioFocus()
        val currentPos = safeCurrentPosition(player)
        val cur = _stateFlow.value
        _stateFlow.value = cur.copy(
            isPlaying = false,
            positionMs = currentPos,
        )
        syncMediaSession(cur.title, cur.folder, isPlaying = false, positionMs = currentPos, durationMs = cur.durationMs)
        if (cur.isActive) {
            updateNotification(cur.title, cur.folder, isPlaying = false)
        }
    }

    private fun resumePlaybackInternal() {
        val player = mediaPlayer
        if (player == null || !prepared) {
            if (queue.isNotEmpty()) {
                playQueueIndex(queueIndex.coerceIn(0, queue.lastIndex))
            }
            return
        }
        requestAudioFocus()
        acquireWakeLock()
        try {
            player.start()
        } catch (_: Exception) {
            return
        }
        val cur = _stateFlow.value
        _stateFlow.value = cur.copy(isPlaying = true, isActive = true)
        syncMediaSession(cur.title, cur.folder, isPlaying = true, positionMs = cur.positionMs, durationMs = cur.durationMs)
        startForegroundSafely(buildNotification(cur.title, cur.folder, isPlaying = true))
        startTicker()
    }

    private fun seekPlaybackInternal(positionMs: Int) {
        val player = mediaPlayer ?: return
        if (!prepared) return
        try {
            val clamped = positionMs.coerceIn(0, _stateFlow.value.durationMs.coerceAtLeast(positionMs))
            player.seekTo(clamped)
            val cur = _stateFlow.value.copy(positionMs = clamped)
            _stateFlow.value = cur
            syncMediaSession(cur.title, cur.folder, isPlaying = cur.isPlaying, positionMs = clamped, durationMs = cur.durationMs)
        } catch (_: Exception) {
        }
    }

    private fun stopPlaybackAndService() {
        tickerJob?.cancel()
        releaseAudioFocus()
        releaseWakeLock()
        releasePlayer()
        queue = emptyList()
        queueIndex = -1
        shuffleHistory.clear()
        _stateFlow.value = VmMusicPlaybackState()
        syncMediaSession("", "", isPlaying = false, positionMs = 0, durationMs = 0)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun safeCurrentPosition(player: MediaPlayer?): Int {
        if (player == null || !prepared) return _stateFlow.value.positionMs
        return try {
            player.currentPosition.coerceAtLeast(0)
        } catch (_: Exception) {
            _stateFlow.value.positionMs
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                val player = mediaPlayer
                if (player != null && prepared && _stateFlow.value.isPlaying) {
                    val pos = safeCurrentPosition(player)
                    val dur = try {
                        player.duration.coerceAtLeast(0)
                    } catch (_: Exception) {
                        _stateFlow.value.durationMs
                    }
                    _stateFlow.value = _stateFlow.value.copy(
                        positionMs = pos,
                        durationMs = dur,
                    )
                }
                delay(500L)
            }
        }
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
                .also { focusRequest = it }
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN,
            )
        }
    }

    private fun releaseAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(focusChangeListener)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "vmchat:music_playback").apply {
            setReferenceCounted(false)
            acquire(3 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
    }

    private fun releasePlayer() {
        val player = mediaPlayer ?: return
        mediaPlayer = null
        prepared = false
        try {
            if (player.isPlaying) player.stop()
        } catch (_: Exception) {
        }
        try {
            player.release()
        } catch (_: Exception) {
        }
    }

    private fun ensurePlaybackChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_MUSIC_PLAYBACK,
            getString(R.string.notif_channel_music_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_music_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun startForegroundSafely(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(title: String, folder: String, isPlaying: Boolean) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(title, folder, isPlaying))
    }

    internal fun buildNotification(title: String, folder: String, isPlaying: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prevPendingIntent = PendingIntent.getService(
            this,
            103,
            Intent(this, VmMusicPlaybackService::class.java).apply { action = ACTION_PREV },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val togglePendingIntent = PendingIntent.getService(
            this,
            101,
            Intent(this, VmMusicPlaybackService::class.java).apply {
                action = if (isPlaying) ACTION_PAUSE else ACTION_RESUME
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val nextPendingIntent = PendingIntent.getService(
            this,
            104,
            Intent(this, VmMusicPlaybackService::class.java).apply { action = ACTION_NEXT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopPendingIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, VmMusicPlaybackService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val trackLabel = if (queue.size > 1 && queueIndex >= 0) {
            "${queueIndex + 1}/${queue.size}"
        } else {
            ""
        }
        val subtitle = buildString {
            if (trackLabel.isNotBlank()) {
                append(trackLabel)
                append(" · ")
            }
            append(if (isPlaying) "Playing" else "Paused")
            if (folder.isNotBlank()) {
                append(" · ")
                append(folder)
            }
        }

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Back",
            prevPendingIntent,
        ).build()

        val toggleAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            ),
            if (isPlaying) "Pause" else "Play",
            togglePendingIntent,
        ).build()

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Next",
            nextPendingIntent,
        ).build()

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "Stop",
            stopPendingIntent,
        ).build()

        val mediaStyle = Notification.MediaStyle().apply {
            mediaSession?.sessionToken?.let { setMediaSession(it) }
            setShowActionsInCompactView(0, 1, 2)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_MUSIC_PLAYBACK)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title.ifBlank { "VM Music Player" })
            .setContentText(subtitle)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .addAction(prevAction)
            .addAction(toggleAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(mediaStyle)
            .build()
    }

    companion object {
        const val CHANNEL_MUSIC_PLAYBACK = "vmchat_music_playback"
        const val NOTIFICATION_ID = 4102

        const val ACTION_PLAY = "com.example.action.MUSIC_PLAY"
        const val ACTION_PLAY_QUEUE = "com.example.action.MUSIC_PLAY_QUEUE"
        const val ACTION_UPDATE_OPTIONS = "com.example.action.MUSIC_UPDATE_OPTIONS"
        const val ACTION_PREV = "com.example.action.MUSIC_PREV"
        const val ACTION_NEXT = "com.example.action.MUSIC_NEXT"
        const val ACTION_PAUSE = "com.example.action.MUSIC_PAUSE"
        const val ACTION_RESUME = "com.example.action.MUSIC_RESUME"
        const val ACTION_SEEK = "com.example.action.MUSIC_SEEK"
        const val ACTION_SET_VOLUME = "com.example.action.MUSIC_VOLUME"
        const val ACTION_STOP = "com.example.action.MUSIC_STOP"

        const val EXTRA_TRACK_KEY = "track_key"
        const val EXTRA_TITLE = "title"
        const val EXTRA_FOLDER = "folder"
        const val EXTRA_CACHE_KEY = "cache_key"
        const val EXTRA_STREAM_URL = "stream_url"
        const val EXTRA_POSITION_MS = "position_ms"
        const val EXTRA_VOLUME = "volume"
        const val EXTRA_QUEUE_JSON = "queue_json"
        const val EXTRA_START_INDEX = "start_index"
        const val EXTRA_REPEAT_MODE = "repeat_mode"
        const val EXTRA_SHUFFLE = "shuffle"

        private val _stateFlow = MutableStateFlow(VmMusicPlaybackState())
        val stateFlow: StateFlow<VmMusicPlaybackState> = _stateFlow.asStateFlow()

        internal fun normalizeRepeatMode(raw: String?): String {
            return when (raw?.trim()?.lowercase()) {
                "one", "off", "all" -> raw.trim().lowercase()
                else -> "all"
            }
        }

        internal fun parseQueueJson(rawJson: String): List<VmMusicTrackItem> {
            if (rawJson.isBlank()) return emptyList()
            return try {
                val arr = JSONArray(rawJson)
                val out = ArrayList<VmMusicTrackItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val cacheKey = obj.optString("cacheKey", "").trim()
                    val streamUrl = obj.optString("streamUrl", "").trim()
                    val trackKey = obj.optString("trackKey", cacheKey).trim()
                    val title = obj.optString("title", "").trim().ifBlank { "VM Music Track" }
                    val folder = obj.optString("folder", "").trim()
                    if (cacheKey.isNotBlank() || streamUrl.startsWith("https://")) {
                        out.add(
                            VmMusicTrackItem(
                                trackKey = trackKey.take(120),
                                title = title.take(120),
                                folder = folder.take(80),
                                cacheKey = cacheKey.take(120),
                                streamUrl = streamUrl.take(500),
                            )
                        )
                    }
                }
                out
            } catch (_: Exception) {
                emptyList()
            }
        }

        internal fun resolveCachedMusicFile(context: Context, cacheKey: String): File? {
            if (cacheKey.isBlank()) return null
            val safeKey = cacheKey.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(120)
            if (safeKey.isBlank()) return null
            val dir = File(File(context.filesDir, "vmchat_cache"), "music")
            return File(dir, safeKey)
        }

        fun playTrack(
            context: Context,
            trackKey: String,
            title: String,
            folder: String,
            cacheKey: String,
            streamUrl: String,
            volume: Float = 0.85f,
        ): Boolean {
            val cached = resolveCachedMusicFile(context, cacheKey)
            val hasLocal = cached != null && cached.exists() && cached.length() > 0L
            if (!hasLocal && !streamUrl.startsWith("https://")) {
                return false
            }
            val intent = Intent(context, VmMusicPlaybackService::class.java).apply {
                action = ACTION_PLAY
                putExtra(EXTRA_TRACK_KEY, trackKey.take(120))
                putExtra(EXTRA_TITLE, title.take(120))
                putExtra(EXTRA_FOLDER, folder.take(80))
                putExtra(EXTRA_CACHE_KEY, cacheKey.take(120))
                putExtra(EXTRA_STREAM_URL, streamUrl.take(500))
                putExtra(EXTRA_VOLUME, volume)
            }
            ContextCompat.startForegroundService(context, intent)
            return true
        }

        fun playPlaylist(
            context: Context,
            playlistJson: String,
            startIndex: Int,
            repeatMode: String = "all",
            shuffle: Boolean = false,
            volume: Float = 0.85f,
        ): Boolean {
            val items = parseQueueJson(playlistJson)
            if (items.isEmpty()) return false
            val clampedIdx = startIndex.coerceIn(0, items.lastIndex)
            val startItem = items[clampedIdx]
            val cached = resolveCachedMusicFile(context, startItem.cacheKey)
            val hasLocal = cached != null && cached.exists() && cached.length() > 0L
            if (!hasLocal && !startItem.streamUrl.startsWith("https://")) {
                return false
            }
            val intent = Intent(context, VmMusicPlaybackService::class.java).apply {
                action = ACTION_PLAY_QUEUE
                putExtra(EXTRA_QUEUE_JSON, playlistJson)
                putExtra(EXTRA_START_INDEX, clampedIdx)
                putExtra(EXTRA_REPEAT_MODE, normalizeRepeatMode(repeatMode))
                putExtra(EXTRA_SHUFFLE, shuffle)
                putExtra(EXTRA_VOLUME, volume)
            }
            ContextCompat.startForegroundService(context, intent)
            return true
        }

        fun updateQueueOptions(
            context: Context,
            repeatMode: String,
            shuffle: Boolean,
        ) {
            val intent = Intent(context, VmMusicPlaybackService::class.java).apply {
                action = ACTION_UPDATE_OPTIONS
                putExtra(EXTRA_REPEAT_MODE, normalizeRepeatMode(repeatMode))
                putExtra(EXTRA_SHUFFLE, shuffle)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }

        fun sendAction(context: Context, action: String, positionMs: Int = 0, volume: Float = 0.85f) {
            val intent = Intent(context, VmMusicPlaybackService::class.java).apply {
                this.action = action
                putExtra(EXTRA_POSITION_MS, positionMs)
                putExtra(EXTRA_VOLUME, volume)
            }
            try {
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }
}
