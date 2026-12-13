package com.example.ui.developer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.R
import com.example.data.CloudChatMessage
import com.example.data.CloudChatRoom
import com.example.data.DirectoryUser
import com.example.data.EndpointProbeResult
import com.example.data.LiveConfig
import com.example.data.StorageSnapshot
import com.example.data.UserActivityRecord
import com.example.data.UserProfile
import com.example.data.WebConsoleEntry
import com.google.firebase.auth.FirebaseUser

internal fun copyDevText(context: Context, label: String, value: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cb.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, "$label copied.", Toast.LENGTH_SHORT).show()
}

@Composable
internal fun DeveloperPasswordDialog(
    unlockError: String?,
    lockoutSecondsRemaining: Int,
    onSubmitPassword: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("developer_password_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(id = R.string.dev_password_dialog_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.dev_password_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it.take(64) },
                    label = { Text(stringResource(id = R.string.dev_password_input_label)) },
                    singleLine = true,
                    enabled = lockoutSecondsRemaining <= 0,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (lockoutSecondsRemaining <= 0 && password.isNotEmpty()) {
                                onSubmitPassword(password)
                            }
                        }
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = { showPassword = !showPassword },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("developer_password_toggle_visibility"),
                        ) {
                            Icon(
                                imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(id = R.string.dev_password_toggle_visibility),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("developer_password_input"),
                )
                if (!unlockError.isNullOrBlank()) {
                    Text(
                        text = unlockError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("developer_password_error"),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = lockoutSecondsRemaining <= 0 && password.isNotEmpty(),
                onClick = { onSubmitPassword(password) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("developer_unlock_button"),
            ) {
                Text(stringResource(id = R.string.dev_password_unlock_action))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.auth_dialog_close))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeveloperConsoleDialog(
    user: FirebaseUser?,
    liveConfig: LiveConfig,
    users: List<UserProfile>,
    directoryUsers: List<DirectoryUser> = emptyList(),
    isLoadingUsers: Boolean,
    usersError: String?,
    selectedUserId: String? = null,
    selectedUserChats: List<CloudChatRoom> = emptyList(),
    isLoadingUserChats: Boolean = false,
    isExportingDossier: Boolean = false,
    activities: List<UserActivityRecord> = emptyList(),
    moderationChats: List<CloudChatRoom> = emptyList(),
    selectedModerationChatId: String? = null,
    inspectedMessages: List<CloudChatMessage> = emptyList(),
    isLoadingActivity: Boolean = false,
    isLoadingMessages: Boolean = false,
    activityError: String? = null,
    probes: List<EndpointProbeResult>,
    isProbing: Boolean,
    storageSnapshot: StorageSnapshot,
    consoleLogs: List<WebConsoleEntry>,
    jsOutput: String,
    isSavingControls: Boolean,
    controlsMessage: String?,
    idToken: String,
    onSaveControls: (
        maintenanceMode: Boolean,
        maintenanceMessage: String,
        forceUpdate: Boolean,
        callsEnabled: Boolean,
        shopEnabled: Boolean,
    ) -> Unit,
    onSaveLiveTicker: (
        tickerVisible: Boolean,
        tickerText: String,
        tickerFont: String,
        tickerTextColor: String,
        tickerOutline: Boolean,
        tickerOutlineColor: String,
        tickerScroll: Boolean,
        tickerSpeed: Long,
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onSendUpgrade: (
        updateUrl: String,
        versionName: String,
        upgradeMessage: String,
        forceUpgrade: Boolean,
    ) -> Unit = { _, _, _, _ -> },
    onTestUpgradeUrl: (updateUrl: String) -> Unit = {},
    onClearUpgrade: () -> Unit = {},
    onOpenLivePush: () -> Unit,
    onRefreshUsers: () -> Unit,
    onRefreshActivity: () -> Unit = {},
    onInspectModerationChat: (String) -> Unit = {},
    onLoadMoreMessages: (String) -> Unit = {},
    onInspectUserChats: (String) -> Unit = {},
    onCloseUserInspector: () -> Unit = {},
    onExportUserDossier: (String, (String) -> Unit) -> Unit = { _, _ -> },
    onRunProbes: () -> Unit,
    onRefreshStorage: () -> Unit,
    onDeleteKvKey: (String) -> Unit,
    onClearMediaCache: () -> Unit,
    onRunJs: (String) -> Unit,
    onClearConsoleLogs: () -> Unit,
    onReloadWebView: () -> Unit,
    onClearWebCache: () -> Unit,
    onLockAndClose: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        stringResource(id = R.string.dev_tab_controls),
        stringResource(id = R.string.dev_tab_text),
        stringResource(id = R.string.dev_tab_activity),
        stringResource(id = R.string.dev_tab_users),
        stringResource(id = R.string.dev_tab_console),
        stringResource(id = R.string.dev_tab_system),
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .navigationBarsPadding()
                .imePadding()
                .heightIn(max = 680.dp)
                .testTag("developer_console_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            tonalElevation = 6.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Filled.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(id = R.string.dev_console_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = user?.email.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = onLockAndClose,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("developer_lock_button"),
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(id = R.string.dev_lock_action))
                        }
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(id = R.string.auth_dialog_close))
                        }
                    }
                }

                PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.testTag("dev_tab_$index"),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(14.dp)
                ) {
                    when (selectedTab) {
                        0 -> DevControlsTab(
                            liveConfig = liveConfig,
                            isSaving = isSavingControls,
                            controlsMessage = controlsMessage,
                            onSaveControls = onSaveControls,
                            onSendUpgrade = onSendUpgrade,
                            onTestUpgradeUrl = onTestUpgradeUrl,
                            onClearUpgrade = onClearUpgrade,
                            onOpenLivePush = onOpenLivePush,
                        )
                        1 -> DevTextBroadcastTab(
                            liveConfig = liveConfig,
                            isSaving = isSavingControls,
                            controlsMessage = controlsMessage,
                            onSaveLiveTicker = onSaveLiveTicker,
                        )
                        2 -> DevActivityMonitorTab(
                            users = users,
                            directoryUsers = directoryUsers,
                            activities = activities,
                            chats = moderationChats,
                            selectedChatId = selectedModerationChatId,
                            inspectedMessages = inspectedMessages,
                            isLoadingActivity = isLoadingActivity,
                            isLoadingMessages = isLoadingMessages,
                            error = activityError,
                            onRefresh = onRefreshActivity,
                            onInspectChat = onInspectModerationChat,
                            onLoadMoreMessages = onLoadMoreMessages,
                            onOpenUserDossier = { uid ->
                                onInspectUserChats(uid)
                                selectedTab = 3
                            },
                        )
                        3 -> DevUsersTab(
                            users = users,
                            directoryUsers = directoryUsers,
                            activities = activities,
                            selectedUserId = selectedUserId,
                            selectedUserChats = selectedUserChats,
                            selectedChatId = selectedModerationChatId,
                            inspectedMessages = inspectedMessages,
                            isLoading = isLoadingUsers,
                            isLoadingUserChats = isLoadingUserChats,
                            isLoadingMessages = isLoadingMessages,
                            isExportingDossier = isExportingDossier,
                            error = usersError,
                            onRefresh = onRefreshUsers,
                            onCopyUid = { uid -> copyDevText(context, "User UID", uid) },
                            onSelectUserChats = onInspectUserChats,
                            onCloseUserInspector = onCloseUserInspector,
                            onInspectChat = onInspectModerationChat,
                            onLoadMoreMessages = onLoadMoreMessages,
                            onExportDossier = onExportUserDossier,
                        )
                        4 -> DevConsoleTab(
                            consoleLogs = consoleLogs,
                            jsOutput = jsOutput,
                            idToken = idToken,
                            onRunJs = onRunJs,
                            onClearLogs = onClearConsoleLogs,
                            onCopyToken = {
                                if (idToken.isNotBlank()) copyDevText(context, "Firebase ID Token", idToken)
                                else Toast.makeText(context, "Token unavailable.", Toast.LENGTH_SHORT).show()
                            },
                            onReloadWebView = onReloadWebView,
                            onClearWebCache = onClearWebCache,
                        )
                        else -> DevSystemTab(
                            context = context,
                            user = user,
                            liveConfig = liveConfig,
                            probes = probes,
                            isProbing = isProbing,
                            storageSnapshot = storageSnapshot,
                            onRunProbes = onRunProbes,
                            onRefreshStorage = onRefreshStorage,
                            onDeleteKvKey = onDeleteKvKey,
                            onClearMediaCache = onClearMediaCache,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DeveloperBlockingGateScreen(
    isMaintenance: Boolean,
    liveConfig: LiveConfig,
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp)
            .testTag(if (isMaintenance) "maintenance_blocking_gate" else "force_update_blocking_gate"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = if (isMaintenance) Icons.Filled.Build else Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = if (isMaintenance) {
                        stringResource(id = R.string.dev_maintenance_gate_title)
                    } else {
                        stringResource(id = R.string.dev_force_update_gate_title, liveConfig.latestVersionName)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = if (isMaintenance) {
                        liveConfig.maintenanceMessage.ifBlank {
                            stringResource(id = R.string.dev_maintenance_gate_default_msg)
                        }
                    } else {
                        stringResource(id = R.string.dev_force_update_gate_msg, BuildConfig.VERSION_NAME)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (!isMaintenance && liveConfig.updateUrl.startsWith("https://")) {
                    Button(
                        onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, liveConfig.updateUrl.toUri()))
                            } catch (_: Exception) {
                                Toast.makeText(context, "Could not open update link.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(id = R.string.live_update_action))
                    }
                }
            }
        }
    }
}
