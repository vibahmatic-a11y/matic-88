package com.example.ui.developer

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import com.example.ui.theme.ContentCopy
import com.example.ui.theme.ContentPaste
import com.example.ui.theme.DeleteOutline
import com.example.ui.theme.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.CloudChatMessage
import com.example.data.CloudChatRoom
import com.example.data.DeveloperDiagnostics
import com.example.data.DirectoryUser
import com.example.data.EndpointProbeResult
import com.example.data.LiveConfig
import com.example.data.ModerationReportHelper
import com.example.data.StorageSnapshot
import com.example.data.UserActivityRecord
import com.example.data.UserProfile
import com.example.data.WebConsoleEntry
import com.google.firebase.auth.FirebaseUser
import java.text.DateFormat
import java.util.Date

@Composable
internal fun DevControlsTab(
    liveConfig: LiveConfig,
    isSaving: Boolean,
    controlsMessage: String?,
    onSaveControls: (Boolean, String, Boolean, Boolean, Boolean) -> Unit,
    onSendUpgrade: (updateUrl: String, versionName: String, upgradeMessage: String, forceUpgrade: Boolean) -> Unit = { _, _, _, _ -> },
    onTestUpgradeUrl: (updateUrl: String) -> Unit = {},
    onClearUpgrade: () -> Unit = {},
    onOpenLivePush: () -> Unit,
) {
    val context = LocalContext.current
    var maintMode by remember(liveConfig) { mutableStateOf(liveConfig.maintenanceMode) }
    var maintMsg by remember(liveConfig) { mutableStateOf(liveConfig.maintenanceMessage) }
    var forceUpdate by remember(liveConfig) { mutableStateOf(liveConfig.forceUpdate) }
    var callsEnabled by remember(liveConfig) { mutableStateOf(liveConfig.callsEnabled) }
    var shopEnabled by remember(liveConfig) { mutableStateOf(liveConfig.shopEnabled) }

    val isBrokenRenderPlaceholder = remember(liveConfig.updateUrl, liveConfig.serverBaseUrl) {
        val u = liveConfig.updateUrl.trim().lowercase()
        u == "${liveConfig.serverBaseUrl.trimEnd('/').lowercase()}/vmchat.apk" ||
            u == "https://vm-chat-sever.onrender.com/vmchat.apk"
    }
    val defaultUpgradeUrl = remember(liveConfig.updateUrl, isBrokenRenderPlaceholder) {
        liveConfig.updateUrl.takeIf { it.startsWith("https://") && !isBrokenRenderPlaceholder }
            ?: DeveloperDiagnostics.DEFAULT_GITHUB_RELEASE_APK_URL
    }
    var upgradeUrl by remember(liveConfig.updateUrl) { mutableStateOf(defaultUpgradeUrl) }
    var upgradeVersionName by remember(liveConfig.latestVersionName) {
        mutableStateOf(BuildConfig.VERSION_NAME)
    }
    var upgradeMessage by remember(liveConfig.announcementText) {
        mutableStateOf(
            liveConfig.announcementText.takeIf {
                liveConfig.announcementTitle.equals("Reinstall VM Chat", ignoreCase = true)
            } ?: "A new VM Chat upgrade is ready! Tap Reinstall VM Chat to download and install the latest build."
        )
    }
    var upgradeForceRequired by remember(liveConfig.forceUpdate) { mutableStateOf(liveConfig.forceUpdate) }
    var upgradeLocalError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!controlsMessage.isNullOrBlank()) {
            Text(
                text = controlsMessage,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dev_send_upgrade_card"),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(id = R.string.dev_send_upgrade_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(id = R.string.dev_send_upgrade_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    text = "This device: v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE}) · Live: v${liveConfig.latestVersionName} (#${liveConfig.latestVersionCode})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )

                OutlinedTextField(
                    value = upgradeUrl,
                    onValueChange = {
                        upgradeUrl = it.take(500)
                        upgradeLocalError = null
                    },
                    label = { Text(stringResource(id = R.string.dev_upgrade_url_label)) },
                    placeholder = { Text(DeveloperDiagnostics.DEFAULT_GITHUB_RELEASE_APK_URL) },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val pasted = cb?.primaryClip?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)
                                    ?.coerceToText(context)
                                    ?.toString()
                                    ?.trim()
                                    .orEmpty()
                                if (pasted.isNotBlank()) {
                                    upgradeUrl = pasted.take(500)
                                    upgradeLocalError = null
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Android clipboard is empty. Tap Use GitHub APK below or copy inside Android.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("dev_paste_upgrade_url_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = stringResource(id = R.string.dev_paste_link_desc),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dev_upgrade_url_input"),
                )

                OutlinedButton(
                    enabled = !isSaving,
                    onClick = {
                        upgradeUrl = DeveloperDiagnostics.DEFAULT_GITHUB_RELEASE_APK_URL
                        upgradeLocalError = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("dev_use_github_url_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(id = R.string.dev_use_github_url_action))
                }

                if (isBrokenRenderPlaceholder) {
                    Text(
                        text = stringResource(id = R.string.dev_upgrade_broken_warning, liveConfig.updateUrl),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
                    Text(
                        text = stringResource(id = R.string.dev_upgrade_url_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = upgradeVersionName,
                        onValueChange = { upgradeVersionName = it.take(32) },
                        label = { Text(stringResource(id = R.string.dev_upgrade_version_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(0.45f)
                            .testTag("dev_upgrade_version_input"),
                    )
                    Row(
                        modifier = Modifier
                            .weight(0.55f)
                            .align(Alignment.CenterVertically),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(id = R.string.dev_upgrade_force_label),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 6.dp),
                        )
                        Switch(
                            checked = upgradeForceRequired,
                            onCheckedChange = { upgradeForceRequired = it },
                            modifier = Modifier.testTag("dev_upgrade_force_switch"),
                        )
                    }
                }

                OutlinedTextField(
                    value = upgradeMessage,
                    onValueChange = { upgradeMessage = it.take(400) },
                    label = { Text(stringResource(id = R.string.dev_upgrade_message_label)) },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dev_upgrade_message_input"),
                )

                if (!upgradeLocalError.isNullOrBlank()) {
                    Text(
                        text = upgradeLocalError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        enabled = !isSaving,
                        onClick = {
                            val normalized = DeveloperDiagnostics.normalizeUpgradeDownloadUrl(upgradeUrl)
                            if (!normalized.startsWith("https://")) {
                                upgradeLocalError = "Paste a valid https:// APK download link first."
                                return@OutlinedButton
                            }
                            upgradeUrl = normalized
                            upgradeLocalError = null
                            onTestUpgradeUrl(normalized)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("dev_test_upgrade_url_button"),
                    ) {
                        Text(stringResource(id = R.string.dev_test_upgrade_url_action))
                    }
                    if (liveConfig.updateUrl.isNotBlank() || liveConfig.forceUpdate) {
                        OutlinedButton(
                            enabled = !isSaving,
                            onClick = {
                                upgradeLocalError = null
                                onClearUpgrade()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("dev_clear_upgrade_button"),
                        ) {
                            Text(stringResource(id = R.string.dev_clear_upgrade_action))
                        }
                    }
                }

                Button(
                    enabled = !isSaving,
                    onClick = {
                        val normalized = DeveloperDiagnostics.normalizeUpgradeDownloadUrl(upgradeUrl)
                        if (!normalized.startsWith("https://")) {
                            upgradeLocalError = "Enter a valid https:// APK download link."
                            return@Button
                        }
                        upgradeUrl = normalized
                        upgradeLocalError = null
                        onSendUpgrade(
                            normalized,
                            upgradeVersionName,
                            upgradeMessage,
                            upgradeForceRequired,
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("dev_send_upgrade_button"),
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = stringResource(id = R.string.dev_send_upgrade_action),
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        HorizontalDivider()

        DevSwitchRow(
            title = stringResource(id = R.string.dev_maintenance_mode_label),
            subtitle = stringResource(id = R.string.dev_maintenance_mode_desc),
            checked = maintMode,
            onCheckedChange = { maintMode = it },
            testTag = "dev_maintenance_switch",
        )

        OutlinedTextField(
            value = maintMsg,
            onValueChange = { maintMsg = it.take(400) },
            label = { Text(stringResource(id = R.string.dev_maintenance_message_label)) },
            minLines = 2,
            maxLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )

        DevSwitchRow(
            title = stringResource(id = R.string.dev_force_update_label),
            subtitle = stringResource(id = R.string.dev_force_update_desc),
            checked = forceUpdate,
            onCheckedChange = { forceUpdate = it },
            testTag = "dev_force_update_switch",
        )

        DevSwitchRow(
            title = stringResource(id = R.string.dev_calls_enabled_label),
            subtitle = stringResource(id = R.string.dev_calls_enabled_desc),
            checked = callsEnabled,
            onCheckedChange = { callsEnabled = it },
            testTag = "dev_calls_switch",
        )

        DevSwitchRow(
            title = stringResource(id = R.string.dev_shop_enabled_label),
            subtitle = stringResource(id = R.string.dev_shop_enabled_desc),
            checked = shopEnabled,
            onCheckedChange = { shopEnabled = it },
            testTag = "dev_shop_switch",
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                enabled = !isSaving,
                onClick = { onSaveControls(maintMode, maintMsg, forceUpdate, callsEnabled, shopEnabled) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("developer_save_controls_button"),
            ) {
                if (isSaving) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(stringResource(id = R.string.dev_save_controls_action))
            }
            OutlinedButton(
                onClick = onOpenLivePush,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("developer_open_live_push_button"),
            ) {
                Text(stringResource(id = R.string.admin_live_push_label))
            }
        }
    }
}

@Composable
private fun DevSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

private fun formatMonitorTime(timeMs: Long): String {
    if (timeMs <= 0L) return ""
    return try {
        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timeMs))
    } catch (_: Exception) {
        ""
    }
}

@Composable
internal fun DevActivityMonitorTab(
    users: List<UserProfile>,
    directoryUsers: List<DirectoryUser> = emptyList(),
    activities: List<UserActivityRecord>,
    chats: List<CloudChatRoom>,
    selectedChatId: String?,
    inspectedMessages: List<CloudChatMessage>,
    isLoadingActivity: Boolean,
    isLoadingMessages: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onInspectChat: (String) -> Unit,
    onLoadMoreMessages: (String) -> Unit = {},
    onOpenUserDossier: (String) -> Unit = {},
) {
    var chatQuery by remember { mutableStateOf("") }

    val usersById = remember(users) {
        users.associateBy { it.userId.ifBlank { it.id }.trim() }
    }
    val directoryById = remember(directoryUsers) {
        directoryUsers.associateBy { it.userId.ifBlank { it.id }.trim() }
    }
    val activitiesById = remember(activities) {
        activities.associateBy { it.userId.ifBlank { it.id }.trim() }
    }

    val filteredChats = remember(chats, chatQuery, usersById, directoryById, activitiesById) {
        val q = chatQuery.trim()
        if (q.isEmpty()) chats
        else chats.filter { room ->
            val roomId = room.chatId.ifBlank { room.id }
            val memberMatch = room.memberIds.any { mid ->
                val profile = usersById[mid]
                val dir = directoryById[mid]
                val resolvedName = ModerationReportHelper.resolveUserDisplayName(mid, usersById, directoryById, activitiesById)
                mid.contains(q, ignoreCase = true) ||
                    resolvedName.contains(q, ignoreCase = true) ||
                    profile?.email.orEmpty().contains(q, ignoreCase = true) ||
                    profile?.phoneNumber.orEmpty().contains(q, ignoreCase = true) ||
                    dir?.username.orEmpty().contains(q, ignoreCase = true)
            }
            memberMatch ||
                roomId.contains(q, ignoreCase = true) ||
                room.title.contains(q, ignoreCase = true) ||
                room.lastMessageText.contains(q, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(id = R.string.dev_activity_heading),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                enabled = !isLoadingActivity,
                onClick = onRefresh,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("developer_refresh_activity_button"),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(id = R.string.dev_refresh_action))
            }
        }

        if (isLoadingActivity) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        }
        if (!error.isNullOrBlank()) {
            Text(text = error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        if (activities.isEmpty() && !isLoadingActivity) {
            Text(
                text = stringResource(id = R.string.dev_activity_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            activities.forEach { act ->
                val uid = act.userId.ifBlank { act.id }
                val who = act.displayName.ifBlank {
                    ModerationReportHelper.resolveUserDisplayName(uid, usersById, directoryById)
                }
                val updatedStr = formatMonitorTime(act.updatedAt?.toDate()?.time ?: 0L)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = who,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = buildString {
                                    append(if (act.isOnline) "ONLINE" else "Offline")
                                    if (updatedStr.isNotEmpty()) append(" · $updatedStr")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (act.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val targetLine = buildString {
                            if (act.screen.isNotBlank()) append("Screen: ${act.screen}")
                            if (act.activeTargetName.isNotBlank()) {
                                if (isNotEmpty()) append(" · ")
                                append("Talking to: ${act.activeTargetName}")
                            }
                        }
                        if (targetLine.isNotEmpty()) {
                            Text(
                                text = targetLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (act.isTyping && act.typingPreview.isNotBlank()) {
                            Text(
                                text = "Typing now: \"${act.typingPreview}\"",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else if (act.isTyping) {
                            Text(
                                text = "Typing now...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (uid.isNotBlank()) {
                            OutlinedButton(
                                onClick = { onOpenUserDossier(uid) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(id = R.string.dev_user_chats_action))
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        Text(
            text = stringResource(id = R.string.dev_activity_conversations_heading),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )

        OutlinedTextField(
            value = chatQuery,
            onValueChange = { chatQuery = it.take(80) },
            label = { Text(stringResource(id = R.string.dev_activity_search_chats)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("dev_activity_search_chats_input"),
        )

        if (filteredChats.isEmpty() && !isLoadingActivity) {
            Text(
                text = "No matching conversations recorded yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            filteredChats.forEach { room ->
                val roomId = room.chatId.ifBlank { room.id }
                val memberNames = room.memberIds.map { mid ->
                    ModerationReportHelper.resolveUserDisplayName(mid, usersById, directoryById, activitiesById)
                }
                val participantsLabel = if (room.type == "direct") {
                    memberNames.joinToString(" ↔ ")
                } else {
                    "${room.title.ifBlank { "Group" }} (${memberNames.joinToString(", ")})"
                }
                val isSelected = selectedChatId == roomId

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = participantsLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (room.lastMessageText.isNotBlank()) {
                            val lastAt = formatMonitorTime(room.sortTimestampMs())
                            Text(
                                text = buildString {
                                    if (room.lastSenderName.isNotBlank()) append("${room.lastSenderName}: ")
                                    append(room.lastMessageText)
                                    if (lastAt.isNotEmpty()) append(" ($lastAt)")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = { onInspectChat(roomId) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("inspect_chat_$roomId"),
                        ) {
                            Text(
                                stringResource(
                                    id = if (isSelected) R.string.dev_activity_hide_messages else R.string.dev_activity_inspect_messages
                                )
                            )
                        }

                        if (isSelected) {
                            HorizontalDivider()
                            ModerationChatDetailPanel(
                                room = room,
                                chatId = roomId,
                                messages = inspectedMessages,
                                usersById = usersById,
                                directoryById = directoryById,
                                isLoadingMessages = isLoadingMessages,
                                onLoadMoreMessages = { onLoadMoreMessages(roomId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DevUsersTab(
    users: List<UserProfile>,
    directoryUsers: List<DirectoryUser> = emptyList(),
    activities: List<UserActivityRecord> = emptyList(),
    selectedUserId: String? = null,
    selectedUserChats: List<CloudChatRoom> = emptyList(),
    selectedChatId: String? = null,
    inspectedMessages: List<CloudChatMessage> = emptyList(),
    isLoading: Boolean,
    isLoadingUserChats: Boolean = false,
    isLoadingMessages: Boolean = false,
    isExportingDossier: Boolean = false,
    error: String?,
    onRefresh: () -> Unit,
    onCopyUid: (String) -> Unit,
    onSelectUserChats: (String) -> Unit = {},
    onCloseUserInspector: () -> Unit = {},
    onInspectChat: (String) -> Unit = {},
    onLoadMoreMessages: (String) -> Unit = {},
    onExportDossier: (String, (String) -> Unit) -> Unit = { _, _ -> },
) {
    val usersById = remember(users) {
        users.associateBy { it.userId.ifBlank { it.id }.trim() }
    }
    val directoryById = remember(directoryUsers) {
        directoryUsers.associateBy { it.userId.ifBlank { it.id }.trim() }
    }
    val activitiesById = remember(activities) {
        activities.associateBy { it.userId.ifBlank { it.id }.trim() }
    }

    var query by remember { mutableStateOf("") }
    val filtered = remember(users, directoryById, query) {
        val q = query.trim()
        if (q.isEmpty()) users
        else users.filter {
            val uid = it.userId.ifBlank { it.id }.trim()
            val dir = directoryById[uid]
            it.displayName.contains(q, ignoreCase = true) ||
                it.email.orEmpty().contains(q, ignoreCase = true) ||
                it.phoneNumber.orEmpty().contains(q, ignoreCase = true) ||
                dir?.username.orEmpty().contains(q, ignoreCase = true) ||
                uid.contains(q, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!selectedUserId.isNullOrBlank()) {
            DevUserDossierPanel(
                targetUserId = selectedUserId,
                usersById = usersById,
                directoryById = directoryById,
                activitiesById = activitiesById,
                userChats = selectedUserChats,
                selectedChatId = selectedChatId,
                inspectedMessages = inspectedMessages,
                isLoadingChats = isLoadingUserChats,
                isLoadingMessages = isLoadingMessages,
                isExportingDossier = isExportingDossier,
                onBack = onCloseUserInspector,
                onInspectChat = onInspectChat,
                onLoadMoreMessages = onLoadMoreMessages,
                onExportDossier = onExportDossier,
            )
            return
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(64) },
                label = { Text(stringResource(id = R.string.dev_users_search_label)) },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("dev_users_search_input"),
            )
            OutlinedButton(
                enabled = !isLoading,
                onClick = onRefresh,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("developer_refresh_users_button"),
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(id = R.string.dev_refresh_action))
            }
        }

        Text(
            text = stringResource(id = R.string.dev_users_count, filtered.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        }
        if (!error.isNullOrBlank()) {
            Text(text = error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        filtered.forEach { profile ->
            val uid = profile.userId.ifBlank { profile.id }.trim()
            val dir = directoryById[uid]
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile.displayName.ifBlank { dir?.displayName?.ifBlank { "VM User" } ?: "VM User" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val contact = buildList {
                                profile.email?.takeIf { it.isNotBlank() }?.let { add(it) }
                                profile.phoneNumber?.takeIf { it.isNotBlank() }?.let { add(it) }
                                dir?.username?.takeIf { it.isNotBlank() }?.let { add("@$it") }
                            }.joinToString(" · ").ifBlank { "No email/phone" }
                            Text(
                                text = contact,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = uid,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { onCopyUid(uid) },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = stringResource(id = R.string.dev_copy_uid_desc),
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { onSelectUserChats(uid) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("user_chats_button_$uid"),
                    ) {
                        Text(stringResource(id = R.string.dev_user_chats_action))
                    }
                }
            }
        }
    }
}

@Composable
internal fun DevConsoleTab(
    consoleLogs: List<WebConsoleEntry>,
    jsOutput: String,
    idToken: String,
    onRunJs: (String) -> Unit,
    onClearLogs: () -> Unit,
    onCopyToken: () -> Unit,
    onReloadWebView: () -> Unit,
    onClearWebCache: () -> Unit,
) {
    var jsCode by remember { mutableStateOf("JSON.stringify(window.__VM_LIVE_CONFIG__ || {})") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                onClick = onReloadWebView,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.dev_reload_webview), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onClearWebCache,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text(stringResource(id = R.string.dev_clear_web_cache), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        OutlinedButton(
            onClick = onCopyToken,
            enabled = idToken.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(id = R.string.dev_copy_id_token))
        }

        OutlinedTextField(
            value = jsCode,
            onValueChange = { jsCode = it.take(1000) },
            label = { Text(stringResource(id = R.string.dev_js_input_label)) },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth().testTag("developer_js_input"),
        )

        Button(
            onClick = { if (jsCode.isNotBlank()) onRunJs(jsCode) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("developer_run_js_button"),
        ) {
            Text(stringResource(id = R.string.dev_run_js_action))
        }

        if (jsOutput.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    text = jsOutput,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        HorizontalDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(id = R.string.dev_console_logs_heading, consoleLogs.size),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            TextButton(onClick = onClearLogs, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(id = R.string.dev_clear_logs_action))
            }
        }

        if (consoleLogs.isEmpty()) {
            Text(
                text = stringResource(id = R.string.dev_console_logs_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            consoleLogs.asReversed().take(25).forEach { entry ->
                Text(
                    text = "[${entry.level}] ${entry.sourceId}:${entry.lineNumber} ${entry.message}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun DevSystemTab(
    context: Context,
    user: FirebaseUser?,
    liveConfig: LiveConfig,
    probes: List<EndpointProbeResult>,
    isProbing: Boolean,
    storageSnapshot: StorageSnapshot,
    onRunProbes: () -> Unit,
    onRefreshStorage: () -> Unit,
    onDeleteKvKey: (String) -> Unit,
    onClearMediaCache: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                enabled = !isProbing,
                onClick = onRunProbes,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("developer_run_ping_button"),
            ) {
                if (isProbing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(stringResource(id = R.string.dev_ping_endpoints_action))
            }
            OutlinedButton(
                onClick = {
                    val report = DeveloperDiagnostics.buildDiagnosticsReport(
                        context = context,
                        user = user,
                        liveConfig = liveConfig,
                        storage = storageSnapshot,
                    )
                    copyDevText(context, "Diagnostics Report", report)
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(id = R.string.dev_copy_report_action))
            }
        }

        probes.forEach { probe ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(text = probe.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${probe.detail} — ${probe.url}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (probe.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        HorizontalDivider()

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(id = R.string.dev_storage_heading),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            TextButton(onClick = onRefreshStorage, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(id = R.string.dev_refresh_action))
            }
        }

        Text(
            text = "Offline Media Cache: ${storageSnapshot.cacheFileCount} files (${DeveloperDiagnostics.formatBytes(storageSnapshot.cacheBytes)})",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
            onClick = onClearMediaCache,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) {
            Text(stringResource(id = R.string.dev_clear_media_cache_action))
        }

        Text(
            text = "Device KV Store: ${storageSnapshot.kvCount} keys (${DeveloperDiagnostics.formatBytes(storageSnapshot.kvBytes)})",
            style = MaterialTheme.typography.bodySmall,
        )
        storageSnapshot.kvKeys.forEach { key ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = key,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(
                    onClick = { onDeleteKvKey(key) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = stringResource(id = R.string.dev_delete_kv_desc, key),
                    )
                }
            }
        }
    }
}
