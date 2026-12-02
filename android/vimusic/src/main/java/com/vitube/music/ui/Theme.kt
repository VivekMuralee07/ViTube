package com.vitube.music.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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

@kotlin.OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun outfit(weight: Int) = androidx.compose.ui.text.font.Font(
    com.vitube.music.R.font.outfit, FontWeight(weight),
    variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(weight)),
)

/** Outfit (SIL Open Font License): a rounded geometric face for headings and titles. */
val Outfit = androidx.compose.ui.text.font.FontFamily(outfit(400), outfit(500), outfit(600), outfit(700), outfit(800))

private val Type = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold),
        headlineLarge = headlineLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold),
        headlineMedium = headlineMedium.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold),
        headlineSmall = headlineSmall.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold),
        titleLarge = titleLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold),
        titleSmall = titleSmall.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold),
    )
}

/** Softer, rounder cards and sheets. */
private val Shapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
)

/** Dark colours with see-through surfaces, for panels drawn over artwork. */
val PanelScheme get() = Dark.copy(background = Color.Transparent, surface = Color.Transparent)

private val Black = Dark.copy(
    background = Color.Black, surface = Color.Black,
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A0A0C),
    surfaceContainer = Color(0xFF0F0F12), surfaceContainerHigh = Color(0xFF16151A), surfaceContainerHighest = Color(0xFF1E1D23),
)

@Composable
fun MusicTheme(mode: ThemeMode, pureBlack: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    MaterialTheme(colorScheme = if (dark) (if (pureBlack) Black else Dark) else Light, typography = Type, shapes = Shapes, content = content)
}
