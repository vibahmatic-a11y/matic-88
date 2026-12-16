package com.example.ui.video

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import com.example.ui.theme.AspectRatio
import com.example.ui.theme.ClosedCaption
import com.example.ui.theme.Equalizer
import com.example.ui.theme.Forward10
import com.example.ui.theme.Fullscreen
import com.example.ui.theme.FullscreenExit
import com.example.ui.theme.Headphones
import com.example.ui.theme.LockOpen
import com.example.ui.theme.Pause
import com.example.ui.theme.Repeat
import com.example.ui.theme.RepeatOne
import com.example.ui.theme.Replay10
import com.example.ui.theme.ScreenRotation
import com.example.ui.theme.SkipNext
import com.example.ui.theme.SkipPrevious
import com.example.ui.theme.Speed
import com.example.ui.theme.Timer
import com.example.ui.theme.VolumeUp
import com.example.ui.theme.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.video.VmEqPreset
import com.example.video.VmVideoAudioEngine
import com.example.video.VmVideoItem
import com.example.video.VmVideoLibraryRepository
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@androidx.annotation.OptIn(UnstableApi::class)
private enum class VmAspectMode(val label: String, val resizeMode: Int) {
    FIT("Fit Box", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Expand", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FILL("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    WIDE("Wide", AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH),
}

private enum class VmGestureHudType {
    BRIGHTNESS,
    VOLUME,
    SEEK,
    JUMP,
}

private data class VmGestureHudState(
    val type: VmGestureHudType,
    val label: String,
)

private val SPEED_STEPS = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f)

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VmVideoPlaybackScreen(
    playlist: List<VmVideoItem>,
    initialIndex: Int,
    onBackToLibrary: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val configuration = LocalConfiguration.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    var currentIndex by remember(playlist, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, (playlist.size - 1).coerceAtLeast(0)))
    }
    val currentVideo = playlist.getOrNull(currentIndex) ?: run {
        onBackToLibrary()
        return
    }

    var isPlaying by remember { mutableStateOf(true) }
    var currentPositionMs by remember { mutableLongStateOf(currentVideo.lastPositionMs) }
    var durationMs by remember { mutableLongStateOf(currentVideo.durationMs) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }
    var showHud by remember { mutableStateOf(true) }
    var isScreenLocked by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var aspectMode by remember { mutableStateOf(VmAspectMode.FIT) }
    var videoZoomScale by remember { mutableFloatStateOf(1.0f) }
    var repeatOne by remember { mutableStateOf(false) }
    var abLoopStartMs by remember { mutableStateOf<Long?>(null) }
    var abLoopEndMs by remember { mutableStateOf<Long?>(null) }
    var sleepTimerMinutes by remember { mutableIntStateOf(0) }
    var sleepDeadlineMs by remember { mutableLongStateOf(0L) }
    var eqPreset by remember { mutableStateOf(VmEqPreset.FLAT) }
    var audioBoostPercent by remember { mutableIntStateOf(100) }
    var showEqSheet by remember { mutableStateOf(false) }
    var showTracksSheet by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var gestureHud by remember { mutableStateOf<VmGestureHudState?>(null) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }
    var externalSubtitleUri by remember(currentIndex) { mutableStateOf<Uri?>(null) }
    var playbackError by remember(currentIndex) { mutableStateOf<String?>(null) }
    var preferSoftwareDecoder by remember { mutableStateOf(false) }
    var autoSwFallbackAttempted by remember(currentIndex) { mutableStateOf(false) }
    var backgroundPlayEnabled by remember { mutableStateOf(false) }
    val latestBackgroundPlay by rememberUpdatedState(backgroundPlayEnabled)
    val lifecycleOwner = LocalLifecycleOwner.current

    val audioEngine = remember { VmVideoAudioEngine() }

    val exoPlayer = remember(preferSoftwareDecoder) {
        val renderersFactory = DefaultRenderersFactory(context).apply {
            setExtensionRendererMode(
                if (preferSoftwareDecoder) {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                } else {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                }
            )
            setEnableDecoderFallback(true)
        }
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(context, extractorsFactory)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1500, 35000, 500, 1000)
            .build()
        val attrs = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()
        ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(attrs, true)
            .build()
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !latestBackgroundPlay) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val subtitlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            externalSubtitleUri = uri
            Toast.makeText(context, "Subtitle track loaded.", Toast.LENGTH_SHORT).show()
        }
    }

    // Bind media item when video, decoder mode, or external subtitle changes
    LaunchedEffect(exoPlayer, currentVideo.id, externalSubtitleUri) {
        playbackError = null
        abLoopStartMs = null
        abLoopEndMs = null
        val uri = currentVideo.uriString.toUri()
        val itemBuilder = MediaItem.Builder().setUri(uri)
        VmVideoLibraryRepository.guessStreamManifestMimeType(currentVideo.uriString)?.let { mime ->
            itemBuilder.setMimeType(mime)
        }
        externalSubtitleUri?.let { subUri ->
            val subName = subUri.lastPathSegment?.lowercase().orEmpty()
            val subMime = when {
                subName.endsWith(".vtt") -> MimeTypes.TEXT_VTT
                subName.endsWith(".ass") || subName.endsWith(".ssa") -> MimeTypes.TEXT_SSA
                subName.endsWith(".ttml") || subName.endsWith(".xml") || subName.endsWith(".dfxp") -> MimeTypes.APPLICATION_TTML
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            val subConfig = MediaItem.SubtitleConfiguration.Builder(subUri)
                .setMimeType(subMime)
                .setLanguage("en")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            itemBuilder.setSubtitleConfigurations(listOf(subConfig))
        }
        exoPlayer.setMediaItem(itemBuilder.build())
        exoPlayer.prepare()
        val resumeTarget = if (currentPositionMs > 1_000L) currentPositionMs else currentVideo.lastPositionMs
        if (resumeTarget > 1_000L) {
            exoPlayer.seekTo(resumeTarget)
        }
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        exoPlayer.playWhenReady = true
    }

    // Listen to ExoPlayer events & attach AudioEngine
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing && exoPlayer.audioSessionId > 0) {
                    audioEngine.attach(exoPlayer.audioSessionId, eqPreset, audioBoostPercent)
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId > 0) {
                    audioEngine.attach(audioSessionId, eqPreset, audioBoostPercent)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(currentVideo.durationMs)
                    if (exoPlayer.audioSessionId > 0) {
                        audioEngine.attach(exoPlayer.audioSessionId, eqPreset, audioBoostPercent)
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    VmVideoLibraryRepository.savePlaybackPosition(context, currentVideo.id, 0L, durationMs)
                    if (repeatOne) {
                        exoPlayer.seekTo(0L)
                        exoPlayer.play()
                    } else if (currentIndex + 1 < playlist.size) {
                        currentIndex++
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!preferSoftwareDecoder && !autoSwFallbackAttempted) {
                    autoSwFallbackAttempted = true
                    preferSoftwareDecoder = true
                } else {
                    playbackError = error.localizedMessage ?: "Unable to decode this video format."
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            VmVideoLibraryRepository.savePlaybackPosition(
                context = context,
                videoId = currentVideo.id,
                positionMs = exoPlayer.currentPosition,
                durationMs = exoPlayer.duration.coerceAtLeast(durationMs),
            )
            exoPlayer.removeListener(listener)
            audioEngine.release()
            exoPlayer.release()
            try {
                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                val lp = activity?.window?.attributes
                if (lp != null && lp.screenBrightness >= 0f) {
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    activity.window?.attributes = lp
                }
            } catch (_: Exception) {
            }
        }
    }

    // Unlock sensor rotation only while inside the active video player; restore portrait on exit
    androidx.compose.runtime.DisposableEffect(activity) {
        try {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        } catch (_: Exception) {
        }
        onDispose {
            try {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                val win = activity?.window
                if (win != null) {
                    WindowCompat.getInsetsController(win, win.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            } catch (_: Exception) {
            }
        }
    }

    // Apply EQ & Boost live
    LaunchedEffect(eqPreset, audioBoostPercent) {
        if (exoPlayer.audioSessionId > 0) {
            audioEngine.attach(exoPlayer.audioSessionId, eqPreset, audioBoostPercent)
        }
    }

    // Keep screen on while playing
    LaunchedEffect(isPlaying) {
        try {
            if (isPlaying) {
                activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        } catch (_: Exception) {
        }
    }

    // Poll progress, handle A-B Loop & Sleep Timer
    LaunchedEffect(currentVideo.id, abLoopStartMs, abLoopEndMs, sleepDeadlineMs) {
        while (true) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(durationMs)
            if (!isScrubbing) {
                currentPositionMs = pos
            }
            if (dur > 0L) durationMs = dur

            val a = abLoopStartMs
            val b = abLoopEndMs
            if (a != null && b != null && b > a + 500L && pos >= b) {
                exoPlayer.seekTo(a)
            }

            if (sleepDeadlineMs > 0L && System.currentTimeMillis() >= sleepDeadlineMs) {
                sleepDeadlineMs = 0L
                sleepTimerMinutes = 0
                exoPlayer.pause()
                Toast.makeText(context, "VM Video Player sleep timer paused playback.", Toast.LENGTH_SHORT).show()
            }
            delay(350L)
        }
    }

    // Auto-hide HUD while playing
    LaunchedEffect(showHud, isPlaying, isScreenLocked, showEqSheet, showTracksSheet, showSpeedDialog, showSleepDialog) {
        if (showHud && isPlaying && !isScreenLocked && !showEqSheet && !showTracksSheet && !showSpeedDialog && !showSleepDialog) {
            delay(3500L)
            showHud = false
        }
    }

    // Clear floating gesture OSD
    LaunchedEffect(gestureHud) {
        if (gestureHud != null) {
            delay(1100L)
            gestureHud = null
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("vm_video_playback_screen"),
        color = Color.Black,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = videoZoomScale,
                        scaleY = videoZoomScale,
                    ),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        useController = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        resizeMode = aspectMode.resizeMode
                        player = exoPlayer
                    }
                },
                update = { pv ->
                    pv.resizeMode = aspectMode.resizeMode
                    if (pv.player !== exoPlayer) pv.player = exoPlayer
                },
            )

            // Cinema Gesture Surface
            var dragMode by remember { mutableStateOf<VmGestureHudType?>(null) }
            var dragStartBrightness by remember { mutableFloatStateOf(0.5f) }
            var dragStartVolume by remember { mutableFloatStateOf(0.5f) }
            var dragAccumulatedX by remember { mutableFloatStateOf(0f) }
            var dragAccumulatedY by remember { mutableFloatStateOf(0f) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isScreenLocked) {
                        detectTapGestures(
                            onTap = {
                                showHud = !showHud
                            },
                            onDoubleTap = { offset ->
                                if (isScreenLocked) return@detectTapGestures
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                if (offset.x < w * 0.42f) {
                                    val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                    gestureHud = VmGestureHudState(VmGestureHudType.JUMP, "-10s")
                                } else if (offset.x > w * 0.58f) {
                                    val maxDur = durationMs.coerceAtLeast(exoPlayer.currentPosition + 10_000L)
                                    val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                    gestureHud = VmGestureHudState(VmGestureHudType.JUMP, "+10s")
                                } else {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }
                            }
                        )
                    }
                    .pointerInput(isScreenLocked, durationMs) {
                        if (isScreenLocked) return@pointerInput
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                dragMode = null
                                dragAccumulatedX = 0f
                                dragAccumulatedY = 0f
                                val curBright = activity?.window?.attributes?.screenBrightness ?: 0.5f
                                dragStartBrightness = if (curBright < 0f) 0.5f else curBright.coerceIn(0.05f, 1f)
                                val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                                val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxVol / 2)
                                dragStartVolume = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
                                scrubPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                                // Determine candidate vertical side lazily on drag delta
                                dragMode = if (startOffset.x < size.width / 2f) {
                                    VmGestureHudType.BRIGHTNESS
                                } else {
                                    VmGestureHudType.VOLUME
                                }
                            },
                            onDragEnd = {
                                if (isScrubbing) {
                                    exoPlayer.seekTo(scrubPositionMs)
                                    currentPositionMs = scrubPositionMs
                                    isScrubbing = false
                                }
                                dragMode = null
                            },
                            onDragCancel = {
                                isScrubbing = false
                                dragMode = null
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragAccumulatedX += dragAmount.x
                                dragAccumulatedY += dragAmount.y

                                val absX = kotlin.math.abs(dragAccumulatedX)
                                val absY = kotlin.math.abs(dragAccumulatedY)

                                if (!isScrubbing && absX > 28f && absX > absY * 1.4f) {
                                    isScrubbing = true
                                    dragMode = VmGestureHudType.SEEK
                                }

                                if (isScrubbing || dragMode == VmGestureHudType.SEEK) {
                                    val dur = durationMs.coerceAtLeast(60_000L)
                                    val deltaMs = ((dragAccumulatedX / size.width.coerceAtLeast(1)) * 90_000f).toLong()
                                    val base = exoPlayer.currentPosition.coerceAtLeast(0L)
                                    scrubPositionMs = (base + deltaMs).coerceIn(0L, dur)
                                    val sign = if (deltaMs >= 0L) "+" else ""
                                    gestureHud = VmGestureHudState(
                                        VmGestureHudType.SEEK,
                                        "${VmVideoLibraryRepository.formatDuration(scrubPositionMs)} (${sign}${deltaMs / 1000L}s)"
                                    )
                                } else if (absY > 18f) {
                                    val deltaFrac = -dragAccumulatedY / (size.height.coerceAtLeast(1) * 0.7f)
                                    if (dragMode == VmGestureHudType.BRIGHTNESS) {
                                        val nextB = (dragStartBrightness + deltaFrac).coerceIn(0.05f, 1.0f)
                                        try {
                                            val lp = activity?.window?.attributes
                                            if (lp != null) {
                                                lp.screenBrightness = nextB
                                                activity.window?.attributes = lp
                                            }
                                        } catch (_: Exception) {
                                        }
                                        gestureHud = VmGestureHudState(
                                            VmGestureHudType.BRIGHTNESS,
                                            "Brightness ${(nextB * 100f).roundToInt()}%"
                                        )
                                    } else {
                                        val nextV = (dragStartVolume + deltaFrac).coerceIn(0f, 1.0f)
                                        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                                        try {
                                            audioManager?.setStreamVolume(
                                                AudioManager.STREAM_MUSIC,
                                                (nextV * maxVol).roundToInt().coerceIn(0, maxVol),
                                                0
                                            )
                                        } catch (_: Exception) {
                                        }
                                        gestureHud = VmGestureHudState(
                                            VmGestureHudType.VOLUME,
                                            "Volume ${(nextV * 100f).roundToInt()}%"
                                        )
                                    }
                                }
                            }
                        )
                    },
            )

            // Floating Gesture OSD Pill
            gestureHud?.let { osd ->
                Surface(
                    modifier = Modifier.align(Alignment.Center),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.76f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val icon = when (osd.type) {
                            VmGestureHudType.BRIGHTNESS -> Icons.Filled.WbSunny
                            VmGestureHudType.VOLUME -> Icons.AutoMirrored.Filled.VolumeUp
                            else -> Icons.Filled.Speed
                        }
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = osd.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                }
            }

            if (!playbackError.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = playbackError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!preferSoftwareDecoder) {
                                OutlinedButton(
                                    onClick = { preferSoftwareDecoder = true },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text("Use SW Fallback")
                                }
                            }
                            Button(onClick = onBackToLibrary, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Back to Library")
                            }
                        }
                    }
                }
            }

            // Unlock pill when Screen Lock is enabled
            if (isScreenLocked && showHud) {
                Button(
                    onClick = { isScreenLocked = false },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .heightIn(min = 48.dp)
                        .testTag("vm_video_unlock_button"),
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(id = R.string.vm_video_unlock_screen))
                }
            }

            // Full Cinema HUD
            AnimatedVisibility(
                visible = showHud && !isScreenLocked,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top Bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                                )
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = onBackToLibrary,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("vm_video_player_back_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back to library",
                                    tint = Color.White,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentVideo.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val badgeLine = buildList {
                                    if (currentVideo.resolutionLabel.isNotBlank()) add(currentVideo.resolutionLabel)
                                    add(aspectMode.label)
                                    if (backgroundPlayEnabled) add("Bg Play")
                                    add(if (preferSoftwareDecoder) "SW Fallback" else "HW+SW")
                                    add("${playbackSpeed}x")
                                    if (audioBoostPercent > 100) add("Boost $audioBoostPercent%")
                                    if (eqPreset != VmEqPreset.FLAT) add(eqPreset.title)
                                    if (sleepTimerMinutes > 0) add("Sleep ${sleepTimerMinutes}m")
                                }.joinToString(" · ")
                                Text(
                                    text = badgeLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 2,
                                )
                            }
                            IconButton(
                                onClick = { showEqSheet = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("vm_video_eq_button"),
                            ) {
                                Icon(Icons.Filled.Equalizer, contentDescription = "EQ & Volume Boost", tint = Color.White)
                            }
                            IconButton(
                                onClick = { showTracksSheet = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("vm_video_tracks_button"),
                            ) {
                                Icon(Icons.Filled.ClosedCaption, contentDescription = "Audio & Subtitles", tint = Color.White)
                            }
                            IconButton(
                                onClick = {
                                    val targetLandscape = configuration.orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE
                                    try {
                                        activity?.requestedOrientation = if (targetLandscape) {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                        } else {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                        }
                                        val win = activity?.window
                                        if (win != null) {
                                            val controller = WindowCompat.getInsetsController(win, win.decorView)
                                            if (targetLandscape) {
                                                controller.systemBarsBehavior =
                                                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                                                controller.hide(WindowInsetsCompat.Type.systemBars())
                                            } else {
                                                controller.show(WindowInsetsCompat.Type.systemBars())
                                            }
                                        }
                                    } catch (_: Exception) {
                                    }
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("vm_video_rotate_button"),
                            ) {
                                Icon(Icons.Filled.ScreenRotation, contentDescription = "Rotate screen", tint = Color.White)
                            }
                        }

                        // Upper Features Box: wraps all tools cleanly so everything fits without cutting off
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("vm_video_upper_features_box"),
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Black.copy(alpha = 0.56f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                        ) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                val isExpanded = aspectMode == VmAspectMode.ZOOM
                                UpperFeatureChip(
                                    label = if (isExpanded) "Fit Box" else "Expand",
                                    icon = if (isExpanded) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                    active = isExpanded,
                                    testTag = "vm_video_expand_button",
                                    onClick = {
                                        if (isExpanded) {
                                            aspectMode = VmAspectMode.FIT
                                            videoZoomScale = 1.0f
                                        } else {
                                            aspectMode = VmAspectMode.ZOOM
                                        }
                                    },
                                )
                                UpperFeatureChip(
                                    label = if (backgroundPlayEnabled) "Bg Play ON" else "Bg Play",
                                    icon = Icons.Filled.Headphones,
                                    active = backgroundPlayEnabled,
                                    testTag = "vm_video_bg_play_button",
                                    onClick = {
                                        backgroundPlayEnabled = !backgroundPlayEnabled
                                        Toast.makeText(
                                            context,
                                            if (backgroundPlayEnabled) {
                                                "Background audio play enabled."
                                            } else {
                                                "Background audio play disabled."
                                            },
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                )
                                UpperFeatureChip(
                                    label = aspectMode.label,
                                    icon = Icons.Filled.AspectRatio,
                                    active = aspectMode != VmAspectMode.FIT,
                                    testTag = "vm_video_aspect_button",
                                    onClick = {
                                        val nextIdx = (aspectMode.ordinal + 1) % VmAspectMode.entries.size
                                        aspectMode = VmAspectMode.entries[nextIdx]
                                    },
                                )
                                UpperFeatureChip(
                                    label = "${playbackSpeed}x",
                                    icon = Icons.Filled.Speed,
                                    active = playbackSpeed != 1.0f,
                                    testTag = "vm_video_speed_button",
                                    onClick = { showSpeedDialog = true },
                                )
                                UpperFeatureChip(
                                    label = "Zoom ${videoZoomScale}x",
                                    active = videoZoomScale != 1.0f,
                                    testTag = "vm_video_zoom_button",
                                    onClick = {
                                        videoZoomScale = when {
                                            videoZoomScale < 1.2f -> 1.5f
                                            videoZoomScale < 1.8f -> 2.0f
                                            else -> 1.0f
                                        }
                                    },
                                )
                                val abLabel = when {
                                    abLoopStartMs == null -> "A-B"
                                    abLoopEndMs == null -> "Set B"
                                    else -> "Clear A-B"
                                }
                                UpperFeatureChip(
                                    label = abLabel,
                                    active = abLoopStartMs != null,
                                    onClick = {
                                        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                                        when {
                                            abLoopStartMs == null -> {
                                                abLoopStartMs = pos
                                                Toast.makeText(context, "A-B Loop Start (A) set.", Toast.LENGTH_SHORT).show()
                                            }
                                            abLoopEndMs == null -> {
                                                if (pos > (abLoopStartMs ?: 0L) + 500L) {
                                                    abLoopEndMs = pos
                                                    Toast.makeText(context, "A-B Loop Active.", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    abLoopStartMs = null
                                                }
                                            }
                                            else -> {
                                                abLoopStartMs = null
                                                abLoopEndMs = null
                                                Toast.makeText(context, "A-B Loop Cleared.", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                )
                                UpperFeatureChip(
                                    label = if (sleepTimerMinutes > 0) "Sleep ${sleepTimerMinutes}m" else "Sleep",
                                    icon = Icons.Filled.Timer,
                                    active = sleepTimerMinutes > 0,
                                    onClick = { showSleepDialog = true },
                                )
                                UpperFeatureChip(
                                    label = if (preferSoftwareDecoder) "SW Fallback" else "HW+SW",
                                    active = preferSoftwareDecoder,
                                    testTag = "vm_video_decoder_toggle_button",
                                    onClick = { preferSoftwareDecoder = !preferSoftwareDecoder },
                                )
                                UpperFeatureChip(
                                    label = "Lock",
                                    icon = Icons.Filled.LockOpen,
                                    onClick = { isScreenLocked = true },
                                )
                            }
                        }
                    }

                    // Bottom Transport & Seek Bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        val sliderMax = durationMs.coerceAtLeast(1L).toFloat()
                        val displayPos = if (isScrubbing) scrubPositionMs else currentPositionMs

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = VmVideoLibraryRepository.formatDuration(displayPos),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                            )
                            Text(
                                text = VmVideoLibraryRepository.formatDuration(durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.8f),
                            )
                        }

                        Slider(
                            value = displayPos.toFloat().coerceIn(0f, sliderMax),
                            onValueChange = {
                                isScrubbing = true
                                scrubPositionMs = it.toLong()
                            },
                            onValueChangeFinished = {
                                exoPlayer.seekTo(scrubPositionMs)
                                currentPositionMs = scrubPositionMs
                                isScrubbing = false
                            },
                            valueRange = 0f..sliderMax,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = { repeatOne = !repeatOne },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = if (repeatOne) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                    contentDescription = "Repeat mode",
                                    tint = if (repeatOne) MaterialTheme.colorScheme.primary else Color.White,
                                )
                            }
                            IconButton(
                                enabled = currentIndex > 0,
                                onClick = {
                                    VmVideoLibraryRepository.savePlaybackPosition(context, currentVideo.id, exoPlayer.currentPosition, durationMs)
                                    currentIndex--
                                },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    Icons.Filled.SkipPrevious,
                                    contentDescription = "Previous video",
                                    tint = if (currentIndex > 0) Color.White else Color.White.copy(alpha = 0.35f),
                                )
                            }
                            IconButton(
                                onClick = {
                                    val t = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                    exoPlayer.seekTo(t)
                                    currentPositionMs = t
                                },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(Icons.Filled.Replay10, contentDescription = "Rewind 10s", tint = Color.White)
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                            ) {
                                IconButton(
                                    onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                                    modifier = Modifier
                                        .size(56.dp)
                                        .testTag("vm_video_play_pause_button"),
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = {
                                    val t = (exoPlayer.currentPosition + 10_000L).coerceAtMost(durationMs.coerceAtLeast(exoPlayer.currentPosition + 10_000L))
                                    exoPlayer.seekTo(t)
                                    currentPositionMs = t
                                },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(Icons.Filled.Forward10, contentDescription = "Forward 10s", tint = Color.White)
                            }
                            IconButton(
                                enabled = currentIndex + 1 < playlist.size,
                                onClick = {
                                    VmVideoLibraryRepository.savePlaybackPosition(context, currentVideo.id, exoPlayer.currentPosition, durationMs)
                                    currentIndex++
                                },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    Icons.Filled.SkipNext,
                                    contentDescription = "Next video",
                                    tint = if (currentIndex + 1 < playlist.size) Color.White else Color.White.copy(alpha = 0.35f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpeedDialog) {
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text(stringResource(id = R.string.vm_video_speed_title)) },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SPEED_STEPS.forEach { spd ->
                        FilterChip(
                            selected = playbackSpeed == spd,
                            onClick = {
                                playbackSpeed = spd
                                exoPlayer.setPlaybackSpeed(spd)
                                showSpeedDialog = false
                            },
                            label = { Text("${spd}x") },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedDialog = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(id = R.string.auth_dialog_close))
                }
            },
        )
    }

    if (showEqSheet) {
        AlertDialog(
            onDismissRequest = { showEqSheet = false },
            title = { Text(stringResource(id = R.string.vm_video_eq_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Loudness Boost: $audioBoostPercent%",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Slider(
                        value = audioBoostPercent.toFloat(),
                        onValueChange = { audioBoostPercent = it.roundToInt() },
                        valueRange = 100f..200f,
                        steps = 9,
                    )
                    Text(
                        text = stringResource(id = R.string.vm_video_eq_presets_label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VmEqPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = eqPreset == preset,
                                onClick = { eqPreset = preset },
                                label = { Text(preset.title) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEqSheet = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(id = R.string.auth_dialog_close))
                }
            },
        )
    }

    if (showTracksSheet) {
        val audioGroups = remember(currentTracks) {
            currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        }
        val textGroups = remember(currentTracks) {
            currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        }
        AlertDialog(
            onDismissRequest = { showTracksSheet = false },
            title = { Text(stringResource(id = R.string.vm_video_tracks_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Audio Tracks (${audioGroups.size})", fontWeight = FontWeight.Bold)
                    if (audioGroups.isEmpty()) {
                        Text("Default audio track active.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        audioGroups.forEachIndexed { idx, group ->
                            val fmt = group.getTrackFormat(0)
                            val label = fmt.label ?: fmt.language ?: "Audio Track ${idx + 1}"
                            FilterChip(
                                selected = group.isSelected,
                                onClick = {
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(
                                            androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0)
                                        )
                                        .build()
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                    Text("Subtitles / Captions (${textGroups.size})", fontWeight = FontWeight.Bold)
                    textGroups.forEachIndexed { idx, group ->
                        val fmt = group.getTrackFormat(0)
                        val label = fmt.label ?: fmt.language ?: "Subtitle ${idx + 1}"
                        FilterChip(
                            selected = group.isSelected,
                            onClick = {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(
                                        androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0)
                                    )
                                    .build()
                            },
                            label = { Text(label) },
                        )
                    }
                    OutlinedButton(
                        onClick = { subtitlePickerLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(id = R.string.vm_video_load_subtitle))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTracksSheet = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(id = R.string.auth_dialog_close))
                }
            },
        )
    }

    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = { Text(stringResource(id = R.string.vm_video_sleep_title)) },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(0, 15, 30, 60).forEach { mins ->
                        FilterChip(
                            selected = sleepTimerMinutes == mins,
                            onClick = {
                                sleepTimerMinutes = mins
                                sleepDeadlineMs = if (mins > 0) {
                                    System.currentTimeMillis() + (mins * 60_000L)
                                } else {
                                    0L
                                }
                                showSleepDialog = false
                            },
                            label = { Text(if (mins == 0) "Off" else "$mins min") },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepDialog = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(id = R.string.auth_dialog_close))
                }
            },
        )
    }
}

@Composable
private fun UpperFeatureChip(
    label: String,
    icon: ImageVector? = null,
    active: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit,
) {
    val bg = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.08f)
    val border = if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.26f)
    val tint = if (active) MaterialTheme.colorScheme.primary else Color.White
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .heightIn(min = 40.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = tint,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
