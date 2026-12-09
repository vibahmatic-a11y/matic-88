package com.example.ui.developer

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.core.net.toUri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CloudChatMessage
import com.example.data.CloudChatRoom
import com.example.data.DirectoryUser
import com.example.data.ExtractedMediaInfo
import com.example.data.ModerationReportHelper
import com.example.data.UserActivityRecord
import com.example.data.UserChatPartnerItem
import com.example.data.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormat
import java.util.Date

internal fun shareDevText(context: Context, subject: String, value: String) {
    try {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, value)
        }
        val chooser = Intent.createChooser(sendIntent, subject).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    } catch (_: Exception) {
        copyDevText(context, subject, value)
    }
}

internal fun saveInlineMediaToDownloads(
    context: Context,
    dataUri: String,
    filePrefix: String,
) {
    try {
        val commaIdx = dataUri.indexOf(',')
        if (commaIdx <= 0) {
            Toast.makeText(context, "Invalid image data.", Toast.LENGTH_SHORT).show()
            return
        }
        val header = dataUri.substring(0, commaIdx).lowercase()
        val rawB64 = dataUri.substring(commaIdx + 1)
        val bytes = Base64.decode(rawB64, Base64.DEFAULT)
        val ext = when {
            header.contains("image/png") -> "png"
            header.contains("image/webp") -> "webp"
            else -> "jpg"
        }
        val mime = when (ext) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        val cleanPrefix = filePrefix.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(36).ifBlank { "vm_evidence" }
        val fileName = "${cleanPrefix}_${System.currentTimeMillis()}.$ext"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VMChat_Evidence")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) },
                    null,
                    null
                )
                Toast.makeText(context, "Saved $fileName to Downloads/VMChat_Evidence", Toast.LENGTH_LONG).show()
                return
            }
        }
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
            "VMChat_Evidence"
        ).apply { mkdirs() }
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { it.write(bytes) }
        Toast.makeText(context, "Saved ${outFile.name}", Toast.LENGTH_LONG).show()
    } catch (_: Exception) {
        Toast.makeText(context, "Could not save media photo.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun InlineDataImagePreview(
    dataUri: String,
    contentDescription: String,
    onSaveClick: () -> Unit,
) {
    var showFullDialog by remember { mutableStateOf(false) }
    val imageBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = dataUri) {
        value = withContext(Dispatchers.Default) {
            try {
                val commaIdx = dataUri.indexOf(',')
                if (commaIdx <= 0) return@withContext null
                val bytes = Base64.decode(dataUri.substring(commaIdx + 1), Base64.DEFAULT)
                val opts = BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }

    if (imageBitmap != null) {
        Image(
            bitmap = imageBitmap!!,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { showFullDialog = true },
        )
    }

    if (showFullDialog && imageBitmap != null) {
        AlertDialog(
            onDismissRequest = { showFullDialog = false },
            title = { Text(contentDescription, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Image(
                    bitmap = imageBitmap!!,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            },
            confirmButton = {
                Button(onClick = onSaveClick, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(id = R.string.dev_save_evidence_photo))
                }
            },
            dismissButton = {
                TextButton(onClick = { showFullDialog = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(id = R.string.auth_dialog_close))
                }
            },
        )
    }
}

private fun formatDateTimeShort(timeMs: Long): String {
    if (timeMs <= 0L) return ""
    return try {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timeMs))
    } catch (_: Exception) {
        ""
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ModerationChatDetailPanel(
    room: CloudChatRoom?,
    chatId: String,
    messages: List<CloudChatMessage>,
    usersById: Map<String, UserProfile>,
    directoryById: Map<String, DirectoryUser>,
    isLoadingMessages: Boolean,
    onLoadMoreMessages: () -> Unit,
) {
    val context = LocalContext.current
    var mediaOnly by remember(chatId) { mutableStateOf(false) }
    var newestFirst by remember(chatId) { mutableStateOf(false) }

    val enriched = remember(messages) {
        messages.map { it to ModerationReportHelper.extractMediaInfo(it) }
    }
    val mediaCount = remember(enriched) { enriched.count { it.second.hasMedia } }
    val visibleItems = remember(enriched, mediaOnly, newestFirst) {
        val filtered = if (mediaOnly) enriched.filter { it.second.hasMedia } else enriched
        if (newestFirst) filtered.sortedByDescending { it.first.createdAtMs() }
        else filtered.sortedBy { it.first.createdAtMs() }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = !mediaOnly,
                onClick = { mediaOnly = false },
                label = { Text(stringResource(id = R.string.dev_filter_all_messages, messages.size)) },
                modifier = Modifier.testTag("chat_filter_all_$chatId"),
            )
            FilterChip(
                selected = mediaOnly,
                onClick = { mediaOnly = true },
                label = { Text(stringResource(id = R.string.dev_filter_media_only, mediaCount)) },
                modifier = Modifier.testTag("chat_filter_media_$chatId"),
            )
            FilterChip(
                selected = newestFirst,
                onClick = { newestFirst = !newestFirst },
                label = {
                    Text(
                        stringResource(
                            id = if (newestFirst) R.string.dev_sort_newest_first else R.string.dev_sort_oldest_first
                        )
                    )
                },
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Button(
                enabled = !isLoadingMessages,
                onClick = {
                    val report = ModerationReportHelper.formatChatTranscriptForExport(
                        room = room,
                        chatId = chatId,
                        messages = messages,
                        usersById = usersById,
                        directoryById = directoryById,
                    )
                    copyDevText(context, "Full Chat Copy", report)
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("copy_full_chat_$chatId"),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(id = R.string.dev_copy_full_chat))
            }

            OutlinedButton(
                enabled = !isLoadingMessages,
                onClick = {
                    val report = ModerationReportHelper.formatChatTranscriptForExport(
                        room = room,
                        chatId = chatId,
                        messages = messages,
                        usersById = usersById,
                        directoryById = directoryById,
                    )
                    shareDevText(context, "VM Chat Copy - $chatId", report)
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("share_full_chat_$chatId"),
            ) {
                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(id = R.string.dev_share_report))
            }

            if (messages.size >= 150) {
                OutlinedButton(
                    enabled = !isLoadingMessages,
                    onClick = onLoadMoreMessages,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(id = R.string.dev_load_more_messages))
                }
            }
        }

        if (isLoadingMessages && messages.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        } else if (visibleItems.isEmpty()) {
            Text(
                text = if (mediaOnly) "No media files found in this chat." else "No messages stored in this conversation yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            visibleItems.forEach { (msg, mediaInfo) ->
                ModerationMessageRow(
                    msg = msg,
                    mediaInfo = mediaInfo,
                    usersById = usersById,
                    directoryById = directoryById,
                )
            }
        }
    }
}

@Composable
private fun ModerationMessageRow(
    msg: CloudChatMessage,
    mediaInfo: ExtractedMediaInfo,
    usersById: Map<String, UserProfile>,
    directoryById: Map<String, DirectoryUser>,
) {
    val context = LocalContext.current
    val senderName = msg.senderName.ifBlank {
        ModerationReportHelper.resolveUserDisplayName(msg.senderId, usersById, directoryById)
    }
    val dateTimeStr = formatDateTimeShort(msg.createdAtMs())
    val bodyText = ModerationReportHelper.extractReadableMessageBody(msg.body, msg.mediaUrl, msg.deletedForAll)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildString {
                            append(senderName)
                            if (dateTimeStr.isNotEmpty()) append(" · $dateTimeStr")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "UID: ${msg.senderId}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = {
                        val line = buildString {
                            append("[$dateTimeStr] $senderName (${msg.senderId}): $bodyText")
                            if (mediaInfo.hasMedia) {
                                append("\n${ModerationReportHelper.summarizeMediaRefForText(mediaInfo)}")
                            }
                        }
                        copyDevText(context, "Message", line)
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy message",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            val badges = buildList {
                if (mediaInfo.hasMedia || msg.type != "text") add(msg.type.uppercase())
                if (msg.viewOnce) add("VIEW ONCE")
                if (msg.deletedForAll) add("DELETED FOR ALL")
            }
            if (badges.isNotEmpty()) {
                Text(
                    text = badges.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (msg.deletedForAll) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                )
            }

            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodySmall,
            )

            if (mediaInfo.hasMedia) {
                if (mediaInfo.isInlineImageDataUri) {
                    InlineDataImagePreview(
                        dataUri = mediaInfo.mediaRef,
                        contentDescription = "$senderName photo ($dateTimeStr)",
                        onSaveClick = {
                            saveInlineMediaToDownloads(context, mediaInfo.mediaRef, "vmchat_${msg.senderId.take(8)}")
                        },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                saveInlineMediaToDownloads(context, mediaInfo.mediaRef, "vmchat_${msg.senderId.take(8)}")
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(id = R.string.dev_save_evidence_photo))
                        }
                    }
                } else if (mediaInfo.isRemoteUrl) {
                    Text(
                        text = mediaInfo.mediaRef,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, mediaInfo.mediaRef.toUri()))
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Could not open media link.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(id = R.string.dev_open_media_link))
                        }
                        OutlinedButton(
                            onClick = { copyDevText(context, "Media Link", mediaInfo.mediaRef) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(id = R.string.dev_copy_media_link))
                        }
                    }
                } else if (mediaInfo.mediaRef.isNotBlank()) {
                    Text(
                        text = ModerationReportHelper.summarizeMediaRefForText(mediaInfo),
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DevUserDossierPanel(
    targetUserId: String,
    usersById: Map<String, UserProfile>,
    directoryById: Map<String, DirectoryUser>,
    activitiesById: Map<String, UserActivityRecord>,
    userChats: List<CloudChatRoom>,
    selectedChatId: String?,
    inspectedMessages: List<CloudChatMessage>,
    isLoadingChats: Boolean,
    isLoadingMessages: Boolean,
    isExportingDossier: Boolean,
    onBack: () -> Unit,
    onInspectChat: (String) -> Unit,
    onLoadMoreMessages: (String) -> Unit,
    onExportDossier: (String, (String) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val profile = usersById[targetUserId]
    val dirUser = directoryById[targetUserId]
    val displayName = ModerationReportHelper.resolveUserDisplayName(targetUserId, usersById, directoryById, activitiesById)
    val partners = remember(targetUserId, userChats, usersById, directoryById, activitiesById) {
        ModerationReportHelper.buildUserPartners(
            targetUserId = targetUserId,
            chats = userChats,
            usersById = usersById,
            directoryById = directoryById,
            activitiesById = activitiesById,
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TextButton(
            onClick = onBack,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("user_dossier_back_button"),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(id = R.string.dev_user_back_list))
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                val details = buildList {
                    profile?.email?.takeIf { it.isNotBlank() }?.let { add("Email: $it") }
                    profile?.phoneNumber?.takeIf { it.isNotBlank() }?.let { add("Phone: $it") }
                    dirUser?.username?.takeIf { it.isNotBlank() }?.let { add("Username: @$it") }
                }.joinToString(" · ")
                if (details.isNotBlank()) {
                    Text(text = details, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    text = "UID: $targetUserId",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.height(4.dp))

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Button(
                        enabled = !isExportingDossier,
                        onClick = {
                            onExportDossier(targetUserId) { report ->
                                copyDevText(context, "User Chats & Contacts Copy", report)
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("user_copy_all_chats_button"),
                    ) {
                        if (isExportingDossier) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(stringResource(id = R.string.dev_user_copy_dossier))
                    }

                    OutlinedButton(
                        enabled = !isExportingDossier,
                        onClick = {
                            onExportDossier(targetUserId) { report ->
                                shareDevText(context, "VM Chat User Dossier - $displayName", report)
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("user_share_dossier_button"),
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(id = R.string.dev_share_report))
                    }

                    OutlinedButton(
                        onClick = { copyDevText(context, "User UID", targetUserId) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Copy UID")
                    }
                }
            }
        }

        Text(
            text = stringResource(id = R.string.dev_user_partners_heading, partners.size),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )

        if (isLoadingChats && partners.isEmpty()) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        } else if (partners.isEmpty()) {
            Text(
                text = "This user has no recorded cloud conversations yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            partners.forEach { partner ->
                val isSelected = selectedChatId == partner.chatId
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
                            text = partner.partnerTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        if (partner.partnerSubtitle.isNotBlank()) {
                            Text(
                                text = partner.partnerSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val timeStr = formatDateTimeShort(partner.lastMessageAtMs)
                        Text(
                            text = if (timeStr.isNotEmpty()) "${partner.lastMessagePreview} ($timeStr)" else partner.lastMessagePreview,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        OutlinedButton(
                            onClick = { onInspectChat(partner.chatId) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("user_inspect_chat_${partner.chatId}"),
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
                                room = partner.room,
                                chatId = partner.chatId,
                                messages = inspectedMessages,
                                usersById = usersById,
                                directoryById = directoryById,
                                isLoadingMessages = isLoadingMessages,
                                onLoadMoreMessages = { onLoadMoreMessages(partner.chatId) },
                            )
                        }
                    }
                }
            }
        }
    }
}
