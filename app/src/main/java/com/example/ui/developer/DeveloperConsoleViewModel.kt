package com.example.ui.developer

import android.app.Application
import android.webkit.ConsoleMessage
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.BuildConfig
import com.example.R
import com.example.data.CloudChatMessage
import com.example.data.CloudChatRoom
import com.example.data.DeveloperDiagnostics
import com.example.data.DeveloperPasscodeGate
import com.example.data.DeveloperRepository
import com.example.data.DirectoryUser
import com.example.data.EndpointProbeResult
import com.example.data.LiveConfig
import com.example.data.LiveConfigRepository
import com.example.data.ModerationReportHelper
import com.example.data.StorageSnapshot
import com.example.data.UserActivityRecord
import com.example.data.UserProfile
import com.example.data.WebConsoleEntry
import com.example.data.isLiveConfigAdmin
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DeveloperConsoleViewModel(
    private val app: Application,
    private val liveConfigRepository: LiveConfigRepository,
    private val developerRepository: DeveloperRepository,
) : AndroidViewModel(app) {

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _unlockError = MutableStateFlow<String?>(null)
    val unlockError: StateFlow<String?> = _unlockError.asStateFlow()

    private val _lockoutSecondsRemaining = MutableStateFlow(0)
    val lockoutSecondsRemaining: StateFlow<Int> = _lockoutSecondsRemaining.asStateFlow()

    private var failedAttempts = 0
    private var lockoutJob: Job? = null

    private val _users = MutableStateFlow<List<UserProfile>>(emptyList())
    val users: StateFlow<List<UserProfile>> = _users.asStateFlow()

    private val _directoryUsers = MutableStateFlow<List<DirectoryUser>>(emptyList())
    val directoryUsers: StateFlow<List<DirectoryUser>> = _directoryUsers.asStateFlow()

    private val _isLoadingUsers = MutableStateFlow(false)
    val isLoadingUsers: StateFlow<Boolean> = _isLoadingUsers.asStateFlow()

    private val _usersError = MutableStateFlow<String?>(null)
    val usersError: StateFlow<String?> = _usersError.asStateFlow()

    private val _selectedUserId = MutableStateFlow<String?>(null)
    val selectedUserId: StateFlow<String?> = _selectedUserId.asStateFlow()

    private val _selectedUserChats = MutableStateFlow<List<CloudChatRoom>>(emptyList())
    val selectedUserChats: StateFlow<List<CloudChatRoom>> = _selectedUserChats.asStateFlow()

    private val _isLoadingUserChats = MutableStateFlow(false)
    val isLoadingUserChats: StateFlow<Boolean> = _isLoadingUserChats.asStateFlow()

    private val _isExportingDossier = MutableStateFlow(false)
    val isExportingDossier: StateFlow<Boolean> = _isExportingDossier.asStateFlow()

    private val _probes = MutableStateFlow<List<EndpointProbeResult>>(emptyList())
    val probes: StateFlow<List<EndpointProbeResult>> = _probes.asStateFlow()

    private val _isProbing = MutableStateFlow(false)
    val isProbing: StateFlow<Boolean> = _isProbing.asStateFlow()

    private val _storageSnapshot = MutableStateFlow(StorageSnapshot())
    val storageSnapshot: StateFlow<StorageSnapshot> = _storageSnapshot.asStateFlow()

    private val _consoleLogs = MutableStateFlow<List<WebConsoleEntry>>(emptyList())
    val consoleLogs: StateFlow<List<WebConsoleEntry>> = _consoleLogs.asStateFlow()

    private val _jsOutput = MutableStateFlow("")
    val jsOutput: StateFlow<String> = _jsOutput.asStateFlow()

    private val _isSavingControls = MutableStateFlow(false)
    val isSavingControls: StateFlow<Boolean> = _isSavingControls.asStateFlow()

    private val _controlsMessage = MutableStateFlow<String?>(null)
    val controlsMessage: StateFlow<String?> = _controlsMessage.asStateFlow()

    private val _activities = MutableStateFlow<List<UserActivityRecord>>(emptyList())
    val activities: StateFlow<List<UserActivityRecord>> = _activities.asStateFlow()

    private val _moderationChats = MutableStateFlow<List<CloudChatRoom>>(emptyList())
    val moderationChats: StateFlow<List<CloudChatRoom>> = _moderationChats.asStateFlow()

    private val _selectedModerationChatId = MutableStateFlow<String?>(null)
    val selectedModerationChatId: StateFlow<String?> = _selectedModerationChatId.asStateFlow()

    private val _inspectedMessages = MutableStateFlow<List<CloudChatMessage>>(emptyList())
    val inspectedMessages: StateFlow<List<CloudChatMessage>> = _inspectedMessages.asStateFlow()

    private val _messagesByChatId = MutableStateFlow<Map<String, List<CloudChatMessage>>>(emptyMap())
    val messagesByChatId: StateFlow<Map<String, List<CloudChatMessage>>> = _messagesByChatId.asStateFlow()

    private val _isLoadingActivity = MutableStateFlow(false)
    val isLoadingActivity: StateFlow<Boolean> = _isLoadingActivity.asStateFlow()

    private val _isLoadingMessages = MutableStateFlow(false)
    val isLoadingMessages: StateFlow<Boolean> = _isLoadingMessages.asStateFlow()

    private val _activityError = MutableStateFlow<String?>(null)
    val activityError: StateFlow<String?> = _activityError.asStateFlow()

    fun clearUnlockError() {
        _unlockError.value = null
    }

    fun clearControlsMessage() {
        _controlsMessage.value = null
    }

    fun submitPassword(user: FirebaseUser?, candidate: String): Boolean {
        if (!isLiveConfigAdmin(user)) {
            _unlockError.value = "Developer access requires verified account sign-in."
            return false
        }
        if (_lockoutSecondsRemaining.value > 0) {
            _unlockError.value = "Too many attempts. Wait ${_lockoutSecondsRemaining.value}s."
            return false
        }
        if (DeveloperPasscodeGate.canEnterDeveloperMode(user, candidate)) {
            failedAttempts = 0
            _unlockError.value = null
            _isUnlocked.value = true
            refreshStorage()
            refreshUsers()
            refreshActivityMonitor()
            return true
        }
        failedAttempts++
        if (failedAttempts >= DeveloperPasscodeGate.MAX_FAILED_ATTEMPTS) {
            failedAttempts = 0
            startLockoutCountdown()
        } else {
            val remaining = DeveloperPasscodeGate.MAX_FAILED_ATTEMPTS - failedAttempts
            _unlockError.value = "Incorrect developer password ($remaining tries left)."
        }
        return false
    }

    private fun startLockoutCountdown() {
        lockoutJob?.cancel()
        lockoutJob = viewModelScope.launch {
            var secs = (DeveloperPasscodeGate.LOCKOUT_DURATION_MS / 1000L).toInt()
            while (secs > 0) {
                _lockoutSecondsRemaining.value = secs
                _unlockError.value = "Locked for ${secs}s after repeated failed attempts."
                delay(1000L)
                secs--
            }
            _lockoutSecondsRemaining.value = 0
            _unlockError.value = null
        }
    }

    fun lockConsole() {
        _isUnlocked.value = false
        _unlockError.value = null
        _controlsMessage.value = null
        _selectedUserId.value = null
        _selectedModerationChatId.value = null
    }

    fun refreshUsers() {
        if (!_isUnlocked.value || _isLoadingUsers.value) return
        _isLoadingUsers.value = true
        _usersError.value = null
        viewModelScope.launch {
            val usersDeferred = async { developerRepository.fetchRegisteredUsers(limit = 150L) }
            val dirDeferred = async { developerRepository.fetchDirectoryUsersForModeration(limit = 150L) }
            val res = usersDeferred.await()
            val dirRes = dirDeferred.await()
            _isLoadingUsers.value = false
            res.fold(
                onSuccess = { list -> _users.value = list },
                onFailure = { err ->
                    _usersError.value = err.localizedMessage ?: "Failed to load users."
                }
            )
            dirRes.onSuccess { dirList ->
                _directoryUsers.value = dirList
            }
        }
    }

    fun refreshActivityMonitor() {
        if (!_isUnlocked.value || _isLoadingActivity.value) return
        _isLoadingActivity.value = true
        _activityError.value = null
        viewModelScope.launch {
            val usersDeferred = async { developerRepository.fetchRegisteredUsers(limit = 150L) }
            val dirDeferred = async { developerRepository.fetchDirectoryUsersForModeration(limit = 150L) }
            val activityDeferred = async { developerRepository.fetchUserActivities(limit = 150L) }
            val chatsDeferred = async { developerRepository.fetchAllChatsForModeration(limit = 150L) }

            val usersRes = usersDeferred.await()
            val dirRes = dirDeferred.await()
            val activityRes = activityDeferred.await()
            val chatsRes = chatsDeferred.await()

            usersRes.onSuccess { list ->
                if (list.isNotEmpty()) _users.value = list
            }
            dirRes.onSuccess { list ->
                if (list.isNotEmpty()) _directoryUsers.value = list
            }
            val errors = mutableListOf<String>()
            activityRes.fold(
                onSuccess = { list -> _activities.value = list },
                onFailure = { err -> errors.add(err.localizedMessage ?: "Failed to load user activity.") }
            )
            chatsRes.fold(
                onSuccess = { rooms -> _moderationChats.value = rooms },
                onFailure = { err -> errors.add(err.localizedMessage ?: "Failed to load chats.") }
            )
            _activityError.value = errors.firstOrNull()
            _isLoadingActivity.value = false
        }
    }

    fun inspectModerationChat(chatId: String, forceReload: Boolean = false, limit: Long = 200L) {
        if (!_isUnlocked.value) return
        val cleanId = chatId.trim()
        if (cleanId.isBlank()) return
        if (!forceReload && _selectedModerationChatId.value == cleanId) {
            _selectedModerationChatId.value = null
            _inspectedMessages.value = emptyList()
            return
        }
        _selectedModerationChatId.value = cleanId
        val cached = if (!forceReload) _messagesByChatId.value[cleanId] else null
        if (cached != null) {
            _inspectedMessages.value = cached
        } else {
            _inspectedMessages.value = emptyList()
        }
        _isLoadingMessages.value = true
        viewModelScope.launch {
            val res = developerRepository.fetchChatMessagesForModeration(cleanId, limit = limit)
            _isLoadingMessages.value = false
            res.fold(
                onSuccess = { msgs ->
                    _inspectedMessages.value = msgs
                    _messagesByChatId.value = _messagesByChatId.value + (cleanId to msgs)
                },
                onFailure = { err ->
                    _activityError.value = err.localizedMessage ?: "Failed to inspect messages."
                }
            )
        }
    }

    fun loadMoreMessagesForChat(chatId: String) {
        inspectModerationChat(chatId = chatId, forceReload = true, limit = 500L)
    }

    fun inspectUserChats(targetUserId: String?) {
        if (!_isUnlocked.value) return
        val cleanUid = targetUserId?.trim().orEmpty()
        if (cleanUid.isEmpty() || _selectedUserId.value == cleanUid) {
            _selectedUserId.value = null
            _selectedUserChats.value = emptyList()
            return
        }
        _selectedUserId.value = cleanUid
        val preMatched = _moderationChats.value.filter { it.memberIds.contains(cleanUid) }
        _selectedUserChats.value = preMatched
        _isLoadingUserChats.value = true
        viewModelScope.launch {
            val res = developerRepository.fetchUserChatsForModeration(cleanUid, limit = 150L)
            _isLoadingUserChats.value = false
            res.fold(
                onSuccess = { rooms ->
                    val merged = (rooms + preMatched)
                        .distinctBy { it.chatId.ifBlank { it.id } }
                        .sortedByDescending { it.sortTimestampMs() }
                    _selectedUserChats.value = merged
                },
                onFailure = { err ->
                    _usersError.value = err.localizedMessage ?: "Failed to load user chats."
                }
            )
        }
    }

    fun closeUserInspector() {
        _selectedUserId.value = null
        _selectedUserChats.value = emptyList()
    }

    fun exportUserDossierReport(targetUserId: String, onReady: (String) -> Unit) {
        if (!_isUnlocked.value || _isExportingDossier.value) return
        val cleanUid = targetUserId.trim()
        if (cleanUid.isEmpty()) return
        _isExportingDossier.value = true
        viewModelScope.launch {
            try {
                val chatsRes = developerRepository.fetchUserChatsForModeration(cleanUid, limit = 150L)
                val rooms = chatsRes.getOrElse { _selectedUserChats.value }
                    .ifEmpty { _moderationChats.value.filter { it.memberIds.contains(cleanUid) } }
                val updatedMap = _messagesByChatId.value.toMutableMap()
                val chatsToFetch = rooms.take(20)
                val fetchedPairs = chatsToFetch.map { room ->
                    val rid = room.chatId.ifBlank { room.id }
                    async {
                        val existing = updatedMap[rid]
                        if (existing != null && existing.isNotEmpty()) {
                            rid to existing
                        } else {
                            val msgs = developerRepository.fetchChatMessagesForModeration(rid, limit = 150L)
                                .getOrElse { emptyList() }
                            rid to msgs
                        }
                    }
                }.awaitAll()
                fetchedPairs.forEach { (rid, msgs) ->
                    if (rid.isNotBlank()) updatedMap[rid] = msgs
                }
                _messagesByChatId.value = updatedMap

                val usersById = _users.value.associateBy { it.userId.ifBlank { it.id }.trim() }
                val dirById = _directoryUsers.value.associateBy { it.userId.ifBlank { it.id }.trim() }
                val actById = _activities.value.associateBy { it.userId.ifBlank { it.id }.trim() }
                val partners = ModerationReportHelper.buildUserPartners(
                    targetUserId = cleanUid,
                    chats = rooms,
                    usersById = usersById,
                    directoryById = dirById,
                    activitiesById = actById,
                )
                val report = ModerationReportHelper.formatUserDossierForExport(
                    targetUserId = cleanUid,
                    userProfile = usersById[cleanUid],
                    directoryUser = dirById[cleanUid],
                    partners = partners,
                    messagesByChatId = updatedMap,
                    usersById = usersById,
                    directoryById = dirById,
                )
                onReady(report)
            } finally {
                _isExportingDossier.value = false
            }
        }
    }

    fun runEndpointProbes(serverBaseUrl: String) {
        if (!_isUnlocked.value || _isProbing.value) return
        _isProbing.value = true
        viewModelScope.launch {
            val serverProbe = DeveloperDiagnostics.probeEndpoint("VM Chat Server", serverBaseUrl)
            val airtelProbe = DeveloperDiagnostics.probeEndpoint("Airtel Money UG API", BuildConfig.AIRTEL_BASE_URL)
            _probes.value = listOf(serverProbe, airtelProbe)
            _isProbing.value = false
        }
    }

    fun refreshStorage() {
        viewModelScope.launch(Dispatchers.IO) {
            _storageSnapshot.value = DeveloperDiagnostics.inspectLocalStorage(app)
        }
    }

    fun deleteKvKey(keyName: String) {
        if (!_isUnlocked.value) return
        DeveloperDiagnostics.deleteDeviceKvEntry(app, keyName)
        refreshStorage()
    }

    fun clearMediaCache(): Int {
        if (!_isUnlocked.value) return 0
        val count = DeveloperDiagnostics.clearAppCacheStorage(app)
        refreshStorage()
        return count
    }

    fun appendConsoleMessage(msg: ConsoleMessage?) {
        if (msg == null) return
        val entry = WebConsoleEntry(
            timestampMs = System.currentTimeMillis(),
            level = msg.messageLevel()?.name ?: "LOG",
            lineNumber = msg.lineNumber(),
            sourceId = msg.sourceId().orEmpty().substringAfterLast('/'),
            message = msg.message().orEmpty(),
        )
        val updated = (_consoleLogs.value + entry).takeLast(80)
        _consoleLogs.value = updated
    }

    fun clearConsoleLogs() {
        _consoleLogs.value = emptyList()
    }

    fun setJsOutput(output: String) {
        _jsOutput.value = output
    }

    fun saveControls(
        baseConfig: LiveConfig,
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        forceUpdate: Boolean,
        callsEnabled: Boolean,
        shopEnabled: Boolean,
    ) {
        if (!_isUnlocked.value || _isSavingControls.value) return
        _isSavingControls.value = true
        _controlsMessage.value = null
        viewModelScope.launch {
            val result = liveConfigRepository.publishDeveloperControls(
                baseConfig = baseConfig,
                maintenanceMode = maintenanceMode,
                maintenanceMessage = maintenanceMessage,
                forceUpdate = forceUpdate,
                callsEnabled = callsEnabled,
                shopEnabled = shopEnabled,
            )
            _isSavingControls.value = false
            result.fold(
                onSuccess = {
                    _controlsMessage.value = "Developer controls saved live to all devices."
                },
                onFailure = { err ->
                    _controlsMessage.value = err.localizedMessage ?: "Failed to save developer controls."
                }
            )
        }
    }

    fun saveLiveTicker(
        baseConfig: LiveConfig,
        tickerVisible: Boolean,
        tickerText: String,
        tickerFont: String,
        tickerTextColor: String,
        tickerOutline: Boolean,
        tickerOutlineColor: String,
        tickerScroll: Boolean,
        tickerSpeed: Long,
    ) {
        if (!_isUnlocked.value || _isSavingControls.value) return
        _isSavingControls.value = true
        _controlsMessage.value = null
        viewModelScope.launch {
            val result = liveConfigRepository.publishLiveTicker(
                baseConfig = baseConfig,
                tickerVisible = tickerVisible,
                tickerText = tickerText,
                tickerFont = tickerFont,
                tickerTextColor = tickerTextColor,
                tickerOutline = tickerOutline,
                tickerOutlineColor = tickerOutlineColor,
                tickerScroll = tickerScroll,
                tickerSpeed = tickerSpeed,
            )
            _isSavingControls.value = false
            result.fold(
                onSuccess = {
                    _controlsMessage.value = if (tickerVisible && tickerText.isNotBlank()) {
                        "Live text broadcast saved to all VM Chat users."
                    } else {
                        "Live text ticker updated across all devices."
                    }
                },
                onFailure = { err ->
                    _controlsMessage.value = err.localizedMessage ?: "Failed to save live ticker text."
                }
            )
        }
    }

    fun testUpgradeUrl(updateUrl: String) {
        if (!_isUnlocked.value || _isSavingControls.value) return
        _isSavingControls.value = true
        _controlsMessage.value = null
        viewModelScope.launch {
            val probe = DeveloperDiagnostics.verifyUpgradeDownloadUrl(updateUrl)
            _isSavingControls.value = false
            _controlsMessage.value = if (probe.ok) {
                "Link OK: ${probe.detail}"
            } else {
                "Link check failed: ${probe.detail}"
            }
        }
    }

    fun clearActiveUpgrade(baseConfig: LiveConfig) {
        if (!_isUnlocked.value || _isSavingControls.value) return
        _isSavingControls.value = true
        _controlsMessage.value = null
        viewModelScope.launch {
            val result = liveConfigRepository.clearActiveUpgrade(baseConfig)
            _isSavingControls.value = false
            result.fold(
                onSuccess = {
                    _controlsMessage.value = "Cleared active upgrade prompt from all devices."
                },
                onFailure = { err ->
                    _controlsMessage.value = err.localizedMessage ?: "Failed to clear upgrade prompt."
                }
            )
        }
    }

    fun sendOneTapUpgrade(
        baseConfig: LiveConfig,
        updateUrl: String,
        versionName: String,
        upgradeMessage: String,
        forceUpgrade: Boolean,
    ) {
        if (!_isUnlocked.value || _isSavingControls.value) return
        _isSavingControls.value = true
        _controlsMessage.value = null
        viewModelScope.launch {
            val result = liveConfigRepository.sendOneTapUpgrade(
                baseConfig = baseConfig,
                updateUrl = updateUrl,
                versionName = versionName,
                upgradeMessage = upgradeMessage,
                forceUpgrade = forceUpgrade,
            )
            _isSavingControls.value = false
            result.fold(
                onSuccess = { updated ->
                    _controlsMessage.value =
                        "Upgrade v${updated.latestVersionName} sent! Other users now receive Reinstall VM Chat."
                },
                onFailure = { err ->
                    _controlsMessage.value = err.localizedMessage ?: "Failed to send upgrade."
                }
            )
        }
    }

    companion object {
        fun factory(currentUserId: String) = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                DeveloperConsoleViewModel(
                    app = app,
                    liveConfigRepository = LiveConfigRepository(app, db),
                    developerRepository = DeveloperRepository(db),
                )
            }
        }
    }
}
