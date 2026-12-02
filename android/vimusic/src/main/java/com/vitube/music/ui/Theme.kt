package com.vitube.music.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.vitube.music.data.ThemeMode

val Pink = Color(0xFFEC4899)
val Orange = Color(0xFFF97316)
val Brand = listOf(Pink, Orange)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF6FAE), onPrimary = Color.White,
    primaryContainer = Color(0xFF5A1638), onPrimaryContainer = Color(0xFFFFD8E8),
    secondary = Orange,
    background = Color(0xFF0B0B10), onBackground = Color(0xFFF3F1F6),
    surface = Color(0xFF0B0B10), onSurface = Color(0xFFF3F1F6),
    surfaceVariant = Color(0xFF24222B), onSurfaceVariant = Color(0xFFB9B5C3),
    surfaceContainerLowest = Color(0xFF0B0B10), surfaceContainerLow = Color(0xFF131218),
    surfaceContainer = Color(0xFF18171E), surfaceContainerHigh = Color(0xFF201E27), surfaceContainerHighest = Color(0xFF292731),
    outline = Color(0xFF4A4756), outlineVariant = Color(0xFF2D2B34),
)

private val Light = lightColorScheme(
    primary = Color(0xFFD02674), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD8E8), onPrimaryContainer = Color(0xFF5A1638),
    secondary = Orange,
    background = Color(0xFFFBF8FA), onBackground = Color(0xFF16141A),
    surface = Color(0xFFFBF8FA), onSurface = Color(0xFF16141A),
    surfaceVariant = Color(0xFFEFE9EE), onSurfaceVariant = Color(0xFF534D58),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F0F4),
    surfaceContainer = Color(0xFFF0EAEF), surfaceContainerHigh = Color(0xFFEAE3E9), surfaceContainerHighest = Color(0xFFE4DDE3),
    outline = Color(0xFFBDB4BD), outlineVariant = Color(0xFFE0D8DF),
)

private val Type = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun MusicTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}
