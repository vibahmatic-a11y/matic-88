package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import java.util.concurrent.Executors
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.ScreenRotation
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.UserProfileRepository
import com.example.data.VmChatSocialRepository
import com.example.data.VmShopRepository
import com.example.data.isLiveConfigAdmin
import com.example.ui.auth.AuthProfileViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.attemptAutoSignIn
import com.example.ui.developer.DeveloperBlockingGateScreen
import com.example.ui.developer.DeveloperConsoleDialog
import com.example.ui.developer.DeveloperConsoleViewModel
import com.example.ui.developer.DeveloperPasswordDialog
import com.example.ui.developer.LiveTickerBroadcastBar
import com.example.ui.liveconfig.AdminLiveConfigDialog
import com.example.ui.liveconfig.LiveConfigBanners
import com.example.ui.liveconfig.LiveConfigViewModel
import com.example.ui.liveconfig.ReinstallVmChatUpgradeDialog
import com.example.ui.liveconfig.SupportVmChatDialog
import com.example.ui.theme.VmChatTheme
import com.example.ui.video.VmVideoPlayerDialog
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.lifecycleScope
import com.example.data.LiveConfigRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

private object WebViewStartupCoordinator {
    private val readyFlow = MutableStateFlow(false)
    @Volatile
    private var started = false
    private val executor = Executors.newSingleThreadExecutor()

    fun warmUp(context: android.content.Context) {
        if (readyFlow.value || started) return
        started = true
        try {
            val appCtx = context.applicationContext
            val config = WebViewStartUpConfig.Builder(executor).build()
            WebViewCompat.startUpWebView(
                appCtx,
                config,
                object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
                    override fun onResult(result: WebViewStartUpResult) {
                        readyFlow.value = true
                    }

                    override fun onError(error: WebViewStartupException) {
                        readyFlow.value = true
                    }
                },
            )
        } catch (_: Throwable) {
            readyFlow.value = true
        }
    }

    suspend fun awaitReady(context: android.content.Context, timeoutMs: Long = 850L) {
        warmUp(context)
        if (readyFlow.value) return
        withTimeoutOrNull(timeoutMs) {
            readyFlow.first { it }
        }
        readyFlow.value = true
    }
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WebViewStartupCoordinator.warmUp(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark("#065C18".toColorInt()),
            navigationBarStyle = SystemBarStyle.dark("#050507".toColorInt())
        )
        setContent {
            VmChatTheme {
                AppNavigation()
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                LiveConfigRepository(applicationContext).getCachedConfig()
            } catch (_: Exception) {
            }
        }
    }
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
private fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val authUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    var signedInOverride by remember { mutableStateOf<FirebaseUser?>(auth.currentUser) }
    var attemptedAutoSignIn by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(authUser?.uid) {
        signedInOverride = authUser
    }

    DisposableEffect(lifecycleOwner, auth) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                signedInOverride = auth.currentUser
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(attemptedAutoSignIn) {
        if (!attemptedAutoSignIn && auth.currentUser == null) {
            attemptedAutoSignIn = true
            repeat(3) { withFrameNanos { } }
            delay(850L)
            if (auth.currentUser == null) {
                attemptAutoSignIn(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = { signedInOverride = auth.currentUser },
                    onUnauthenticated = {},
                    scope = scope,
                )
            }
        }
    }

    val user = authUser ?: signedInOverride
    if (user == null) {
        AuthScreen(onAuthSuccess = { signedInOverride = auth.currentUser })
    } else {
        key(user.uid) {
            VmChatAuthenticatedHost(
                user = user,
                credentialManager = credentialManager,
                authScope = scope,
            )
        }
    }
}

private fun buildFirebaseUserJson(user: FirebaseUser): String {
    val displayName = user.displayName?.takeIf { it.isNotBlank() }
        ?: com.example.ui.auth.PhoneAuthProfileState.pendingDisplayName.takeIf { it.isNotBlank() }
        ?: user.email?.substringBefore('@')?.takeIf { it.isNotBlank() }
        ?: user.phoneNumber?.takeIf { it.isNotBlank() }?.let { "VM ${it.takeLast(4)}" }
        ?: "VM User"
    return JSONObject().apply {
        put("uid", user.uid)
        put("displayName", displayName)
        put("email", user.email ?: JSONObject.NULL)
        put("emailVerified", user.isEmailVerified)
        put("phoneNumber", user.phoneNumber ?: JSONObject.NULL)
        put("photoURL", user.photoUrl?.toString() ?: JSONObject.NULL)
        put("isAnonymous", false)
    }.toString()
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun VmChatAuthenticatedHost(
    user: FirebaseUser,
    credentialManager: CredentialManager,
    authScope: CoroutineScope,
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val profileViewModel: AuthProfileViewModel = viewModel(
        key = user.uid,
        factory = AuthProfileViewModel.factory(user.uid),
    )
    @Suppress("UNUSED_VARIABLE")
    val profileState by profileViewModel.profileState.collectAsStateWithLifecycle()

    val liveConfigViewModel: LiveConfigViewModel = viewModel(
        key = "live_${user.uid}",
        factory = LiveConfigViewModel.factory(user.uid),
    )
    val liveConfig by liveConfigViewModel.liveConfig.collectAsStateWithLifecycle()
    val dismissedAnnouncementText by liveConfigViewModel.dismissedAnnouncementText.collectAsStateWithLifecycle()
    val dismissedUpgradeVersionCode by liveConfigViewModel.dismissedUpgradeVersionCode.collectAsStateWithLifecycle()
    val isPublishingConfig by liveConfigViewModel.isPublishing.collectAsStateWithLifecycle()
    val publishMessage by liveConfigViewModel.publishMessage.collectAsStateWithLifecycle()
    val isAdminUser = remember(user.uid, user.email, user.isEmailVerified) { isLiveConfigAdmin(user) }
    var showAdminDialog by remember { mutableStateOf(false) }
    var showSupportDialog by remember { mutableStateOf(false) }
    var showVideoPlayer by remember { mutableStateOf(false) }
    var showReinstallDialog by rememberSaveable(user.uid) { mutableStateOf(false) }

    val developerViewModel: DeveloperConsoleViewModel = viewModel(
        key = "dev_${user.uid}",
        factory = DeveloperConsoleViewModel.factory(user.uid),
    )
    val isDevUnlocked by developerViewModel.isUnlocked.collectAsStateWithLifecycle()
    val devUnlockError by developerViewModel.unlockError.collectAsStateWithLifecycle()
    val devLockoutSeconds by developerViewModel.lockoutSecondsRemaining.collectAsStateWithLifecycle()
    val devUsers by developerViewModel.users.collectAsStateWithLifecycle()
    val devDirectoryUsers by developerViewModel.directoryUsers.collectAsStateWithLifecycle()
    val isLoadingDevUsers by developerViewModel.isLoadingUsers.collectAsStateWithLifecycle()
    val devUsersError by developerViewModel.usersError.collectAsStateWithLifecycle()
    val devSelectedUserId by developerViewModel.selectedUserId.collectAsStateWithLifecycle()
    val devSelectedUserChats by developerViewModel.selectedUserChats.collectAsStateWithLifecycle()
    val isLoadingDevUserChats by developerViewModel.isLoadingUserChats.collectAsStateWithLifecycle()
    val isExportingDevDossier by developerViewModel.isExportingDossier.collectAsStateWithLifecycle()
    val devActivities by developerViewModel.activities.collectAsStateWithLifecycle()
    val devModerationChats by developerViewModel.moderationChats.collectAsStateWithLifecycle()
    val devSelectedModChatId by developerViewModel.selectedModerationChatId.collectAsStateWithLifecycle()
    val devInspectedMessages by developerViewModel.inspectedMessages.collectAsStateWithLifecycle()
    val isLoadingDevActivity by developerViewModel.isLoadingActivity.collectAsStateWithLifecycle()
    val isLoadingDevMessages by developerViewModel.isLoadingMessages.collectAsStateWithLifecycle()
    val devActivityError by developerViewModel.activityError.collectAsStateWithLifecycle()
    val devProbes by developerViewModel.probes.collectAsStateWithLifecycle()
    val isProbingDev by developerViewModel.isProbing.collectAsStateWithLifecycle()
    val devStorage by developerViewModel.storageSnapshot.collectAsStateWithLifecycle()
    val devConsoleLogs by developerViewModel.consoleLogs.collectAsStateWithLifecycle()
    val devJsOutput by developerViewModel.jsOutput.collectAsStateWithLifecycle()
    val isSavingDevControls by developerViewModel.isSavingControls.collectAsStateWithLifecycle()
    val devControlsMessage by developerViewModel.controlsMessage.collectAsStateWithLifecycle()
    var showDeveloperSheet by remember { mutableStateOf(false) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var bridgeRef by remember { mutableStateOf<VmChatAndroidBridge?>(null) }
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }
    var customFullscreenView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var latestUserJson by remember(user.uid) { mutableStateOf(buildFirebaseUserJson(user)) }
    var latestIdToken by remember(user.uid) { mutableStateOf("") }
    var latestLiveConfigJson by remember(user.uid) { mutableStateOf(liveConfig.toJsonString()) }
    var latestDirectoryUsersJson by remember(user.uid) { mutableStateOf("[]") }
    var latestCloudChatsJson by remember(user.uid) { mutableStateOf("[]") }
    var latestShopListingsJson by remember(user.uid) { mutableStateOf("[]") }
    var latestBusinessProfilesJson by remember(user.uid) { mutableStateOf("[]") }
    var latestBusinessProductsJson by remember(user.uid) { mutableStateOf("[]") }
    var latestBgMusicStateJson by remember { mutableStateOf(VmMusicPlaybackService.stateFlow.value.toJsonString()) }
    val latestCloudMessagesByChat = remember(user.uid) { ConcurrentHashMap<String, String>() }
    val messageObserverJobs = remember(user.uid) { ConcurrentHashMap<String, Job>() }
    val warmSubscribedChatIds = remember(user.uid) { java.util.Collections.synchronizedSet(HashSet<String>()) }

    var isAppInForeground by remember { mutableStateOf(true) }
    var readReceiptsEnabled by remember(user.uid) { mutableStateOf(true) }
    var activeOpenChatId by remember(user.uid) { mutableStateOf("") }
    val activityTracker = remember(user.uid) {
        object {
            var lastScreenName: String = "chats"
            var lastTargetName: String = ""
            var writeJob: Job? = null
        }
    }
    val sessionStartMs = remember(user.uid) { System.currentTimeMillis() }
    val lastObservedChatAt = remember(user.uid) { ConcurrentHashMap<String, Long>() }
    var hasLiveConfigBaseline by remember(user.uid) { mutableStateOf(false) }
    var lastNotifiedAnnouncement by remember(user.uid) { mutableStateOf("") }
    var lastNotifiedVersionCode by remember(user.uid) { mutableStateOf(BuildConfig.VERSION_CODE.toLong()) }
    var isWebViewLoaded by remember(user.uid) { mutableStateOf(false) }
    var webViewLoadProgress by remember(user.uid) { mutableStateOf(0) }
    var mountWebView by remember(user.uid) { mutableStateOf(false) }

    LaunchedEffect(user.uid) {
        WebViewStartupCoordinator.awaitReady(context, timeoutMs = 250L)
        mountWebView = true
        delay(3_000L)
        isWebViewLoaded = true
    }

    val databaseId = remember(context) { context.getString(R.string.firestore_database_id) }
    val firestoreDb = remember(databaseId) { FirebaseFirestore.getInstance(databaseId) }
    val socialRepository = remember(user.uid, firestoreDb) { VmChatSocialRepository(firestoreDb) }
    val userProfileRepository = remember(user.uid, firestoreDb) { UserProfileRepository(firestoreDb) }
    val shopRepository = remember(user.uid, firestoreDb) { VmShopRepository(firestoreDb) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val lastMarkedReadMsgIdByChat = remember(user.uid) { java.util.concurrent.ConcurrentHashMap<String, String>() }

    fun ensureChatMessageSubscription(rawChatId: String) {
        val cleanId = rawChatId.trim()
        if (cleanId.isEmpty() || cleanId.startsWith("saved_") || messageObserverJobs.containsKey(cleanId)) return
        val job = authScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            try {
                socialRepository.observeMessages(cleanId, user.uid).collect { list ->
                    val json = JSONArray(list.map { it.toJsonObject() }).toString()
                    val prevJson = latestCloudMessagesByChat[cleanId]
                    if (json != prevJson) {
                        latestCloudMessagesByChat[cleanId] = json
                        val quotedId = JSONObject.quote(cleanId)
                        activity?.runOnUiThread {
                            webViewRef?.evaluateJavascript(
                                "window.__VM_CLOUD_MESSAGES__ = window.__VM_CLOUD_MESSAGES__ || {}; window.__VM_CLOUD_MESSAGES__[$quotedId] = $json; window.dispatchEvent(new CustomEvent('vm-cloud-messages-updated', { detail: { chatId: $quotedId, messages: $json } }));",
                                null
                            )
                        }
                    }
                    if (isAppInForeground && activeOpenChatId == cleanId && readReceiptsEnabled) {
                        val latestPeerMsgId = list.lastOrNull { it.senderId.isNotBlank() && it.senderId != user.uid }?.id
                        if (!latestPeerMsgId.isNullOrBlank() && lastMarkedReadMsgIdByChat[cleanId] != latestPeerMsgId) {
                            lastMarkedReadMsgIdByChat[cleanId] = latestPeerMsgId
                            launch(Dispatchers.IO) {
                                socialRepository.markChatRead(cleanId)
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                messageObserverJobs.remove(cleanId)
            }
        }
        val existingJob = messageObserverJobs.putIfAbsent(cleanId, job)
        if (existingJob != null) {
            job.cancel()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(user.uid) {
        VmNotificationHelper.ensureChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                delay(750L)
                val prefs = context.getSharedPreferences("vmchat_notif_prefs", android.content.Context.MODE_PRIVATE)
                if (!prefs.getBoolean("asked_post_notifications", false)) {
                    prefs.edit { putBoolean("asked_post_notifications", true) }
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    val isModalOverlayOpen = showAdminDialog || showDeveloperSheet || showSupportDialog || showVideoPlayer || showReinstallDialog
    LaunchedEffect(isModalOverlayOpen, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (isModalOverlayOpen) {
            wv.onPause()
        } else {
            wv.onResume()
        }
    }

    DisposableEffect(lifecycleOwner, user.uid) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (!showAdminDialog && !showDeveloperSheet && !showSupportDialog && !showVideoPlayer) {
                        webViewRef?.onResume()
                    }
                    webViewRef?.resumeTimers()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    webViewRef?.onPause()
                }
                Lifecycle.Event.ON_START -> {
                    isAppInForeground = true
                    authScope.launch(Dispatchers.IO) {
                        socialRepository.updateMyPresence(online = true)
                        if (activeOpenChatId.isNotBlank() && readReceiptsEnabled) {
                            socialRepository.markChatRead(activeOpenChatId)
                        }
                        socialRepository.reportUserActivity(
                            screen = activityTracker.lastScreenName,
                            isOnline = true,
                            isTyping = false,
                            activeChatId = activeOpenChatId,
                            activeTargetName = activityTracker.lastTargetName,
                            typingPreview = "",
                        )
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    isAppInForeground = false
                    authScope.launch(Dispatchers.IO) {
                        socialRepository.updateMyPresence(online = false)
                        socialRepository.reportUserActivity(
                            screen = activityTracker.lastScreenName,
                            isOnline = false,
                            isTyping = false,
                            activeChatId = activeOpenChatId,
                            activeTargetName = activityTracker.lastTargetName,
                            typingPreview = "",
                        )
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(user.uid, isAppInForeground) {
        if (!isAppInForeground) return@LaunchedEffect
        while (isAppInForeground) {
            delay(55_000L)
            if (isAppInForeground) {
                withContext(Dispatchers.IO) {
                    socialRepository.updateMyPresence(online = true)
                }
            }
        }
    }

    LaunchedEffect(user.uid) {
        VmMusicPlaybackService.stateFlow.collect { state ->
            val json = state.toJsonString()
            latestBgMusicStateJson = json
            webViewRef?.evaluateJavascript(
                "window.__VM_BG_MUSIC_STATE__ = $json; window.dispatchEvent(new CustomEvent('vm-music-state', { detail: $json }));",
                null
            )
        }
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val req = pendingPermissionRequest
        pendingPermissionRequest = null
        if (req == null) return@rememberLauncherForActivityResult

        val grantable = mutableListOf<String>()
        for (res in req.resources) {
            when (res) {
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
                    val granted = results[Manifest.permission.RECORD_AUDIO] == true ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    if (granted) grantable.add(res)
                }
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
                    val granted = results[Manifest.permission.CAMERA] == true ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    if (granted) grantable.add(res)
                }
            }
        }
        if (grantable.isNotEmpty()) {
            req.grant(grantable.toTypedArray())
        } else {
            req.deny()
            Toast.makeText(
                context,
                "Allow Microphone & Camera permissions in App Settings to use voice notes and calls.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    LaunchedEffect(user.uid, user.displayName, user.email, user.phoneNumber, user.photoUrl) {
        latestUserJson = buildFirebaseUserJson(user)
        profileViewModel.syncSignedInUser(user)
        latestIdToken = try {
            user.getIdToken(false).await().token.orEmpty()
        } catch (_: Exception) {
            ""
        }
        webViewRef?.evaluateJavascript(
            "window.__VM_NATIVE_FIREBASE_USER__ = $latestUserJson; window.dispatchEvent(new Event('vm-native-auth-changed'));",
            null
        )
    }

    LaunchedEffect(liveConfig, isAdminUser, dismissedUpgradeVersionCode) {
        latestLiveConfigJson = liveConfig.toJsonString()
        webViewRef?.evaluateJavascript(
            "window.__VM_LIVE_CONFIG__ = $latestLiveConfigJson; window.dispatchEvent(new CustomEvent('vm-live-config-updated', { detail: $latestLiveConfigJson }));",
            null
        )
        if (!isAdminUser &&
            liveConfig.hasAvailableUpdate(BuildConfig.VERSION_CODE) &&
            !liveConfig.isForceUpdateRequired(BuildConfig.VERSION_CODE) &&
            liveConfig.latestVersionCode > dismissedUpgradeVersionCode
        ) {
            showReinstallDialog = true
        }
        if (!hasLiveConfigBaseline) {
            hasLiveConfigBaseline = true
            lastNotifiedAnnouncement = liveConfig.announcementText
            if (liveConfig.latestVersionCode > lastNotifiedVersionCode) {
                lastNotifiedVersionCode = liveConfig.latestVersionCode
            }
        } else {
            val ann = liveConfig.announcementText.trim()
            if (ann.isNotEmpty() && ann != lastNotifiedAnnouncement && ann != dismissedAnnouncementText) {
                lastNotifiedAnnouncement = ann
                VmNotificationHelper.notifyImportant(
                    context = context,
                    title = liveConfig.announcementTitle.ifBlank { "VM Chat Announcement" },
                    body = ann,
                    category = "update",
                    tag = "live_announcement",
                )
            }
            if (liveConfig.hasAvailableUpdate(BuildConfig.VERSION_CODE) &&
                liveConfig.latestVersionCode > lastNotifiedVersionCode
            ) {
                lastNotifiedVersionCode = liveConfig.latestVersionCode
                VmNotificationHelper.notifyImportant(
                    context = context,
                    title = "Reinstall VM Chat v${liveConfig.latestVersionName}",
                    body = "A new VM Chat upgrade is ready. Tap to download & reinstall.",
                    category = "update",
                    tag = "live_update_${liveConfig.latestVersionCode}",
                )
            }
        }
    }

    LaunchedEffect(user.uid) {
        launch {
            try {
                socialRepository.observeDirectoryUsers().collect { list ->
                    val json = JSONArray(list.map { it.toJsonObject() }).toString()
                    latestDirectoryUsersJson = json
                    webViewRef?.evaluateJavascript(
                        "window.__VM_DIRECTORY_USERS__ = $json; window.dispatchEvent(new CustomEvent('vm-directory-users-updated', { detail: $json }));",
                        null
                    )
                }
            } catch (_: Exception) {
            }
        }
        launch {
            try {
                var initialLoaded = false
                socialRepository.observeChats(user.uid).collect { list ->
                    val json = JSONArray(list.map { it.toJsonObject() }).toString()
                    latestCloudChatsJson = json
                    webViewRef?.evaluateJavascript(
                        "window.__VM_CLOUD_CHATS__ = $json; window.dispatchEvent(new CustomEvent('vm-cloud-chats-updated', { detail: $json }));",
                        null
                    )
                    launch(Dispatchers.IO) {
                        socialRepository.markChatsDeliveredIfNeeded(list, user.uid)
                    }
                    val warmIds = list.take(15).mapNotNull { room ->
                        room.chatId.ifBlank { room.id }.trim().takeIf { it.isNotEmpty() && !it.startsWith("saved_") }
                    }
                    synchronized(warmSubscribedChatIds) {
                        warmSubscribedChatIds.clear()
                        warmSubscribedChatIds.addAll(warmIds)
                    }
                    warmIds.forEach { rid -> ensureChatMessageSubscription(rid) }
                    if (!initialLoaded) {
                        initialLoaded = true
                        list.forEach { room ->
                            val rid = room.chatId.ifBlank { room.id }
                            if (rid.isNotBlank()) {
                                lastObservedChatAt[rid] = room.sortTimestampMs()
                            }
                        }
                    } else {
                        list.forEach { room ->
                            val rid = room.chatId.ifBlank { room.id }
                            if (rid.isBlank()) return@forEach
                            val msgAt = room.sortTimestampMs()
                            val prevAt = lastObservedChatAt[rid] ?: 0L
                            if (msgAt > prevAt) {
                                lastObservedChatAt[rid] = msgAt
                                val fromOther = room.lastSenderId.isNotBlank() && room.lastSenderId != user.uid
                                val chatHiddenOrBg = !isAppInForeground || activeOpenChatId != rid
                                if (msgAt > sessionStartMs && fromOther && chatHiddenOrBg && room.lastMessageText.isNotBlank()) {
                                    val title = room.lastSenderName.ifBlank {
                                        room.title.ifBlank { "New VM Chat message" }
                                    }
                                    VmNotificationHelper.notifyImportant(
                                        context = context,
                                        title = title,
                                        body = room.lastMessageText,
                                        category = "message",
                                        tag = "chat_$rid",
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        launch {
            try {
                combine(
                    shopRepository.observePublicShopListings(),
                    shopRepository.observeMyShopListings(user.uid),
                ) { publicList, myList ->
                    val merged = LinkedHashMap<String, com.example.data.CloudShopListing>()
                    for (item in publicList) {
                        val key = item.listingId.ifBlank { item.id }
                        if (key.isNotBlank()) merged[key] = item
                    }
                    for (item in myList) {
                        val key = item.listingId.ifBlank { item.id }
                        if (key.isNotBlank()) merged[key] = item
                    }
                    merged.values.sortedByDescending { it.createdAtMs() }
                }.collect { mergedList ->
                    val json = JSONArray(mergedList.map { it.toJsonObject() }).toString()
                    latestShopListingsJson = json
                    webViewRef?.evaluateJavascript(
                        "window.__VM_SHOP_LISTINGS__ = $json; window.dispatchEvent(new CustomEvent('vm-shop-listings-updated', { detail: $json }));",
                        null
                    )
                }
            } catch (_: Exception) {
            }
        }
        launch {
            try {
                shopRepository.observeBusinessProfiles().collect { profiles ->
                    val json = JSONArray(profiles.map { it.toJsonObject() }).toString()
                    latestBusinessProfilesJson = json
                    webViewRef?.evaluateJavascript(
                        "window.__VM_BUSINESS_PROFILES__ = $json; window.dispatchEvent(new CustomEvent('vm-business-profiles-updated', { detail: $json }));",
                        null
                    )
                }
            } catch (_: Exception) {
            }
        }
        launch {
            try {
                shopRepository.observeBusinessProducts().collect { products ->
                    val json = JSONArray(products.map { it.toJsonObject() }).toString()
                    latestBusinessProductsJson = json
                    webViewRef?.evaluateJavascript(
                        "window.__VM_BUSINESS_PRODUCTS__ = $json; window.dispatchEvent(new CustomEvent('vm-business-products-updated', { detail: $json }));",
                        null
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        pendingFileCallback?.onReceiveValue(uris.toTypedArray())
        pendingFileCallback = null
    }

    BackHandler(enabled = true) {
        val fullscreen = customFullscreenView
        if (fullscreen != null) {
            customViewCallback?.onCustomViewHidden()
            customFullscreenView = null
            customViewCallback = null
            applyVideoFullscreenOrientation(activity, landscape = false)
            return@BackHandler
        }
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            activity?.finish()
        }
    }

    DisposableEffect(user.uid) {
        onDispose {
            messageObserverJobs.values.forEach { it.cancel() }
            messageObserverJobs.clear()
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            pendingPermissionRequest?.deny()
            pendingPermissionRequest = null
            customViewCallback?.onCustomViewHidden()
            customFullscreenView = null
            customViewCallback = null
            applyVideoFullscreenOrientation(activity, landscape = false)
            bridgeRef?.resetCallAudioState()
            bridgeRef?.closeAllTransfers()
            bridgeRef = null
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor(0xFF050507))
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor(0xFF050507))
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.ime))
            .testTag("vm_chat_webview_container")
    ) {
        LiveConfigBanners(
            config = liveConfig,
            dismissedAnnouncementText = dismissedAnnouncementText,
            isAdmin = isAdminUser,
            onDismissAnnouncement = { liveConfigViewModel.dismissAnnouncement(it) },
            onOpenAdminEditor = {
                liveConfigViewModel.clearPublishMessage()
                showAdminDialog = true
            },
            onOpenDeveloperConsole = {
                developerViewModel.clearUnlockError()
                developerViewModel.clearControlsMessage()
                developerViewModel.refreshStorage()
                showDeveloperSheet = true
            },
            onOpenSupportDialog = {
                showSupportDialog = true
            },
            onOpenReinstallDialog = {
                showReinstallDialog = true
            },
        )

        val blockedForMaintenance = !isAdminUser && liveConfig.maintenanceMode
        val blockedForForceUpdate = !isAdminUser && liveConfig.isForceUpdateRequired(BuildConfig.VERSION_CODE)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (blockedForMaintenance || blockedForForceUpdate) {
                DeveloperBlockingGateScreen(
                    isMaintenance = blockedForMaintenance,
                    liveConfig = liveConfig,
                )
            } else if (mountWebView) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("vm_chat_webview"),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor("#050507".toColorInt())

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                        }

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = false
                            allowContentAccess = true
                            mediaPlaybackRequiresUserGesture = false
                            cacheMode = WebSettings.LOAD_DEFAULT
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            setSupportZoom(false)
                            builtInZoomControls = false
                            displayZoomControls = false
                            userAgentString = userAgentString.replace("; wv", "")
                        }

                        if (activity != null) {
                            val bridge = VmChatAndroidBridge(
                                activity = activity,
                                credentialManager = credentialManager,
                                authScope = authScope,
                                userJsonProvider = { latestUserJson },
                                idTokenProvider = { latestIdToken },
                                liveConfigJsonProvider = { latestLiveConfigJson },
                                directoryUsersJsonProvider = { latestDirectoryUsersJson },
                                cloudChatsJsonProvider = { latestCloudChatsJson },
                                cloudMessagesJsonProvider = { chatId ->
                                    latestCloudMessagesByChat[chatId.trim()] ?: "[]"
                                },
                                onRefreshDirectoryUsers = {
                                    try {
                                        runBlocking(Dispatchers.IO) {
                                            withTimeout(10_000L) {
                                                val list = socialRepository.fetchDirectoryUsersOnce().getOrElse { emptyList() }
                                                val json = JSONArray(list.map { it.toJsonObject() }).toString()
                                                latestDirectoryUsersJson = json
                                                activity.runOnUiThread {
                                                    webViewRef?.evaluateJavascript(
                                                        "window.__VM_DIRECTORY_USERS__ = $json; window.dispatchEvent(new CustomEvent('vm-directory-users-updated', { detail: $json }));",
                                                        null
                                                    )
                                                }
                                                json
                                            }
                                        }
                                    } catch (_: Exception) {
                                        latestDirectoryUsersJson
                                    }
                                },
                                onSyncDirectoryProfile = { rawJson ->
                                    authScope.launch(Dispatchers.IO) {
                                        try {
                                            val obj = JSONObject(rawJson)
                                            userProfileRepository.syncDirectoryProfile(
                                                displayName = obj.optString("displayName", ""),
                                                username = obj.optString("username", ""),
                                                about = obj.optString("about", ""),
                                                avatarColor = obj.optString("avatarColor", ""),
                                                photoUrl = obj.optString("photoData", obj.optString("photoUrl", "")),
                                            )
                                        } catch (_: Exception) {
                                        }
                                    }
                                },
                                onCreateDirectChat = { peerUid, peerName, peerColor ->
                                    try {
                                        runBlocking(Dispatchers.IO) {
                                            withTimeout(12_000L) {
                                                val result = socialRepository.createOrGetDirectChat(peerUid, peerName, peerColor)
                                                result.fold(
                                                    onSuccess = { room ->
                                                        JSONObject()
                                                            .put("ok", true)
                                                            .put("chat", room.toJsonObject())
                                                            .put("chatId", room.chatId.ifBlank { room.id })
                                                            .toString()
                                                    },
                                                    onFailure = { err ->
                                                        JSONObject()
                                                            .put("ok", false)
                                                            .put("error", err.localizedMessage ?: "Could not start chat")
                                                            .toString()
                                                    }
                                                )
                                            }
                                        }
                                    } catch (e: Exception) {
                                        JSONObject()
                                            .put("ok", false)
                                            .put("error", e.localizedMessage ?: "Could not start chat")
                                            .toString()
                                    }
                                },
                                onCreateGroupChat = { rawJson ->
                                    try {
                                        runBlocking(Dispatchers.IO) {
                                            withTimeout(12_000L) {
                                                val obj = JSONObject(rawJson)
                                                val membersArr = obj.optJSONArray("memberIds") ?: JSONArray()
                                                val memberIds = List(membersArr.length()) { idx ->
                                                    membersArr.optString(idx, "")
                                                }
                                                val result = socialRepository.createGroupChat(
                                                    type = obj.optString("type", "group"),
                                                    title = obj.optString("title", ""),
                                                    description = obj.optString("description", ""),
                                                    avatarColor = obj.optString("avatarColor", ""),
                                                    memberIds = memberIds,
                                                )
                                                result.fold(
                                                    onSuccess = { room ->
                                                        JSONObject()
                                                            .put("ok", true)
                                                            .put("chat", room.toJsonObject())
                                                            .put("chatId", room.chatId.ifBlank { room.id })
                                                            .toString()
                                                    },
                                                    onFailure = { err ->
                                                        JSONObject()
                                                            .put("ok", false)
                                                            .put("error", err.localizedMessage ?: "Could not create group")
                                                            .toString()
                                                    }
                                                )
                                            }
                                        }
                                    } catch (e: Exception) {
                                        JSONObject()
                                            .put("ok", false)
                                            .put("error", e.localizedMessage ?: "Could not create group")
                                            .toString()
                                    }
                                },
                                onSubscribeChatMessages = { rawChatId ->
                                    ensureChatMessageSubscription(rawChatId)
                                },
                                onUnsubscribeChatMessages = { rawChatId ->
                                    val cleanId = rawChatId.trim()
                                    if (cleanId.isNotEmpty() && !warmSubscribedChatIds.contains(cleanId)) {
                                        messageObserverJobs.remove(cleanId)?.cancel()
                                    }
                                },
                                onSendChatMessage = { chatId, type, body, mediaUrl, viewOnce, previewText ->
                                    try {
                                        runBlocking(Dispatchers.IO) {
                                            withTimeout(12_000L) {
                                                val result = socialRepository.sendMessage(
                                                    chatId = chatId,
                                                    type = type,
                                                    body = body,
                                                    mediaUrl = mediaUrl,
                                                    viewOnce = viewOnce,
                                                    previewText = previewText,
                                                )
                                                result.fold(
                                                    onSuccess = { msg ->
                                                        JSONObject()
                                                            .put("ok", true)
                                                            .put("message", msg.toJsonObject())
                                                            .toString()
                                                    },
                                                    onFailure = { err ->
                                                        JSONObject()
                                                            .put("ok", false)
                                                            .put("error", err.localizedMessage ?: "Failed to send message")
                                                            .toString()
                                                    }
                                                )
                                            }
                                        }
                                    } catch (e: Exception) {
                                        JSONObject()
                                            .put("ok", false)
                                            .put("error", e.localizedMessage ?: "Failed to send message")
                                            .toString()
                                    }
                                },
                                onSendChatMessageAsync = { requestId, chatId, type, body, mediaUrl, viewOnce, previewText ->
                                    authScope.launch(Dispatchers.IO) {
                                        val cleanChatId = chatId.trim()
                                        var sentMessageJson: JSONObject? = null
                                        val payloadJson = try {
                                            withTimeout(12_000L) {
                                                val result = socialRepository.sendMessage(
                                                    chatId = cleanChatId,
                                                    type = type,
                                                    body = body,
                                                    mediaUrl = mediaUrl,
                                                    viewOnce = viewOnce,
                                                    previewText = previewText,
                                                )
                                                result.fold(
                                                    onSuccess = { msg ->
                                                        val msgJson = msg.toJsonObject()
                                                        sentMessageJson = msgJson
                                                        JSONObject()
                                                            .put("requestId", requestId)
                                                            .put("reqId", requestId)
                                                            .put("ok", true)
                                                            .put("message", msgJson)
                                                            .toString()
                                                    },
                                                    onFailure = { err ->
                                                        JSONObject()
                                                            .put("requestId", requestId)
                                                            .put("reqId", requestId)
                                                            .put("ok", false)
                                                            .put("error", err.localizedMessage ?: "Failed to send message")
                                                            .toString()
                                                    }
                                                )
                                            }
                                        } catch (e: Exception) {
                                            JSONObject()
                                                .put("requestId", requestId)
                                                .put("reqId", requestId)
                                                .put("ok", false)
                                                .put("error", e.localizedMessage ?: "Failed to send message")
                                                .toString()
                                        }
                                        val extraUpdateScript = sentMessageJson?.let { msgJson ->
                                            val currentArr = try {
                                                JSONArray(latestCloudMessagesByChat[cleanChatId] ?: "[]")
                                            } catch (_: Exception) {
                                                JSONArray()
                                            }
                                            val newId = msgJson.optString("id", "")
                                            var exists = false
                                            for (idx in 0 until currentArr.length()) {
                                                if (currentArr.optJSONObject(idx)?.optString("id") == newId) {
                                                    exists = true
                                                    break
                                                }
                                            }
                                            if (!exists && cleanChatId.isNotEmpty()) {
                                                currentArr.put(msgJson)
                                                val updatedJson = currentArr.toString()
                                                latestCloudMessagesByChat[cleanChatId] = updatedJson
                                                val quotedId = JSONObject.quote(cleanChatId)
                                                "window.__VM_CLOUD_MESSAGES__ = window.__VM_CLOUD_MESSAGES__ || {}; window.__VM_CLOUD_MESSAGES__[$quotedId] = $updatedJson; window.dispatchEvent(new CustomEvent('vm-cloud-messages-updated', { detail: { chatId: $quotedId, messages: $updatedJson } }));"
                                            } else {
                                                ""
                                            }
                                        }.orEmpty()
                                        activity.runOnUiThread {
                                            webViewRef?.evaluateJavascript(
                                                "window.dispatchEvent(new CustomEvent('vm-send-result', { detail: $payloadJson }));$extraUpdateScript",
                                                null
                                            )
                                        }
                                    }
                                },
                                onDeleteChatMessageForAll = { chatId, messageId ->
                                    authScope.launch(Dispatchers.IO) {
                                        socialRepository.markMessageDeletedForAll(chatId, messageId)
                                    }
                                },
                                onEditChatMessage = { chatId, messageId, bodyJson ->
                                    authScope.launch(Dispatchers.IO) {
                                        socialRepository.editMessageBody(chatId, messageId, bodyJson)
                                    }
                                },
                                onToggleChatMessageReaction = { chatId, messageId, emoji ->
                                    authScope.launch(Dispatchers.IO) {
                                        socialRepository.toggleMessageReaction(chatId, messageId, emoji)
                                    }
                                },
                                onLoadOlderChatMessagesAsync = { requestId, chatId, beforeMs, pageSize ->
                                    authScope.launch(Dispatchers.IO) {
                                        val cleanChatId = chatId.trim()
                                        val payload = socialRepository.fetchOlderMessages(
                                            chatId = cleanChatId,
                                            beforeCreatedAtMs = beforeMs,
                                            pageSize = pageSize.coerceIn(10L, 100L),
                                        ).fold(
                                            onSuccess = { olderList ->
                                                val arr = JSONArray(olderList.map { it.toJsonObject() })
                                                JSONObject()
                                                    .put("requestId", requestId)
                                                    .put("ok", true)
                                                    .put("chatId", cleanChatId)
                                                    .put("messages", arr)
                                                    .toString()
                                            },
                                            onFailure = { err ->
                                                JSONObject()
                                                    .put("requestId", requestId)
                                                    .put("ok", false)
                                                    .put("chatId", cleanChatId)
                                                    .put("error", err.localizedMessage ?: "Failed to load older messages")
                                                    .toString()
                                            }
                                        )
                                        activity.runOnUiThread {
                                            webViewRef?.evaluateJavascript(
                                                "window.dispatchEvent(new CustomEvent('vm-older-messages-result', { detail: $payload }));",
                                                null
                                            )
                                        }
                                    }
                                },
                                onSyncNotificationPrefs = { rawJson ->
                                    try {
                                        val obj = JSONObject(rawJson)
                                        val sound = obj.optBoolean("soundEnabled", true)
                                        val preview = obj.optBoolean("showPreview", true)
                                        val arr = obj.optJSONArray("mutedChatIds") ?: JSONArray()
                                        val muted = mutableSetOf<String>()
                                        for (i in 0 until arr.length()) {
                                            val cid = arr.optString(i, "").trim()
                                            if (cid.isNotEmpty()) muted.add(cid)
                                        }
                                        VmNotificationHelper.updateNotificationPrefs(sound, preview, muted)
                                    } catch (_: Exception) {
                                    }
                                },
                                onMarkChatRead = { rawChatId ->
                                    val cleanId = rawChatId.trim()
                                    if (cleanId.isNotEmpty() && readReceiptsEnabled) {
                                        authScope.launch(Dispatchers.IO) {
                                            socialRepository.markChatRead(cleanId)
                                        }
                                    }
                                },
                                onSetReadReceiptsEnabled = { enabled ->
                                    readReceiptsEnabled = enabled
                                },
                                onReportUserActivity = { screen, isOnline, isTyping, chatId, targetName, preview ->
                                    activityTracker.lastScreenName = screen.trim().ifBlank { "chats" }
                                    activityTracker.lastTargetName = targetName.trim()
                                    activityTracker.writeJob?.cancel()
                                    activityTracker.writeJob = authScope.launch(Dispatchers.IO) {
                                        delay(800L)
                                        socialRepository.reportUserActivity(
                                            screen = screen,
                                            isOnline = isOnline,
                                            isTyping = isTyping,
                                            activeChatId = chatId,
                                            activeTargetName = targetName,
                                            typingPreview = preview,
                                        )
                                    }
                                },
                                onActiveChatChanged = { chatId ->
                                    val cleanId = chatId.trim()
                                    activeOpenChatId = cleanId
                                    if (cleanId.isNotEmpty() && !cleanId.startsWith("saved_") && readReceiptsEnabled) {
                                        authScope.launch(Dispatchers.IO) {
                                            socialRepository.markChatRead(cleanId)
                                        }
                                    }
                                },
                                onOpenVideoPlayer = {
                                    activity.runOnUiThread {
                                        showVideoPlayer = true
                                    }
                                },
                                shopListingsJsonProvider = { latestShopListingsJson },
                                businessProfilesJsonProvider = { latestBusinessProfilesJson },
                                businessProductsJsonProvider = { latestBusinessProductsJson },
                                onUpsertShopListing = { listingJson ->
                                    try {
                                        runBlocking(Dispatchers.IO) {
                                            withTimeout(10_000L) {
                                                shopRepository.upsertShopListing(listingJson).fold(
                                                    onSuccess = { id ->
                                                        JSONObject().put("ok", true).put("id", id).toString()
                                                    },
                                                    onFailure = { err ->
                                                        JSONObject().put("ok", false).put("error", err.localizedMessage ?: "Failed to save product").toString()
                                                    }
                                                )
                                            }
                                        }
                                    } catch (e: Exception) {
                                        JSONObject().put("ok", false).put("error", e.localizedMessage ?: "Failed to save product").toString()
                                    }
                                },
                                onUpdateShopListingStatus = { listingId, status ->
                                    authScope.launch(Dispatchers.IO) {
                                        shopRepository.updateShopListingStatus(listingId, status)
                                    }
                                },
                                onDeleteShopListing = { listingId ->
                                    authScope.launch(Dispatchers.IO) {
                                        shopRepository.deleteShopListing(listingId)
                                    }
                                },
                                onIncrementShopListingCounter = { listingId, field, delta, autoHide ->
                                    authScope.launch(Dispatchers.IO) {
                                        shopRepository.incrementShopListingCounter(listingId, field, delta, autoHide)
                                    }
                                },
                                onUpsertBusinessProfile = { profileJson ->
                                    try {
                                        runBlocking(Dispatchers.IO) {
                                            withTimeout(10_000L) {
                                                shopRepository.upsertBusinessProfile(profileJson).fold(
                                                    onSuccess = {
                                                        JSONObject().put("ok", true).toString()
                                                    },
                                                    onFailure = { err ->
                                                        JSONObject().put("ok", false).put("error", err.localizedMessage ?: "Failed to save business profile").toString()
                                                    }
                                                )
                                            }
                                        }
                                    } catch (e: Exception) {
                                        JSONObject().put("ok", false).put("error", e.localizedMessage ?: "Failed to save business profile").toString()
                                    }
                                },
                                onUpsertBusinessProduct = { productJson ->
                                    try {
                                        runBlocking(Dispatchers.IO) {
                                            withTimeout(10_000L) {
                                                shopRepository.upsertBusinessProduct(productJson).fold(
                                                    onSuccess = { id ->
                                                        JSONObject().put("ok", true).put("id", id).toString()
                                                    },
                                                    onFailure = { err ->
                                                        JSONObject().put("ok", false).put("error", err.localizedMessage ?: "Failed to save product").toString()
                                                    }
                                                )
                                            }
                                        }
                                    } catch (e: Exception) {
                                        JSONObject().put("ok", false).put("error", e.localizedMessage ?: "Failed to save product").toString()
                                    }
                                },
                                onDeleteBusinessProduct = { productId ->
                                    authScope.launch(Dispatchers.IO) {
                                        shopRepository.deleteBusinessProduct(productId)
                                    }
                                },
                            )
                            bridgeRef = bridge
                            addJavascriptInterface(bridge, "AndroidBridge")
                        }

                    setDownloadListener(DownloadListener { url, _, _, _, _ ->
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            try {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                            } catch (_: Exception) {
                            }
                        }
                    })

                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            val uri = request?.url ?: return null
                            if (uri.scheme == "https" && uri.host == "appassets.androidplatform.net") {
                                if (uri.path == PROXY_PATH) {
                                    return handleCorsProxyRequest(request)
                                }
                                if (uri.path?.startsWith(CACHE_PATH_PREFIX) == true) {
                                    return handleAppCacheRequest(ctx, request)
                                }
                                val rawPath = (uri.path ?: "/VM-Chat.html").trimStart('/')
                                val assetRelPath = if (rawPath.isBlank()) "VM-Chat.html" else rawPath
                                val fullAssetPath = "www/$assetRelPath"
                                val stream = try {
                                    ctx.assets.open(fullAssetPath)
                                } catch (_: Exception) {
                                    if (!assetRelPath.contains('.')) {
                                        try {
                                            ctx.assets.open("www/VM-Chat.html")
                                        } catch (_: Exception) {
                                            null
                                        }
                                    } else {
                                        null
                                    }
                                }
                                if (stream != null) {
                                    val resolvedName = if (assetRelPath.contains('.')) assetRelPath else "VM-Chat.html"
                                    val mime = guessMimeType(resolvedName)
                                    val isMediaAsset = resolvedName.endsWith(".mp4", true) ||
                                        resolvedName.endsWith(".webm", true) ||
                                        resolvedName.endsWith(".mov", true) ||
                                        resolvedName.endsWith(".mp3", true) ||
                                        resolvedName.endsWith(".m4a", true)
                                    val cacheHeader = if (resolvedName.endsWith(".jpg", true) ||
                                        resolvedName.endsWith(".png", true) ||
                                        resolvedName.endsWith(".svg", true) ||
                                        isMediaAsset
                                    ) {
                                        "public, max-age=604800"
                                    } else {
                                        "no-cache"
                                    }
                                    if (isMediaAsset) {
                                        val bytes = stream.use { it.readBytes() }
                                        val totalLen = bytes.size
                                        val rangeHeader = request.requestHeaders?.entries
                                            ?.firstOrNull { it.key.equals("Range", ignoreCase = true) }
                                            ?.value
                                        if (rangeHeader != null && rangeHeader.startsWith("bytes=") && totalLen > 0) {
                                            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
                                            val dash = spec.indexOf('-')
                                            if (dash >= 0) {
                                                val startPart = spec.substring(0, dash).trim()
                                                val endPart = spec.substring(dash + 1).trim()
                                                val start = startPart.toIntOrNull()?.coerceIn(0, totalLen - 1) ?: 0
                                                val end = endPart.toIntOrNull()?.coerceIn(start, totalLen - 1) ?: (totalLen - 1)
                                                val chunkLen = end - start + 1
                                                val headers = mapOf(
                                                    "Access-Control-Allow-Origin" to "*",
                                                    "Accept-Ranges" to "bytes",
                                                    "Content-Range" to "bytes $start-$end/$totalLen",
                                                    "Content-Length" to chunkLen.toString(),
                                                    "Cache-Control" to cacheHeader
                                                )
                                                return WebResourceResponse(
                                                    mime,
                                                    null,
                                                    206,
                                                    "Partial Content",
                                                    headers,
                                                    ByteArrayInputStream(bytes, start, chunkLen)
                                                )
                                            }
                                        }
                                        val headers = mapOf(
                                            "Access-Control-Allow-Origin" to "*",
                                            "Accept-Ranges" to "bytes",
                                            "Content-Length" to totalLen.toString(),
                                            "Cache-Control" to cacheHeader
                                        )
                                        return WebResourceResponse(
                                            mime,
                                            null,
                                            200,
                                            "OK",
                                            headers,
                                            ByteArrayInputStream(bytes)
                                        )
                                    }
                                    val headers = mapOf(
                                        "Access-Control-Allow-Origin" to "*",
                                        "Cache-Control" to cacheHeader
                                    )
                                    return WebResourceResponse(
                                        mime,
                                        "UTF-8",
                                        200,
                                        "OK",
                                        headers,
                                        stream
                                    )
                                }
                                return WebResourceResponse(
                                    "text/plain",
                                    "UTF-8",
                                    404,
                                    "Not Found",
                                    emptyMap(),
                                    ByteArrayInputStream(ByteArray(0))
                                )
                            }
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val uri = request?.url ?: return false
                            val host = uri.host ?: ""
                            val scheme = uri.scheme ?: ""

                            if (host == "appassets.androidplatform.net") {
                                return false
                            }

                            if (!request.isForMainFrame) {
                                return false
                            }

                            if (scheme == "tel" || scheme == "mailto" || scheme == "sms" || scheme == "http" || scheme == "https") {
                                try {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                } catch (_: Exception) {
                                }
                                return true
                            }
                            return false
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            isWebViewLoaded = true
                            webViewLoadProgress = 100
                            val cachedMsgsInit = buildString {
                                append("window.__VM_CLOUD_MESSAGES__ = window.__VM_CLOUD_MESSAGES__ || {};")
                                for ((cid, mjson) in latestCloudMessagesByChat) {
                                    val qid = JSONObject.quote(cid)
                                    append("window.__VM_CLOUD_MESSAGES__[$qid] = $mjson;")
                                }
                            }
                            view?.evaluateJavascript(
                                "$cachedMsgsInit window.__VM_NATIVE_FIREBASE_USER__ = $latestUserJson; window.__VM_LIVE_CONFIG__ = $latestLiveConfigJson; window.__VM_DIRECTORY_USERS__ = $latestDirectoryUsersJson; window.__VM_CLOUD_CHATS__ = $latestCloudChatsJson; window.__VM_SHOP_LISTINGS__ = $latestShopListingsJson; window.__VM_BUSINESS_PROFILES__ = $latestBusinessProfilesJson; window.__VM_BUSINESS_PRODUCTS__ = $latestBusinessProductsJson; window.__VM_BG_MUSIC_STATE__ = $latestBgMusicStateJson; window.dispatchEvent(new Event('vm-native-auth-changed')); window.dispatchEvent(new CustomEvent('vm-live-config-updated', { detail: $latestLiveConfigJson })); window.dispatchEvent(new CustomEvent('vm-directory-users-updated', { detail: $latestDirectoryUsersJson })); window.dispatchEvent(new CustomEvent('vm-cloud-chats-updated', { detail: $latestCloudChatsJson })); window.dispatchEvent(new CustomEvent('vm-shop-listings-updated', { detail: $latestShopListingsJson })); window.dispatchEvent(new CustomEvent('vm-business-profiles-updated', { detail: $latestBusinessProfilesJson })); window.dispatchEvent(new CustomEvent('vm-business-products-updated', { detail: $latestBusinessProductsJson })); window.dispatchEvent(new CustomEvent('vm-music-state', { detail: $latestBgMusicStateJson }));",
                                null
                            )
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?,
                        ): Boolean {
                            if (view != null && view === webViewRef) {
                                view.post {
                                    if (webViewRef === view) {
                                        view.loadUrl(START_URL)
                                    }
                                }
                                return true
                            }
                            return super.onRenderProcessGone(view, detail)
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            super.onProgressChanged(view, newProgress)
                            webViewLoadProgress = newProgress.coerceIn(0, 100)
                            if (newProgress >= 95) {
                                isWebViewLoaded = true
                            }
                        }

                        override fun onPermissionRequest(request: PermissionRequest?) {
                            if (request == null) return
                            val origin = request.origin
                            val isTrustedOrigin = origin == null ||
                                (origin.scheme == "https" && origin.host == "appassets.androidplatform.net")
                            if (!isTrustedOrigin) {
                                request.deny()
                                return
                            }

                            val supportedResources = request.resources.filter {
                                it == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                                    it == PermissionRequest.RESOURCE_VIDEO_CAPTURE
                            }
                            if (supportedResources.isEmpty()) {
                                request.deny()
                                return
                            }

                            val neededAndroidPermissions = mutableListOf<String>()
                            if (supportedResources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE) &&
                                ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                            ) {
                                neededAndroidPermissions.add(Manifest.permission.RECORD_AUDIO)
                            }
                            if (supportedResources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE) &&
                                ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                            ) {
                                neededAndroidPermissions.add(Manifest.permission.CAMERA)
                            }

                            val runOnMain: (() -> Unit) -> Unit = { action ->
                                if (activity != null) activity.runOnUiThread(action) else post(action)
                            }

                            runOnMain {
                                if (neededAndroidPermissions.isEmpty()) {
                                    request.grant(supportedResources.toTypedArray())
                                } else {
                                    pendingPermissionRequest?.deny()
                                    pendingPermissionRequest = request
                                    mediaPermissionLauncher.launch(neededAndroidPermissions.toTypedArray())
                                }
                            }
                        }

                        override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                            if (request != null && pendingPermissionRequest == request) {
                                pendingPermissionRequest = null
                            }
                        }

                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            pendingFileCallback?.onReceiveValue(null)
                            pendingFileCallback = filePathCallback
                            val acceptTypes = normalizeChooserAcceptTypes(fileChooserParams?.acceptTypes)
                            return try {
                                filePickerLauncher.launch(acceptTypes)
                                true
                            } catch (_: Exception) {
                                try {
                                    filePickerLauncher.launch(arrayOf("*/*"))
                                    true
                                } catch (_: Exception) {
                                    pendingFileCallback = null
                                    false
                                }
                            }
                        }

                        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                            if (view == null) {
                                callback?.onCustomViewHidden()
                                return
                            }
                            customViewCallback?.onCustomViewHidden()
                            customFullscreenView = view
                            customViewCallback = callback
                            applyVideoFullscreenOrientation(activity, landscape = true)
                        }

                        override fun onHideCustomView() {
                            customFullscreenView = null
                            customViewCallback = null
                            applyVideoFullscreenOrientation(activity, landscape = false)
                        }

                        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                            if (isAdminUser) {
                                developerViewModel.appendConsoleMessage(consoleMessage)
                            }
                            return super.onConsoleMessage(consoleMessage)
                        }
                    }

                    webViewRef = this
                    try {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this@apply, true)
                    } catch (_: Exception) {
                    }
                    loadUrl(START_URL)
                }
            },
            onRelease = { view ->
                view.stopLoading()
                view.onPause()
            },
        )

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isWebViewLoaded,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ComposeColor(0xFF050507))
                            .testTag("webview_loading_indicator"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 32.dp),
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = ComposeColor(0xFF142A1E),
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(44.dp),
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.loading_vm_chat),
                                color = ComposeColor.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { (webViewLoadProgress.coerceIn(10, 100) / 100f) },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = ComposeColor(0xFF142A1E),
                                modifier = Modifier
                                    .width(180.dp)
                                    .height(4.dp),
                            )
                        }
                    }
                }

            }

        LiveTickerBroadcastBar(
            config = liveConfig,
            modifier = Modifier.fillMaxWidth(),
        )
        }
    }

    customFullscreenView?.let { fullscreenView ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ComposeColor.Black)
                .testTag("vm_fullscreen_video_overlay")
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { fullscreenView },
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = {
                        val isLandscape = activity?.resources?.configuration?.orientation ==
                            Configuration.ORIENTATION_LANDSCAPE
                        applyVideoFullscreenOrientation(activity, landscape = !isLandscape)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .background(ComposeColor.Black.copy(alpha = 0.62f), CircleShape)
                        .testTag("vm_fullscreen_rotate_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ScreenRotation,
                        contentDescription = "Rotate video",
                        tint = ComposeColor.White,
                    )
                }
                IconButton(
                    onClick = {
                        customViewCallback?.onCustomViewHidden()
                        customFullscreenView = null
                        customViewCallback = null
                        applyVideoFullscreenOrientation(activity, landscape = false)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .background(ComposeColor.Black.copy(alpha = 0.62f), CircleShape)
                        .testTag("vm_fullscreen_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Exit fullscreen video",
                        tint = ComposeColor.White,
                    )
                }
            }
        }
    }
    }

    if (showAdminDialog && isAdminUser) {
        AdminLiveConfigDialog(
            initialConfig = liveConfig,
            isPublishing = isPublishingConfig,
            publishMessage = publishMessage,
            onPublish = { latestVersionCode, latestVersionName, updateUrl, announcementTitle, announcementText, airtelLiveEnabled, merchantCode, merchantNumber, serverBaseUrl ->
                liveConfigViewModel.publishConfig(
                    latestVersionCode = latestVersionCode,
                    latestVersionName = latestVersionName,
                    updateUrl = updateUrl,
                    announcementTitle = announcementTitle,
                    announcementText = announcementText,
                    airtelLiveEnabled = airtelLiveEnabled,
                    merchantCode = merchantCode,
                    merchantNumber = merchantNumber,
                    serverBaseUrl = serverBaseUrl,
                    onPublished = {
                        showAdminDialog = false
                        Toast.makeText(
                            context,
                            "Live update pushed to all connected phones.",
                            Toast.LENGTH_LONG
                        ).show()
                    },
                )
            },
            onDismiss = { showAdminDialog = false },
        )
    }

    if (showDeveloperSheet && isAdminUser) {
        if (!isDevUnlocked) {
            DeveloperPasswordDialog(
                unlockError = devUnlockError,
                lockoutSecondsRemaining = devLockoutSeconds,
                onSubmitPassword = { password ->
                    developerViewModel.submitPassword(user, password)
                },
                onDismiss = {
                    developerViewModel.clearUnlockError()
                    showDeveloperSheet = false
                },
            )
        } else {
            DeveloperConsoleDialog(
                user = user,
                liveConfig = liveConfig,
                users = devUsers,
                directoryUsers = devDirectoryUsers,
                isLoadingUsers = isLoadingDevUsers,
                usersError = devUsersError,
                selectedUserId = devSelectedUserId,
                selectedUserChats = devSelectedUserChats,
                isLoadingUserChats = isLoadingDevUserChats,
                isExportingDossier = isExportingDevDossier,
                activities = devActivities,
                moderationChats = devModerationChats,
                selectedModerationChatId = devSelectedModChatId,
                inspectedMessages = devInspectedMessages,
                isLoadingActivity = isLoadingDevActivity,
                isLoadingMessages = isLoadingDevMessages,
                activityError = devActivityError,
                probes = devProbes,
                isProbing = isProbingDev,
                storageSnapshot = devStorage,
                consoleLogs = devConsoleLogs,
                jsOutput = devJsOutput,
                isSavingControls = isSavingDevControls,
                controlsMessage = devControlsMessage,
                idToken = latestIdToken,
                onSaveControls = { maintenanceMode, maintenanceMessage, forceUpdate, callsEnabled, shopEnabled ->
                    developerViewModel.saveControls(
                        baseConfig = liveConfig,
                        maintenanceMode = maintenanceMode,
                        maintenanceMessage = maintenanceMessage,
                        forceUpdate = forceUpdate,
                        callsEnabled = callsEnabled,
                        shopEnabled = shopEnabled,
                    )
                },
                onSaveLiveTicker = { tickerVisible, tickerText, tickerFont, tickerTextColor, tickerOutline, tickerOutlineColor, tickerScroll, tickerSpeed ->
                    developerViewModel.saveLiveTicker(
                        baseConfig = liveConfig,
                        tickerVisible = tickerVisible,
                        tickerText = tickerText,
                        tickerFont = tickerFont,
                        tickerTextColor = tickerTextColor,
                        tickerOutline = tickerOutline,
                        tickerOutlineColor = tickerOutlineColor,
                        tickerScroll = tickerScroll,
                        tickerSpeed = tickerSpeed,
                    )
                },
                onSendUpgrade = { updateUrl, versionName, upgradeMessage, forceUpgrade ->
                    developerViewModel.sendOneTapUpgrade(
                        baseConfig = liveConfig,
                        updateUrl = updateUrl,
                        versionName = versionName,
                        upgradeMessage = upgradeMessage,
                        forceUpgrade = forceUpgrade,
                    )
                },
                onTestUpgradeUrl = { updateUrl ->
                    developerViewModel.testUpgradeUrl(updateUrl)
                },
                onClearUpgrade = {
                    developerViewModel.clearActiveUpgrade(liveConfig)
                },
                onOpenLivePush = {
                    showDeveloperSheet = false
                    liveConfigViewModel.clearPublishMessage()
                    showAdminDialog = true
                },
                onRefreshUsers = { developerViewModel.refreshUsers() },
                onRefreshActivity = { developerViewModel.refreshActivityMonitor() },
                onInspectModerationChat = { chatId -> developerViewModel.inspectModerationChat(chatId) },
                onLoadMoreMessages = { chatId -> developerViewModel.loadMoreMessagesForChat(chatId) },
                onInspectUserChats = { uid -> developerViewModel.inspectUserChats(uid) },
                onCloseUserInspector = { developerViewModel.closeUserInspector() },
                onExportUserDossier = { uid, onReady ->
                    developerViewModel.exportUserDossierReport(uid, onReady)
                },
                onRunProbes = { developerViewModel.runEndpointProbes(liveConfig.serverBaseUrl) },
                onRefreshStorage = { developerViewModel.refreshStorage() },
                onDeleteKvKey = { keyName -> developerViewModel.deleteKvKey(keyName) },
                onClearMediaCache = {
                    val removed = developerViewModel.clearMediaCache()
                    Toast.makeText(context, "Removed $removed cached media files.", Toast.LENGTH_SHORT).show()
                },
                onRunJs = { jsExpr ->
                    val wv = webViewRef
                    if (wv == null) {
                        developerViewModel.setJsOutput("WebView not active.")
                    } else {
                        wv.evaluateJavascript(jsExpr) { result ->
                            developerViewModel.setJsOutput(result ?: "null")
                        }
                    }
                },
                onClearConsoleLogs = { developerViewModel.clearConsoleLogs() },
                onReloadWebView = {
                    webViewRef?.reload()
                    Toast.makeText(context, "WebView reloading…", Toast.LENGTH_SHORT).show()
                },
                onClearWebCache = {
                    webViewRef?.clearCache(true)
                    Toast.makeText(context, "WebView cache cleared.", Toast.LENGTH_SHORT).show()
                },
                onLockAndClose = {
                    developerViewModel.lockConsole()
                    showDeveloperSheet = false
                },
                onDismiss = { showDeveloperSheet = false },
            )
        }
    }

    if (showSupportDialog) {
        SupportVmChatDialog(onDismiss = { showSupportDialog = false })
    }

    if (showVideoPlayer) {
        VmVideoPlayerDialog(onDismiss = { showVideoPlayer = false })
    }

    if (showReinstallDialog && liveConfig.hasAvailableUpdate(BuildConfig.VERSION_CODE)) {
        ReinstallVmChatUpgradeDialog(
            config = liveConfig,
            onDismiss = {
                liveConfigViewModel.dismissUpgradePrompt(liveConfig.latestVersionCode)
                showReinstallDialog = false
            },
        )
    }
}
