package com.vitube.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitube.app.data.AppSettings
import com.vitube.app.data.ThemeMode

@Composable
fun isDark(settings: AppSettings): Boolean = when (settings.theme) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

private fun accentScheme(accent: Color, dark: Boolean, pureBlack: Boolean): ColorScheme {
    val secondary = lerp(accent, Color(0xFFEC4899), 0.45f)
    return if (dark) {
        val bg = if (pureBlack) Color.Black else Color(0xFF0F0F12)
        val surface = if (pureBlack) Color.Black else Color(0xFF131318)
        darkColorScheme(
            primary = lerp(accent, Color.White, 0.18f),
            onPrimary = Color.White,
            primaryContainer = lerp(accent, Color.Black, 0.55f),
            onPrimaryContainer = lerp(accent, Color.White, 0.8f),
            secondary = secondary,
            secondaryContainer = lerp(accent, Color(0xFF1E1E25), 0.75f),
            onSecondaryContainer = Color(0xFFF2F2F6),
            background = bg,
            onBackground = Color(0xFFF2F2F6),
            surface = surface,
            onSurface = Color(0xFFF2F2F6),
            surfaceVariant = Color(0xFF26262E),
            onSurfaceVariant = Color(0xFFB4B4C2),
            surfaceContainerLowest = bg,
            surfaceContainerLow = if (pureBlack) Color(0xFF0A0A0C) else Color(0xFF16161B),
            surfaceContainer = if (pureBlack) Color(0xFF111114) else Color(0xFF1B1B21),
            surfaceContainerHigh = Color(0xFF22222A),
            surfaceContainerHighest = Color(0xFF2A2A33),
            outline = Color(0xFF4A4A57),
            outlineVariant = Color(0xFF2E2E37),
        )
    } else {
        lightColorScheme(
            primary = lerp(accent, Color.Black, 0.12f),
            onPrimary = Color.White,
            primaryContainer = lerp(accent, Color.White, 0.82f),
            onPrimaryContainer = lerp(accent, Color.Black, 0.6f),
            secondary = secondary,
            secondaryContainer = lerp(accent, Color.White, 0.88f),
            onSecondaryContainer = Color(0xFF121218),
            background = Color(0xFFF7F7FA),
            onBackground = Color(0xFF121218),
            surface = Color(0xFFF7F7FA),
            onSurface = Color(0xFF121218),
            surfaceVariant = Color(0xFFE9E9F0),
            onSurfaceVariant = Color(0xFF4B4B5A),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF2F2F6),
            surfaceContainer = Color(0xFFEDEDF2),
            surfaceContainerHigh = Color(0xFFE7E7EE),
            surfaceContainerHighest = Color(0xFFE1E1E9),
            outline = Color(0xFFB9B9C6),
            outlineVariant = Color(0xFFDCDCE5),
        )
    }
}

@kotlin.OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun outfit(weight: Int) = androidx.compose.ui.text.font.Font(
    com.vitube.app.R.font.outfit, FontWeight(weight),
    variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(weight)),
)

/** Outfit (SIL Open Font License): the rounded heading face shared with ViMusic. */
val Outfit = androidx.compose.ui.text.font.FontFamily(outfit(400), outfit(500), outfit(600), outfit(700), outfit(800))

private val AppTypography = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold),
        headlineMedium = headlineMedium.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold),
        headlineSmall = headlineSmall.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp),
        titleLarge = titleLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold),
        titleSmall = titleSmall.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold),
    )
}

/** Softer, rounder cards and sheets (same as ViMusic). */
private val AppShapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
)

@Composable
fun ViTubeTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = isDark(settings)
    val context = LocalContext.current
    var scheme = if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else accentScheme(Color(settings.accent.argb), dark, settings.pureBlack)
    if (dark && settings.pureBlack) scheme = scheme.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black)
    MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
}

val BrandGradient = listOf(Color(0xFF8B5CF6), Color(0xFFEC4899))
