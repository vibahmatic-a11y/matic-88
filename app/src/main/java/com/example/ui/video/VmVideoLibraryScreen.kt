package com.example.ui.video

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.video.ConnectedVideoFolder
import com.example.video.VideoSourceType
import com.example.video.VmVideoItem
import com.example.video.VmVideoLibraryRepository
import kotlinx.coroutines.launch

private enum class LibraryFilter(val label: String) {
    ALL("All"),
    FOLDERS("Folders"),
    VM_CHAT("VM Chat"),
    STREAMS("Streams"),
}

private enum class LibrarySort(val label: String) {
    NEWEST("Newest"),
    NAME("Name"),
    SIZE("Size"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VmVideoLibraryScreen(
    onPlayVideo: (videos: List<VmVideoItem>, startIndex: Int) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var videos by remember { mutableStateOf<List<VmVideoItem>>(emptyList()) }
    var folders by remember { mutableStateOf<List<ConnectedVideoFolder>>(emptyList()) }
    var isScanning by remember { mutableStateOf(true) }
    var scanTrigger by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(LibraryFilter.ALL) }
    var selectedSort by remember { mutableStateOf(LibrarySort.NEWEST) }
    var showStreamDialog by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            val ok = VmVideoLibraryRepository.addConnectedFolder(context, treeUri)
            if (ok) {
                Toast.makeText(context, "Folder connected for automatic video scanning.", Toast.LENGTH_SHORT).show()
                scanTrigger++
            }
        }
    }

    val multiVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val count = VmVideoLibraryRepository.addPickedVideos(context, uris)
            Toast.makeText(context, "Added $count video(s) to VM Video Player.", Toast.LENGTH_SHORT).show()
            scanTrigger++
        }
    }

    LaunchedEffect(scanTrigger) {
        isScanning = true
        val res = VmVideoLibraryRepository.scanAllVideosAutomatically(context)
        videos = res.videos
        folders = res.folders
        isScanning = false
    }

    val visibleVideos = remember(videos, searchQuery, selectedFilter, selectedSort) {
        val q = searchQuery.trim()
        val filtered = videos.filter { item ->
            val matchesFilter = when (selectedFilter) {
                LibraryFilter.ALL -> true
                LibraryFilter.FOLDERS -> item.sourceType == VideoSourceType.SAF_FOLDER || item.sourceType == VideoSourceType.MEDIA_STORE || item.sourceType == VideoSourceType.PICKED
                LibraryFilter.VM_CHAT -> item.sourceType == VideoSourceType.APP_FILE
                LibraryFilter.STREAMS -> item.sourceType == VideoSourceType.STREAM_URL
            }
            val matchesQuery = q.isEmpty() ||
                item.title.contains(q, ignoreCase = true) ||
                item.folderName.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }
        when (selectedSort) {
            LibrarySort.NEWEST -> filtered.sortedByDescending { it.dateAddedMs }
            LibrarySort.NAME -> filtered.sortedBy { it.title.lowercase() }
            LibrarySort.SIZE -> filtered.sortedByDescending { it.sizeBytes }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("vm_video_player_library_screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("vm_video_player_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.auth_dialog_close),
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column {
                        Text(
                            text = stringResource(id = R.string.vm_video_player_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (isScanning) {
                                stringResource(id = R.string.vm_video_scanning_status)
                            } else {
                                stringResource(id = R.string.vm_video_library_count, visibleVideos.size)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                OutlinedButton(
                    enabled = !isScanning,
                    onClick = { scanTrigger++ },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("vm_video_rescan_button"),
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(id = R.string.vm_video_scan_now))
                }
            }

            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { folderPickerLauncher.launch(null) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("vm_video_add_folder_button"),
                ) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(id = R.string.vm_video_add_folder))
                }

                OutlinedButton(
                    onClick = {
                        multiVideoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("vm_video_pick_videos_button"),
                ) {
                    Icon(Icons.Filled.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(id = R.string.vm_video_pick_videos))
                }

                OutlinedButton(
                    onClick = { showStreamDialog = true },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("vm_video_add_stream_button"),
                ) {
                    Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(id = R.string.vm_video_add_stream))
                }
            }

            if (folders.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(id = R.string.vm_video_auto_folders_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    folders.forEach { folder ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                            ) {
                                Text(
                                    text = folder.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(
                                    onClick = {
                                        VmVideoLibraryRepository.removeConnectedFolder(context, folder.uriString)
                                        scanTrigger++
                                    },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Remove ${folder.displayName}",
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(64) },
                label = { Text(stringResource(id = R.string.vm_video_search_hint)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("vm_video_search_input"),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LibraryFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text(filter.label) },
                    )
                }
                LibrarySort.entries.forEach { sort ->
                    FilterChip(
                        selected = selectedSort == sort,
                        onClick = { selectedSort = sort },
                        label = { Text("Sort: ${sort.label}") },
                    )
                }
            }

            if (visibleVideos.isEmpty() && !isScanning) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Movie,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(56.dp),
                        )
                        Text(
                            text = stringResource(id = R.string.vm_video_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(id = R.string.vm_video_empty_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(visibleVideos, key = { _, item -> item.id }) { index, item ->
                        VmVideoLibraryCard(
                            item = item,
                            onPlay = { onPlayVideo(visibleVideos, index) },
                            onRemove = if (item.sourceType == VideoSourceType.PICKED || item.sourceType == VideoSourceType.STREAM_URL) {
                                {
                                    scope.launch {
                                        VmVideoLibraryRepository.removeVideoReference(context, item)
                                        scanTrigger++
                                    }
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }

    if (showStreamDialog) {
        AddStreamUrlDialog(
            onAdd = { title, url ->
                val res = VmVideoLibraryRepository.addStreamUrl(context, title, url)
                res.fold(
                    onSuccess = {
                        showStreamDialog = false
                        scanTrigger++
                    },
                    onFailure = { err ->
                        Toast.makeText(context, err.localizedMessage ?: "Invalid URL", Toast.LENGTH_SHORT).show()
                    }
                )
            },
            onDismiss = { showStreamDialog = false },
        )
    }
}

@Composable
private fun VmVideoLibraryCard(
    item: VmVideoItem,
    onPlay: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val context = LocalContext.current
    val meta by produceState<Pair<Bitmap?, Triple<Long, Int, Int>>?>(initialValue = null, key1 = item.id) {
        value = VmVideoLibraryRepository.loadThumbnailAndStats(context, item)
    }

    val resolvedBitmap = meta?.first
    val resolvedDuration = (meta?.second?.first ?: item.durationMs).coerceAtLeast(item.durationMs)
    val resolvedHeight = (meta?.second?.third ?: item.height).coerceAtLeast(item.height)
    val resBadge = when {
        resolvedHeight >= 2160 -> "4K"
        resolvedHeight >= 1440 -> "2K"
        resolvedHeight >= 1080 -> "1080p"
        resolvedHeight >= 720 -> "720p"
        resolvedHeight > 0 -> "${resolvedHeight}p"
        else -> item.resolutionLabel
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onPlay)
            .testTag("vm_video_item_${item.title}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(72.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0A1410)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (resolvedBitmap != null) {
                        Image(
                            bitmap = resolvedBitmap.asImageBitmap(),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    if (resolvedDuration > 0L) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp),
                            shape = RoundedCornerShape(4.dp),
                            color = Color.Black.copy(alpha = 0.78f),
                        ) {
                            Text(
                                text = VmVideoLibraryRepository.formatDuration(resolvedDuration),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metaLine = buildList {
                        add(item.sourceType.label)
                        if (item.folderName.isNotBlank()) add(item.folderName)
                        if (resBadge.isNotBlank()) add(resBadge)
                        val sz = VmVideoLibraryRepository.formatFileSize(item.sizeBytes)
                        if (sz.isNotBlank()) add(sz)
                    }.joinToString(" · ")
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.lastPositionMs > 1_000L && resolvedDuration > 0L) {
                        val progress = (item.lastPositionMs.toFloat() / resolvedDuration.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp),
                        )
                    }
                }

                if (onRemove != null) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Remove video",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddStreamUrlDialog(
    onAdd: (title: String, url: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(id = R.string.vm_video_stream_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text(stringResource(id = R.string.vm_video_stream_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it.take(500) },
                    label = { Text(stringResource(id = R.string.vm_video_stream_url_label)) },
                    placeholder = { Text("https://... or rtsp://... (.mp4, .mkv, .m3u8)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = url.isNotBlank(),
                onClick = { onAdd(title, url) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(id = R.string.vm_video_stream_add_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(id = R.string.auth_dialog_close))
            }
        },
    )
}
