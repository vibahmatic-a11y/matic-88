package com.example.ui.video

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.video.VmVideoItem

@Composable
internal fun VmVideoPlayerDialog(
    onDismiss: () -> Unit,
) {
    var activePlaylist by remember { mutableStateOf<List<VmVideoItem>?>(null) }
    var activeStartIndex by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = {
            if (activePlaylist != null) {
                activePlaylist = null
            } else {
                onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler {
            if (activePlaylist != null) {
                activePlaylist = null
            } else {
                onDismiss()
            }
        }

        val currentPlaylist = activePlaylist
        if (currentPlaylist == null) {
            VmVideoLibraryScreen(
                onPlayVideo = { videos, startIdx ->
                    activePlaylist = videos
                    activeStartIndex = startIdx
                },
                onClose = onDismiss,
            )
        } else {
            VmVideoPlaybackScreen(
                playlist = currentPlaylist,
                initialIndex = activeStartIndex,
                onBackToLibrary = { activePlaylist = null },
            )
        }
    }
}
