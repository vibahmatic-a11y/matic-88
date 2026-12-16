package com.example.ui.liveconfig

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import com.example.ui.theme.Campaign
import com.example.ui.theme.CloudUpload
import com.example.ui.theme.ContentPaste
import com.example.ui.theme.SystemUpdate
import com.example.ui.theme.Terminal
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.BuildConfig
import com.example.R
import com.example.data.DeveloperDiagnostics
import com.example.data.LiveConfig
import com.example.data.LiveConfigRepository
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LiveConfigViewModel(
    private val repository: LiveConfigRepository,
) : ViewModel() {

    val liveConfig: StateFlow<LiveConfig> = repository.observeLiveConfig()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = repository.getCachedConfig(),
        )

    private val _dismissedText = MutableStateFlow(repository.getDismissedAnnouncementText())
    val dismissedAnnouncementText: StateFlow<String> = _dismissedText.asStateFlow()

    private val _dismissedUpgradeCode = MutableStateFlow(repository.getDismissedUpgradeVersionCode())
    val dismissedUpgradeVersionCode: StateFlow<Long> = _dismissedUpgradeCode.asStateFlow()

    private val _isPublishing = MutableStateFlow(false)
    val isPublishing: StateFlow<Boolean> = _isPublishing.asStateFlow()

    private val _publishMessage = MutableStateFlow<String?>(null)
    val publishMessage: StateFlow<String?> = _publishMessage.asStateFlow()

    fun dismissAnnouncement(text: String) {
        repository.setDismissedAnnouncementText(text)
        _dismissedText.value = text
    }

    fun dismissUpgradePrompt(versionCode: Long) {
        repository.setDismissedUpgradeVersionCode(versionCode)
        _dismissedUpgradeCode.value = versionCode
    }

    fun clearPublishMessage() {
        _publishMessage.value = null
    }

    fun publishConfig(
        latestVersionCode: Long,
        latestVersionName: String,
        updateUrl: String,
        announcementTitle: String,
        announcementText: String,
        airtelLiveEnabled: Boolean,
        merchantCode: String,
        merchantNumber: String,
        serverBaseUrl: String,
        onPublished: () -> Unit,
    ) {
        if (_isPublishing.value) return
        _isPublishing.value = true
        _publishMessage.value = null
        viewModelScope.launch {
            val result = repository.publishLiveConfig(
                latestVersionCode = latestVersionCode,
                latestVersionName = latestVersionName,
                updateUrl = updateUrl,
                announcementTitle = announcementTitle,
                announcementText = announcementText,
                airtelLiveEnabled = airtelLiveEnabled,
                merchantCode = merchantCode,
                merchantNumber = merchantNumber,
                serverBaseUrl = serverBaseUrl,
            )
            _isPublishing.value = false
            result.fold(
                onSuccess = {
                    _publishMessage.value = "Published live to all connected phones."
                    onPublished()
                },
                onFailure = { error ->
                    _publishMessage.value = error.localizedMessage ?: "Failed to publish live update."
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
                LiveConfigViewModel(LiveConfigRepository(app, db))
            }
        }
    }
}

@Composable
internal fun LiveConfigBanners(
    config: LiveConfig,
    dismissedAnnouncementText: String,
    isAdmin: Boolean,
    onDismissAnnouncement: (String) -> Unit,
    onOpenAdminEditor: () -> Unit,
    onOpenDeveloperConsole: () -> Unit = {},
    onOpenSupportDialog: () -> Unit = {},
    onOpenReinstallDialog: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hasUpdate = config.hasAvailableUpdate(BuildConfig.VERSION_CODE)
    val showAnnouncement = config.announcementText.isNotBlank() &&
        config.announcementText != dismissedAnnouncementText

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AnimatedVisibility(visible = hasUpdate) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("live_update_banner"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(id = R.string.live_update_title, config.latestVersionName),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = stringResource(id = R.string.live_update_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (onOpenReinstallDialog != null) {
                                onOpenReinstallDialog()
                            } else {
                                openUpgradeUrl(context, config.updateUrl)
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("live_update_button"),
                    ) {
                        Text(stringResource(id = R.string.live_update_action))
                    }
                }
            }
        }

        AnimatedVisibility(visible = showAnnouncement) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("live_announcement_banner"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Campaign,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        if (config.announcementTitle.isNotBlank()) {
                            Text(
                                text = config.announcementTitle,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = config.announcementText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = { onDismissAnnouncement(config.announcementText) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("dismiss_live_announcement_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(id = R.string.live_announcement_dismiss),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = onOpenSupportDialog,
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("support_vm_chat_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(id = R.string.support_vm_chat_label),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (isAdmin) {
                OutlinedButton(
                    onClick = onOpenDeveloperConsole,
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("admin_developer_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Terminal,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(id = R.string.admin_developer_label),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = onOpenAdminEditor,
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("admin_live_push_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(id = R.string.admin_live_push_label),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AdminLiveConfigDialog(
    initialConfig: LiveConfig,
    isPublishing: Boolean,
    publishMessage: String?,
    onPublish: (
        latestVersionCode: Long,
        latestVersionName: String,
        updateUrl: String,
        announcementTitle: String,
        announcementText: String,
        airtelLiveEnabled: Boolean,
        merchantCode: String,
        merchantNumber: String,
        serverBaseUrl: String,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    var versionCodeText by remember(initialConfig) { mutableStateOf(initialConfig.latestVersionCode.toString()) }
    var versionNameText by remember(initialConfig) { mutableStateOf(initialConfig.latestVersionName) }
    var updateUrlText by remember(initialConfig) {
        mutableStateOf(
            DeveloperDiagnostics.normalizeUpgradeDownloadUrl(initialConfig.updateUrl)
                .ifBlank { DeveloperDiagnostics.DEFAULT_GITHUB_RELEASE_APK_URL }
        )
    }
    var announcementTitleText by remember(initialConfig) { mutableStateOf(initialConfig.announcementTitle) }
    var announcementBodyText by remember(initialConfig) { mutableStateOf(initialConfig.announcementText) }
    var airtelEnabled by remember(initialConfig) { mutableStateOf(initialConfig.airtelLiveEnabled) }
    var merchantCodeText by remember(initialConfig) { mutableStateOf(initialConfig.merchantCode) }
    var merchantNumberText by remember(initialConfig) { mutableStateOf(initialConfig.merchantNumber) }
    var serverUrlText by remember(initialConfig) { mutableStateOf(initialConfig.serverBaseUrl) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(id = R.string.admin_live_dialog_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.admin_live_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                val displayError = localError ?: publishMessage
                if (!displayError.isNullOrBlank()) {
                    Text(
                        text = displayError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                OutlinedTextField(
                    value = announcementTitleText,
                    onValueChange = { announcementTitleText = it.take(80) },
                    label = { Text(stringResource(id = R.string.admin_live_announcement_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = announcementBodyText,
                    onValueChange = { announcementBodyText = it.take(400) },
                    label = { Text(stringResource(id = R.string.admin_live_announcement_body_label)) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = versionCodeText,
                        onValueChange = { versionCodeText = it.filter { ch -> ch.isDigit() }.take(6) },
                        label = { Text(stringResource(id = R.string.admin_live_version_code_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = versionNameText,
                        onValueChange = { versionNameText = it.take(32) },
                        label = { Text(stringResource(id = R.string.admin_live_version_name_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                val adminContext = LocalContext.current
                OutlinedTextField(
                    value = updateUrlText,
                    onValueChange = { updateUrlText = it.take(500) },
                    label = { Text(stringResource(id = R.string.admin_live_update_url_label)) },
                    placeholder = { Text(DeveloperDiagnostics.DEFAULT_GITHUB_RELEASE_APK_URL) },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val cb = adminContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val pasted = cb?.primaryClip?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)
                                    ?.coerceToText(adminContext)
                                    ?.toString()
                                    ?.trim()
                                    .orEmpty()
                                if (pasted.isNotBlank()) {
                                    updateUrlText = pasted.take(500)
                                } else {
                                    updateUrlText = DeveloperDiagnostics.DEFAULT_GITHUB_RELEASE_APK_URL
                                }
                            },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = stringResource(id = R.string.dev_paste_link_desc),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(id = R.string.admin_live_airtel_switch_label),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Switch(
                        checked = airtelEnabled,
                        onCheckedChange = { airtelEnabled = it },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = merchantCodeText,
                        onValueChange = { merchantCodeText = it.take(32) },
                        label = { Text(stringResource(id = R.string.admin_live_merchant_code_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = merchantNumberText,
                        onValueChange = { merchantNumberText = it.take(24) },
                        label = { Text(stringResource(id = R.string.admin_live_merchant_number_label)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                OutlinedTextField(
                    value = serverUrlText,
                    onValueChange = { serverUrlText = it.take(250) },
                    label = { Text(stringResource(id = R.string.admin_live_server_url_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isPublishing,
                onClick = {
                    val code = versionCodeText.toLongOrNull()
                    if (code == null || code < 1L) {
                        localError = "Enter a valid numeric version code (e.g. 1 or 2)."
                        return@Button
                    }
                    if (versionNameText.isBlank()) {
                        localError = "Enter a version name (e.g. 1.0 or 1.1)."
                        return@Button
                    }
                    if (updateUrlText.isNotBlank() && !updateUrlText.trim().startsWith("https://")) {
                        localError = "Update link must start with https://"
                        return@Button
                    }
                    if (!serverUrlText.trim().startsWith("https://")) {
                        localError = "Server URL must start with https://"
                        return@Button
                    }
                    localError = null
                    onPublish(
                        code,
                        versionNameText,
                        updateUrlText,
                        announcementTitleText,
                        announcementBodyText,
                        airtelEnabled,
                        merchantCodeText,
                        merchantNumberText,
                        serverUrlText,
                    )
                },
                modifier = Modifier.testTag("admin_publish_live_button"),
            ) {
                if (isPublishing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(id = R.string.admin_live_publish_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.auth_dialog_close))
            }
        },
    )
}

internal fun openUpgradeUrl(context: Context, updateUrl: String) {
    val cleanUrl = DeveloperDiagnostics.normalizeUpgradeDownloadUrl(updateUrl)
    if (!cleanUrl.startsWith("https://")) {
        Toast.makeText(context, "Upgrade link is not configured yet.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, cleanUrl.toUri()))
    } catch (_: Exception) {
        Toast.makeText(context, "Could not open upgrade link.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
internal fun ReinstallVmChatUpgradeDialog(
    config: LiveConfig,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = {
            if (!config.isForceUpdateRequired(BuildConfig.VERSION_CODE)) {
                onDismiss()
            }
        },
        modifier = Modifier.testTag("reinstall_vm_chat_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Filled.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
        },
        title = {
            Text(
                text = stringResource(id = R.string.reinstall_dialog_title, config.latestVersionName),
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
                    text = config.announcementText.ifBlank {
                        stringResource(id = R.string.reinstall_dialog_default_body)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = config.updateUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { openUpgradeUrl(context, config.updateUrl) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("reinstall_vm_chat_confirm_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.SystemUpdate,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(id = R.string.reinstall_dialog_action),
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cb?.setPrimaryClip(ClipData.newPlainText("VM Chat Upgrade Link", config.updateUrl))
                        Toast.makeText(context, "Upgrade link copied.", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(id = R.string.reinstall_dialog_copy_link))
                }
                if (!config.isForceUpdateRequired(BuildConfig.VERSION_CODE)) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("reinstall_vm_chat_later_button"),
                    ) {
                        Text(stringResource(id = R.string.reinstall_dialog_later))
                    }
                }
            }
        },
    )
}

