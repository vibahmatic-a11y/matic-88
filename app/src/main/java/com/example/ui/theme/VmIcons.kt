package com.example.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private fun buildMaterialIcon(
    name: String,
    vararg pathData: String,
    autoMirror: Boolean = false,
): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    )
    val fill = SolidColor(Color.Black)
    for (data in pathData) {
        builder.addPath(
            pathData = PathParser().parsePathString(data).toNodes(),
            fill = fill,
        )
    }
    return builder.build()
}

private object VmIconCache {
    val openInNew by lazy {
        buildMaterialIcon(
            "OpenInNew",
            "M19 19H5V5h7V3H5c-1.11 0 -2 0.9 -2 2v14c0 1.1 0.89 2 2 2h14c1.1 0 2 -0.9 2 -2v-7h-2v7ZM14 3v2h3.59l-9.83 9.83l1.41 1.41L19 6.41V10h2V3h-7Z",
            autoMirror = true,
        )
    }
    val volumeUp by lazy {
        buildMaterialIcon(
            "VolumeUp",
            "M3 9v6h4l5 5L12 4L7 9L3 9ZM16.5 12c0 -1.77 -1.02 -3.29 -2.5 -4.03v8.05c1.48 -0.73 2.5 -2.25 2.5 -4.02ZM14 3.23v2.06c2.89 0.86 5 3.54 5 6.71s-2.11 5.85 -5 6.71v2.06c4.01 -0.91 7 -4.49 7 -8.77s-2.99 -7.86 -7 -8.77Z",
            autoMirror = true,
        )
    }
    val aspectRatio by lazy {
        buildMaterialIcon(
            "AspectRatio",
            "M19 12h-2v3h-3v2h5v-5ZM7 9h3L10 7L5 7v5h2L7 9ZM21 3L3 3c-1.1 0 -2 0.9 -2 2v14c0 1.1 0.9 2 2 2h18c1.1 0 2 -0.9 2 -2L23 5c0 -1.1 -0.9 -2 -2 -2ZM21 19.01L3 19.01L3 4.99h18v14.02Z",
        )
    }
    val campaign by lazy {
        buildMaterialIcon(
            "Campaign",
            "M18 11v2h4v-2h-4ZM16 17.61c0.96 0.71 2.21 1.65 3.2 2.39c0.4 -0.53 0.8 -1.07 1.2 -1.6c-0.99 -0.74 -2.24 -1.68 -3.2 -2.4c-0.4 0.54 -0.8 1.08 -1.2 1.61ZM20.4 5.6c-0.4 -0.53 -0.8 -1.07 -1.2 -1.6c-0.99 0.74 -2.24 1.68 -3.2 2.4c0.4 0.53 0.8 1.07 1.2 1.6c0.96 -0.72 2.21 -1.65 3.2 -2.4ZM4 9c-1.1 0 -2 0.9 -2 2v2c0 1.1 0.9 2 2 2h1v4h2v-4h1l5 3L13 6L8 9L4 9ZM15.5 12c0 -1.33 -0.58 -2.53 -1.5 -3.35v6.69c0.92 -0.81 1.5 -2.01 1.5 -3.34Z",
        )
    }
    val closedCaption by lazy {
        buildMaterialIcon(
            "ClosedCaption",
            "M19 4L5 4c-1.11 0 -2 0.9 -2 2v12c0 1.1 0.89 2 2 2h14c1.1 0 2 -0.9 2 -2L21 6c0 -1.1 -0.9 -2 -2 -2ZM11 11L9.5 11v-0.5h-2v3h2L9.5 13L11 13v1c0 0.55 -0.45 1 -1 1L7 15c-0.55 0 -1 -0.45 -1 -1v-4c0 -0.55 0.45 -1 1 -1h3c0.55 0 1 0.45 1 1v1ZM18 11h-1.5v-0.5h-2v3h2L16.5 13L18 13v1c0 0.55 -0.45 1 -1 1h-3c-0.55 0 -1 -0.45 -1 -1v-4c0 -0.55 0.45 -1 1 -1h3c0.55 0 1 0.45 1 1v1Z",
        )
    }
    val contentCopy by lazy {
        buildMaterialIcon(
            "ContentCopy",
            "M16 1L4 1c-1.1 0 -2 0.9 -2 2v14h2L4 3h12L16 1ZM19 5L8 5c-1.1 0 -2 0.9 -2 2v14c0 1.1 0.9 2 2 2h11c1.1 0 2 -0.9 2 -2L21 7c0 -1.1 -0.9 -2 -2 -2ZM19 21L8 21L8 7h11v14Z",
        )
    }
    val contentPaste by lazy {
        buildMaterialIcon(
            "ContentPaste",
            "M19 2h-4.18C14.4 0.84 13.3 0 12 0c-1.3 0 -2.4 0.84 -2.82 2L5 2c-1.1 0 -2 0.9 -2 2v16c0 1.1 0.9 2 2 2h14c1.1 0 2 -0.9 2 -2L21 4c0 -1.1 -0.9 -2 -2 -2ZM12 2c0.55 0 1 0.45 1 1s-0.45 1 -1 1s-1 -0.45 -1 -1s0.45 -1 1 -1ZM19 20L5 20L5 4h2v3h10L17 4h2v16Z",
        )
    }
    val createNewFolder by lazy {
        buildMaterialIcon(
            "CreateNewFolder",
            "M20 6h-8l-2 -2L4 4c-1.11 0 -1.99 0.89 -1.99 2L2 18c0 1.11 0.89 2 2 2h16c1.11 0 2 -0.89 2 -2L22 8c0 -1.11 -0.89 -2 -2 -2ZM19 14h-3v3h-2v-3h-3v-2h3L14 9h2v3h3v2Z",
        )
    }
    val creditCard by lazy {
        buildMaterialIcon(
            "CreditCard",
            "M20 4L4 4c-1.11 0 -1.99 0.89 -1.99 2L2 18c0 1.11 0.89 2 2 2h16c1.11 0 2 -0.89 2 -2L22 6c0 -1.11 -0.89 -2 -2 -2ZM20 18L4 18v-6h16v6ZM20 8L4 8L4 6h16v2Z",
        )
    }
    val deleteOutline by lazy {
        buildMaterialIcon(
            "DeleteOutline",
            "M6 19c0 1.1 0.9 2 2 2h8c1.1 0 2 -0.9 2 -2L18 7L6 7v12ZM8 9h8v10L8 19L8 9ZM15.5 4l-1 -1h-5l-1 1L5 4v2h14L19 4Z",
        )
    }
    val download by lazy {
        buildMaterialIcon(
            "Download",
            "M5 20h14v-2H5V20ZM19 9h-4V3H9v6H5l7 7L19 9Z",
        )
    }
    val equalizer by lazy {
        buildMaterialIcon(
            "Equalizer",
            "M10 20h4L14 4h-4v16ZM4 20h4v-8L4 12v8ZM16 9v11h4L20 9h-4Z",
        )
    }
    val forward10 by lazy {
        buildMaterialIcon(
            "Forward10",
            "M18 13c0 3.31 -2.69 6 -6 6s-6 -2.69 -6 -6s2.69 -6 6 -6v4l5 -5l-5 -5v4c-4.42 0 -8 3.58 -8 8c0 4.42 3.58 8 8 8s8 -3.58 8 -8H18Z",
            "M10.86 15.94l0 -4.27l-0.09 0l-1.77 0.63l0 0.69l1.01 -0.31l0 3.26Z",
            "M12.25 13.44v0.74c0 1.9 1.31 1.82 1.44 1.82c0.14 0 1.44 0.09 1.44 -1.82v-0.74c0 -1.9 -1.31 -1.82 -1.44 -1.82C13.55 11.62 12.25 11.53 12.25 13.44ZM14.29 13.32v0.97c0 0.77 -0.21 1.03 -0.59 1.03c-0.38 0 -0.6 -0.26 -0.6 -1.03v-0.97c0 -0.75 0.22 -1.01 0.59 -1.01C14.07 12.3 14.29 12.57 14.29 13.32Z",
        )
    }
    val fullscreen by lazy {
        buildMaterialIcon(
            "Fullscreen",
            "M7 14L5 14v5h5v-2L7 17v-3ZM5 10h2L7 7h3L10 5L5 5v5ZM17 17h-3v2h5v-5h-2v3ZM14 5v2h3v3h2L19 5h-5Z",
        )
    }
    val fullscreenExit by lazy {
        buildMaterialIcon(
            "FullscreenExit",
            "M5 16h3v3h2v-5L5 14v2ZM8 8L5 8v2h5L10 5L8 5v3ZM14 19h2v-3h3v-2h-5v5ZM16 8L16 5h-2v5h5L19 8h-3Z",
        )
    }
    val headphones by lazy {
        buildMaterialIcon(
            "Headphones",
            "M12 3c-4.97 0 -9 4.03 -9 9v7c0 1.1 0.9 2 2 2h4v-8H5v-1c0 -3.87 3.13 -7 7 -7s7 3.13 7 7v1h-4v8h4c1.1 0 2 -0.9 2 -2v-7C21 7.03 16.97 3 12 3Z",
        )
    }
    val link by lazy {
        buildMaterialIcon(
            "Link",
            "M3.9 12c0 -1.71 1.39 -3.1 3.1 -3.1h4L11 7L7 7c-2.76 0 -5 2.24 -5 5s2.24 5 5 5h4v-1.9L7 15.1c-1.71 0 -3.1 -1.39 -3.1 -3.1ZM8 13h8v-2L8 11v2ZM17 7h-4v1.9h4c1.71 0 3.1 1.39 3.1 3.1s-1.39 3.1 -3.1 3.1h-4L13 17h4c2.76 0 5 -2.24 5 -5s-2.24 -5 -5 -5Z",
        )
    }
    val lockOpen by lazy {
        buildMaterialIcon(
            "LockOpen",
            "M12 17c1.1 0 2 -0.9 2 -2s-0.9 -2 -2 -2s-2 0.9 -2 2s0.9 2 2 2ZM18 8h-1L17 6c0 -2.76 -2.24 -5 -5 -5S7 3.24 7 6h1.9c0 -1.71 1.39 -3.1 3.1 -3.1c1.71 0 3.1 1.39 3.1 3.1v2L6 8c-1.1 0 -2 0.9 -2 2v10c0 1.1 0.9 2 2 2h12c1.1 0 2 -0.9 2 -2L20 10c0 -1.1 -0.9 -2 -2 -2ZM18 20L6 20L6 10h12v10Z",
        )
    }
    val movie by lazy {
        buildMaterialIcon(
            "Movie",
            "M18 4l2 4h-3l-2 -4h-2l2 4h-3l-2 -4H8l2 4H7L5 4H4c-1.1 0 -1.99 0.9 -1.99 2L2 18c0 1.1 0.9 2 2 2h16c1.1 0 2 -0.9 2 -2V4h-4Z",
        )
    }
    val pause by lazy {
        buildMaterialIcon(
            "Pause",
            "M6 19h4L10 5L6 5v14ZM14 5v14h4L18 5h-4Z",
        )
    }
    val repeat by lazy {
        buildMaterialIcon(
            "Repeat",
            "M7 7h10v3l4 -4l-4 -4v3L5 5v6h2L7 7ZM17 17L7 17v-3l-4 4l4 4v-3h12v-6h-2v4Z",
        )
    }
    val repeatOne by lazy {
        buildMaterialIcon(
            "RepeatOne",
            "M7 7h10v3l4 -4l-4 -4v3L5 5v6h2L7 7ZM17 17L7 17v-3l-4 4l4 4v-3h12v-6h-2v4ZM13 15L13 9h-1l-2 1v1h1.5v4L13 15Z",
        )
    }
    val replay10 by lazy {
        buildMaterialIcon(
            "Replay10",
            "M11.99 5V1l-5 5l5 5V7c3.31 0 6 2.69 6 6s-2.69 6 -6 6s-6 -2.69 -6 -6h-2c0 4.42 3.58 8 8 8s8 -3.58 8 -8S16.41 5 11.99 5Z",
            "M10.89 16h-0.85v-3.26l-1.01 0.31v-0.69l1.77 -0.63h0.09V16Z",
            "M15.17 14.24c0 0.32 -0.03 0.6 -0.1 0.82s-0.17 0.42 -0.29 0.57s-0.28 0.26 -0.45 0.33s-0.37 0.1 -0.59 0.1s-0.41 -0.03 -0.59 -0.1s-0.33 -0.18 -0.46 -0.33s-0.23 -0.34 -0.3 -0.57s-0.11 -0.5 -0.11 -0.82V13.5c0 -0.32 0.03 -0.6 0.1 -0.82s0.17 -0.42 0.29 -0.57s0.28 -0.26 0.45 -0.33s0.37 -0.1 0.59 -0.1s0.41 0.03 0.59 0.1c0.18 0.07 0.33 0.18 0.46 0.33s0.23 0.34 0.3 0.57s0.11 0.5 0.11 0.82V14.24ZM14.32 13.38c0 -0.19 -0.01 -0.35 -0.04 -0.48s-0.07 -0.23 -0.12 -0.31s-0.11 -0.14 -0.19 -0.17s-0.16 -0.05 -0.25 -0.05s-0.18 0.02 -0.25 0.05s-0.14 0.09 -0.19 0.17s-0.09 0.18 -0.12 0.31s-0.04 0.29 -0.04 0.48v0.97c0 0.19 0.01 0.35 0.04 0.48s0.07 0.24 0.12 0.32s0.11 0.14 0.19 0.17s0.16 0.05 0.25 0.05s0.18 -0.02 0.25 -0.05s0.14 -0.09 0.19 -0.17s0.09 -0.19 0.11 -0.32s0.04 -0.29 0.04 -0.48V13.38Z",
        )
    }
    val save by lazy {
        buildMaterialIcon(
            "Save",
            "M17 3L5 3c-1.11 0 -2 0.9 -2 2v14c0 1.1 0.89 2 2 2h14c1.1 0 2 -0.9 2 -2L21 7l-4 -4ZM12 19c-1.66 0 -3 -1.34 -3 -3s1.34 -3 3 -3s3 1.34 3 3s-1.34 3 -3 3ZM15 9L5 9L5 5h10v4Z",
        )
    }
    val screenRotation by lazy {
        buildMaterialIcon(
            "ScreenRotation",
            "M16.48 2.52c3.27 1.55 5.61 4.72 5.97 8.48h1.5C23.44 4.84 18.29 0 12 0l-0.66 0.03l3.81 3.81l1.33 -1.32ZM10.23 1.75c-0.59 -0.59 -1.54 -0.59 -2.12 0L1.75 8.11c-0.59 0.59 -0.59 1.54 0 2.12l12.02 12.02c0.59 0.59 1.54 0.59 2.12 0l6.36 -6.36c0.59 -0.59 0.59 -1.54 0 -2.12L10.23 1.75ZM14.83 21.19L2.81 9.17l6.36 -6.36l12.02 12.02l-6.36 6.36ZM7.52 21.48C4.25 19.94 1.91 16.76 1.55 13L0.05 13C0.56 19.16 5.71 24 12 24l0.66 -0.03l-3.81 -3.81l-1.33 1.32Z",
        )
    }
    val skipNext by lazy {
        buildMaterialIcon(
            "SkipNext",
            "M6 18l8.5 -6L6 6v12ZM16 6v12h2V6h-2Z",
        )
    }
    val skipPrevious by lazy {
        buildMaterialIcon(
            "SkipPrevious",
            "M6 6h2v12L6 18ZM9.5 12l8.5 6L18 6Z",
        )
    }
    val sms by lazy {
        buildMaterialIcon(
            "Sms",
            "M20 2L4 2c-1.1 0 -1.99 0.9 -1.99 2L2 22l4 -4h14c1.1 0 2 -0.9 2 -2L22 4c0 -1.1 -0.9 -2 -2 -2ZM9 11L7 11L7 9h2v2ZM13 11h-2L11 9h2v2ZM17 11h-2L15 9h2v2Z",
        )
    }
    val speed by lazy {
        buildMaterialIcon(
            "Speed",
            "M20.38 8.57l-1.23 1.85a8 8 0 0 1 -0.22 7.58L5.07 18A8 8 0 0 1 15.58 6.85l1.85 -1.23A10 10 0 0 0 3.35 19a2 2 0 0 0 1.72 1h13.85a2 2 0 0 0 1.74 -1a10 10 0 0 0 -0.27 -10.44ZM10.59 15.41a2 2 0 0 0 2.83 0l5.66 -8.49l-8.49 5.66a2 2 0 0 0 0 2.83Z",
        )
    }
    val systemUpdate by lazy {
        buildMaterialIcon(
            "SystemUpdate",
            "M17 1.01L7 1c-1.1 0 -2 0.9 -2 2v18c0 1.1 0.9 2 2 2h10c1.1 0 2 -0.9 2 -2L19 3c0 -1.1 -0.9 -1.99 -2 -1.99ZM17 19L7 19L7 5h10v14ZM16 13h-3L13 8h-2v5L8 13l4 4l4 -4Z",
        )
    }
    val terminal by lazy {
        buildMaterialIcon(
            "Terminal",
            "M20 4H4C2.89 4 2 4.9 2 6v12c0 1.1 0.89 2 2 2h16c1.1 0 2 -0.9 2 -2V6C22 4.9 21.11 4 20 4ZM20 18H4V8h16V18ZM18 17h-6v-2h6V17ZM7.5 17l-1.41 -1.41L8.67 13l-2.59 -2.59L7.5 9l4 4L7.5 17Z",
        )
    }
    val timer by lazy {
        buildMaterialIcon(
            "Timer",
            "M9 1h6v2h-6Z",
            "M19.03 7.39l1.42 -1.42c-0.43 -0.51 -0.9 -0.99 -1.41 -1.41l-1.42 1.42C16.07 4.74 14.12 4 12 4c-4.97 0 -9 4.03 -9 9c0 4.97 4.02 9 9 9s9 -4.03 9 -9C21 10.88 20.26 8.93 19.03 7.39ZM13 14h-2V8h2V14Z",
        )
    }
    val videoLibrary by lazy {
        buildMaterialIcon(
            "VideoLibrary",
            "M4 6L2 6v14c0 1.1 0.9 2 2 2h14v-2L4 20L4 6ZM20 2L8 2c-1.1 0 -2 0.9 -2 2v12c0 1.1 0.9 2 2 2h12c1.1 0 2 -0.9 2 -2L22 4c0 -1.1 -0.9 -2 -2 -2ZM12 14.5v-9l6 4.5l-6 4.5Z",
        )
    }
    val visibility by lazy {
        buildMaterialIcon(
            "Visibility",
            "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27 -3.11 11 -7.5c-1.73 -4.39 -6 -7.5 -11 -7.5ZM12 17c-2.76 0 -5 -2.24 -5 -5s2.24 -5 5 -5s5 2.24 5 5s-2.24 5 -5 5ZM12 9c-1.66 0 -3 1.34 -3 3s1.34 3 3 3s3 -1.34 3 -3s-1.34 -3 -3 -3Z",
        )
    }
    val visibilityOff by lazy {
        buildMaterialIcon(
            "VisibilityOff",
            "M12 7c2.76 0 5 2.24 5 5c0 0.65 -0.13 1.26 -0.36 1.83l2.92 2.92c1.51 -1.26 2.7 -2.89 3.43 -4.75c-1.73 -4.39 -6 -7.5 -11 -7.5c-1.4 0 -2.74 0.25 -3.98 0.7l2.16 2.16C10.74 7.13 11.35 7 12 7ZM2 4.27l2.28 2.28l0.46 0.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5c1.55 0 3.03 -0.3 4.38 -0.84l0.42 0.42L19.73 22L21 20.73L3.27 3L2 4.27ZM7.53 9.8l1.55 1.55c-0.05 0.21 -0.08 0.43 -0.08 0.65c0 1.66 1.34 3 3 3c0.22 0 0.44 -0.03 0.65 -0.08l1.55 1.55c-0.67 0.33 -1.41 0.53 -2.2 0.53c-2.76 0 -5 -2.24 -5 -5c0 -0.79 0.2 -1.53 0.53 -2.2ZM11.84 9.02l3.15 3.15l0.02 -0.16c0 -1.66 -1.34 -3 -3 -3l-0.17 0.01Z",
        )
    }
    val wbSunny by lazy {
        buildMaterialIcon(
            "WbSunny",
            "M6.76 4.84l-1.8 -1.79l-1.41 1.41l1.79 1.79l1.42 -1.41ZM4 10.5L1 10.5v2h3v-2ZM13 0.55h-2L11 3.5h2L13 0.55ZM20.45 4.46l-1.41 -1.41l-1.79 1.79l1.41 1.41l1.79 -1.79ZM17.24 18.16l1.79 1.8l1.41 -1.41l-1.8 -1.79l-1.4 1.4ZM20 10.5v2h3v-2h-3ZM12 5.5c-3.31 0 -6 2.69 -6 6s2.69 6 6 6s6 -2.69 6 -6s-2.69 -6 -6 -6ZM11 22.45h2L13 19.5h-2v2.95ZM3.55 18.54l1.41 1.41l1.79 -1.8l-1.41 -1.41l-1.79 1.8Z",
        )
    }
    val autoAwesome by lazy {
        buildMaterialIcon(
            "AutoAwesome",
            "M19 9l1.25 -2.75l2.75 -1.25l-2.75 -1.25l-1.25 -2.75l-1.25 2.75l-2.75 1.25l2.75 1.25Z",
            "M19 15l-1.25 2.75l-2.75 1.25l2.75 1.25l1.25 2.75l1.25 -2.75l2.75 -1.25l-2.75 -1.25Z",
            "M11.5 9.5L9 4L6.5 9.5L1 12l5.5 2.5L9 20l2.5 -5.5L17 12L11.5 9.5ZM9.99 12.99L9 15.17l-0.99 -2.18L5.83 12l2.18 -0.99L9 8.83l0.99 2.18L12.17 12L9.99 12.99Z",
        )
    }
    val cloudUpload by lazy {
        buildMaterialIcon(
            "CloudUpload",
            "M19.35 10.04C18.67 6.59 15.64 4 12 4C9.11 4 6.6 5.64 5.35 8.04C2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6 6h13c2.76 0 5 -2.24 5 -5c0 -2.64 -2.05 -4.78 -4.65 -4.96ZM19 18H6c-2.21 0 -4 -1.79 -4 -4c0 -2.05 1.53 -3.76 3.56 -3.97l1.07 -0.11l0.5 -0.95C8.08 7.14 9.94 6 12 6c2.62 0 4.88 1.86 5.39 4.43l0.3 1.5l1.53 0.11c1.56 0.1 2.78 1.41 2.78 2.96c0 1.65 -1.35 3 -3 3ZM8 13h2.55v3h2.9v-3H16l-4 -4Z",
        )
    }
    val group by lazy {
        buildMaterialIcon(
            "Group",
            "M9 13.75c-2.34 0 -7 1.17 -7 3.5L2 19h14v-1.75c0 -2.33 -4.66 -3.5 -7 -3.5ZM4.34 17c0.84 -0.58 2.87 -1.25 4.66 -1.25s3.82 0.67 4.66 1.25L4.34 17ZM9 12c1.93 0 3.5 -1.57 3.5 -3.5S10.93 5 9 5S5.5 6.57 5.5 8.5S7.07 12 9 12ZM9 7c0.83 0 1.5 0.67 1.5 1.5S9.83 10 9 10s-1.5 -0.67 -1.5 -1.5S8.17 7 9 7ZM16.04 13.81c1.16 0.84 1.96 1.96 1.96 3.44L18 19h4v-1.75c0 -2.02 -3.5 -3.17 -5.96 -3.44ZM15 12c1.93 0 3.5 -1.57 3.5 -3.5S16.93 5 15 5c-0.54 0 -1.04 0.13 -1.5 0.35c0.63 0.89 1 1.98 1 3.15s-0.37 2.26 -1 3.15c0.46 0.22 0.96 0.35 1.5 0.35Z",
        )
    }
    val verifiedUser by lazy {
        buildMaterialIcon(
            "VerifiedUser",
            "M12 1L3 5v6c0 5.55 3.84 10.74 9 12c5.16 -1.26 9 -6.45 9 -12L21 5l-9 -4ZM19 11c0 4.52 -2.98 8.69 -7 9.93c-4.02 -1.24 -7 -5.41 -7 -9.93L5 6.3l7 -3.11l7 3.11L19 11ZM7.41 11.59L6 13l4 4l8 -8l-1.41 -1.42L10 14.17Z",
        )
    }
    val videocam by lazy {
        buildMaterialIcon(
            "Videocam",
            "M15 8v8H5V8h10m1 -2H4c-0.55 0 -1 0.45 -1 1v10c0 0.55 0.45 1 1 1h12c0.55 0 1 -0.45 1 -1v-3.5l4 4v-11l-4 4V7c0 -0.55 -0.45 -1 -1 -1Z",
        )
    }
}

val Icons.AutoMirrored.Filled.OpenInNew: ImageVector get() = VmIconCache.openInNew
val Icons.AutoMirrored.Filled.VolumeUp: ImageVector get() = VmIconCache.volumeUp
val Icons.Filled.AspectRatio: ImageVector get() = VmIconCache.aspectRatio
val Icons.Filled.Campaign: ImageVector get() = VmIconCache.campaign
val Icons.Filled.ClosedCaption: ImageVector get() = VmIconCache.closedCaption
val Icons.Filled.ContentCopy: ImageVector get() = VmIconCache.contentCopy
val Icons.Filled.ContentPaste: ImageVector get() = VmIconCache.contentPaste
val Icons.Filled.CreateNewFolder: ImageVector get() = VmIconCache.createNewFolder
val Icons.Filled.CreditCard: ImageVector get() = VmIconCache.creditCard
val Icons.Filled.DeleteOutline: ImageVector get() = VmIconCache.deleteOutline
val Icons.Filled.Download: ImageVector get() = VmIconCache.download
val Icons.Filled.Equalizer: ImageVector get() = VmIconCache.equalizer
val Icons.Filled.Forward10: ImageVector get() = VmIconCache.forward10
val Icons.Filled.Fullscreen: ImageVector get() = VmIconCache.fullscreen
val Icons.Filled.FullscreenExit: ImageVector get() = VmIconCache.fullscreenExit
val Icons.Filled.Headphones: ImageVector get() = VmIconCache.headphones
val Icons.Filled.Link: ImageVector get() = VmIconCache.link
val Icons.Filled.LockOpen: ImageVector get() = VmIconCache.lockOpen
val Icons.Filled.Movie: ImageVector get() = VmIconCache.movie
val Icons.Filled.Pause: ImageVector get() = VmIconCache.pause
val Icons.Filled.Repeat: ImageVector get() = VmIconCache.repeat
val Icons.Filled.RepeatOne: ImageVector get() = VmIconCache.repeatOne
val Icons.Filled.Replay10: ImageVector get() = VmIconCache.replay10
val Icons.Filled.Save: ImageVector get() = VmIconCache.save
val Icons.Filled.ScreenRotation: ImageVector get() = VmIconCache.screenRotation
val Icons.Filled.SkipNext: ImageVector get() = VmIconCache.skipNext
val Icons.Filled.SkipPrevious: ImageVector get() = VmIconCache.skipPrevious
val Icons.Filled.Sms: ImageVector get() = VmIconCache.sms
val Icons.Filled.Speed: ImageVector get() = VmIconCache.speed
val Icons.Filled.SystemUpdate: ImageVector get() = VmIconCache.systemUpdate
val Icons.Filled.Terminal: ImageVector get() = VmIconCache.terminal
val Icons.Filled.Timer: ImageVector get() = VmIconCache.timer
val Icons.Filled.VideoLibrary: ImageVector get() = VmIconCache.videoLibrary
val Icons.Filled.Visibility: ImageVector get() = VmIconCache.visibility
val Icons.Filled.VisibilityOff: ImageVector get() = VmIconCache.visibilityOff
val Icons.Filled.WbSunny: ImageVector get() = VmIconCache.wbSunny
val Icons.Outlined.AutoAwesome: ImageVector get() = VmIconCache.autoAwesome
val Icons.Outlined.CloudUpload: ImageVector get() = VmIconCache.cloudUpload
val Icons.Outlined.Group: ImageVector get() = VmIconCache.group
val Icons.Outlined.VerifiedUser: ImageVector get() = VmIconCache.verifiedUser
val Icons.Outlined.Videocam: ImageVector get() = VmIconCache.videocam
