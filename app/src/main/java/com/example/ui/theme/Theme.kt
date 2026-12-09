package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val VmDarkColorScheme = darkColorScheme(
    primary = VmEmeraldBright,
    onPrimary = VmForestBg,
    primaryContainer = VmForestBubbleOut,
    onPrimaryContainer = DarkOnSurface,
    secondary = PortalIndigo,
    onSecondary = Color.White,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = DarkOnSurface,
    tertiary = AirtelRed,
    onTertiary = Color.White,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    error = PortalRose,
    onError = Color.White,
)

private val VmLightColorScheme = lightColorScheme(
    primary = VmEmerald,
    onPrimary = Color.White,
    primaryContainer = VmEmeraldBubbleOutLight,
    onPrimaryContainer = VmEmeraldDark,
    secondary = PortalIndigo,
    onSecondary = Color.White,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = LightOnSurface,
    tertiary = AirtelRed,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    error = AirtelRedDark,
    onError = Color.White,
)

private val VmAuthDarkColorScheme = darkColorScheme(
    primary = AuthCrimsonPrimary,
    onPrimary = Color.White,
    primaryContainer = AuthCrimsonBgTop,
    onPrimaryContainer = AuthTextPrimary,
    secondary = AuthCrimsonAccent,
    onSecondary = Color.White,
    secondaryContainer = AuthCardSurfaceVariant,
    onSecondaryContainer = AuthTextPrimary,
    tertiary = AuthCrimsonBgBottom,
    onTertiary = AuthTextPrimary,
    background = AuthObsidianBg,
    onBackground = AuthTextPrimary,
    surface = AuthCardSurface,
    onSurface = AuthTextPrimary,
    surfaceVariant = AuthCardSurfaceVariant,
    onSurfaceVariant = AuthTextMuted,
    outline = AuthCrimsonBorder,
    error = PortalRose,
    onError = Color.White,
)

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("VM Light Green"),
    DARK("VM Forest Dark"),
}

@Composable
fun VmChatTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (useDark) VmDarkColorScheme else VmLightColorScheme,
        typography = Typography,
        content = content,
    )
}

@Composable
fun VmAuthTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = VmAuthDarkColorScheme,
        typography = Typography,
        content = content,
    )
}

