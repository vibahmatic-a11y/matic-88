package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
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
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream

data class VmMusicPlaybackState(
    val trackKey: String = "",
    val title: String = "",
    val folder: String = "",
    val isPlaying: Boolean = false,
    val isActive: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0,
    val completedSeq: Long = 0L,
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
        }.toString()
    }
}

class VmMusicPlaybackService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickerJob: Job? = null
    private var currentVolume: Float = 0.85f
    private var prepared: Boolean = false
    private var completionCounter: Long = 0L

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                // Only pause if external permanent audio focus loss (e.g., another media/call takes over)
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
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                val trackKey = intent.getStringExtra(EXTRA_TRACK_KEY).orEmpty()
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "VM Music Track" }
                val folder = intent.getStringExtra(EXTRA_FOLDER).orEmpty()
                val cacheKey = intent.getStringExtra(EXTRA_CACHE_KEY).orEmpty()
                val streamUrl = intent.getStringExtra(EXTRA_STREAM_URL).orEmpty()
                val volume = intent.getFloatExtra(EXTRA_VOLUME, currentVolume).coerceIn(0f, 1f)
                currentVolume = volume
                startTrack(trackKey, title, folder, cacheKey, streamUrl)
            }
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
            ACTION_STOP -> {
                stopPlaybackAndService()
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing in background until the user manually pauses or stops playback.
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
        _stateFlow.value = VmMusicPlaybackState()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startTrack(
        trackKey: String,
        title: String,
        folder: String,
        cacheKey: String,
        streamUrl: String,
    ) {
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
            trackKey = trackKey,
            title = title,
            folder = folder,
            isPlaying = true,
            isActive = true,
            positionMs = 0,
            durationMs = 0,
            completedSeq = completionCounter,
        )

        startForegroundSafely(buildNotification(title = title, folder = folder, isPlaying = true))
        requestAudioFocus()
        acquireWakeLock()

        mp.setOnPreparedListener { player ->
            prepared = true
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
            updateNotification(title, folder, isPlaying = true)
            startTicker()
        }

        mp.setOnCompletionListener {
            completionCounter++
            tickerJob?.cancel()
            releaseWakeLock()
            _stateFlow.value = _stateFlow.value.copy(
                isPlaying = false,
                positionMs = _stateFlow.value.durationMs,
                completedSeq = completionCounter,
            )
            updateNotification(title, folder, isPlaying = false)
        }

        mp.setOnErrorListener { _, _, _ ->
            tickerJob?.cancel()
            releaseWakeLock()
            _stateFlow.value = _stateFlow.value.copy(isPlaying = false)
            updateNotification(title, folder, isPlaying = false)
            true
        }

        try {
            val cachedFile = resolveCachedMusicFile(this, cacheKey)
            if (cachedFile != null && cachedFile.exists() && cachedFile.length() > 0L) {
                FileInputStream(cachedFile).use { fis ->
                    mp.setDataSource(fis.fd)
                }
                mp.prepareAsync()
                return
            }

            if (streamUrl.startsWith("https://")) {
                mp.setDataSource(streamUrl)
                mp.prepareAsync()
                return
            }

            // Fallback failure when no playable path exists
            stopPlaybackAndService()
        } catch (_: Exception) {
            stopPlaybackAndService()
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
        if (cur.isActive) {
            updateNotification(cur.title, cur.folder, isPlaying = false)
        }
    }

    private fun resumePlaybackInternal() {
        val player = mediaPlayer ?: return
        if (!prepared) return
        requestAudioFocus()
        acquireWakeLock()
        try {
            player.start()
        } catch (_: Exception) {
            return
        }
        val cur = _stateFlow.value
        _stateFlow.value = cur.copy(isPlaying = true, isActive = true)
        startForegroundSafely(buildNotification(cur.title, cur.folder, isPlaying = true))
        startTicker()
    }

    private fun seekPlaybackInternal(positionMs: Int) {
        val player = mediaPlayer ?: return
        if (!prepared) return
        try {
            val clamped = positionMs.coerceIn(0, _stateFlow.value.durationMs.coerceAtLeast(positionMs))
            player.seekTo(clamped)
            _stateFlow.value = _stateFlow.value.copy(positionMs = clamped)
        } catch (_: Exception) {
        }
    }

    private fun stopPlaybackAndService() {
        tickerJob?.cancel()
        releaseAudioFocus()
        releaseWakeLock()
        releasePlayer()
        _stateFlow.value = VmMusicPlaybackState()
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

    private fun buildNotification(title: String, folder: String, isPlaying: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val toggleActionIntent = Intent(this, VmMusicPlaybackService::class.java).apply {
            action = if (isPlaying) ACTION_PAUSE else ACTION_RESUME
        }
        val togglePendingIntent = PendingIntent.getService(
            this,
            101,
            toggleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, VmMusicPlaybackService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val subtitle = buildString {
            append(if (isPlaying) "Playing in background" else "Paused")
            if (folder.isNotBlank()) {
                append(" · ")
                append(folder)
            }
        }

        return NotificationCompat.Builder(this, CHANNEL_MUSIC_PLAYBACK)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title.ifBlank { "VM Music Player" })
            .setContentText(subtitle)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPendingIntent)
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) "Pause" else "Play",
                togglePendingIntent,
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                stopPendingIntent,
            )
            .build()
    }

    companion object {
        const val CHANNEL_MUSIC_PLAYBACK = "vmchat_music_playback"
        const val NOTIFICATION_ID = 4102

        const val ACTION_PLAY = "com.example.action.MUSIC_PLAY"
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

        private val _stateFlow = MutableStateFlow(VmMusicPlaybackState())
        val stateFlow: StateFlow<VmMusicPlaybackState> = _stateFlow.asStateFlow()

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
