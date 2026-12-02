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

/** The design style in use (from Settings → Appearance → Style). */
val LocalStyle = androidx.compose.runtime.staticCompositionLocalOf { com.vitube.music.data.Style.CLASSIC }

/** How round artwork and cards are in each style (Paper and Cassette are squarer). */
fun cornerFactor(style: com.vitube.music.data.Style) = when (style) {
    com.vitube.music.data.Style.PAPER -> 0.2f
    com.vitube.music.data.Style.CASSETTE -> 0.35f
    else -> 1f
}

private fun scheme(dark: Boolean, bg: Long, c1: Long, c2: Long, c3: Long, c4: Long, on: Long, onVar: Long, primary: Long, onPrimary: Long, primaryContainer: Long, onPrimaryContainer: Long, secondary: Long, outline: Long) =
    if (dark) darkColorScheme(
        primary = Color(primary), onPrimary = Color(onPrimary), primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
        secondary = Color(secondary), background = Color(bg), onBackground = Color(on), surface = Color(bg), onSurface = Color(on),
        surfaceVariant = Color(c3), onSurfaceVariant = Color(onVar), surfaceContainerLowest = Color(bg), surfaceContainerLow = Color(c1),
        surfaceContainer = Color(c2), surfaceContainerHigh = Color(c3), surfaceContainerHighest = Color(c4), outline = Color(outline), outlineVariant = Color(c4),
    ) else lightColorScheme(
        primary = Color(primary), onPrimary = Color(onPrimary), primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
        secondary = Color(secondary), background = Color(bg), onBackground = Color(on), surface = Color(bg), onSurface = Color(on),
        surfaceVariant = Color(c3), onSurfaceVariant = Color(onVar), surfaceContainerLowest = Color(bg), surfaceContainerLow = Color(c1),
        surfaceContainer = Color(c2), surfaceContainerHigh = Color(c3), surfaceContainerHighest = Color(c4), outline = Color(outline), outlineVariant = Color(c4),
    )

private val VinylLight = scheme(false, 0xFFF4ECDF, 0xFFEEE3D2, 0xFFE8DCC8, 0xFFE1D3BC, 0xFFDACAAF, 0xFF2B1E14, 0xFF6B5845, 0xFFB4532A, 0xFFFFFFFF, 0xFFF2D2BD, 0xFF4A1F0C, 0xFF7A5230, 0xFFC9B79E)
private val VinylDark = scheme(true, 0xFF17120E, 0xFF1F1914, 0xFF251E18, 0xFF2C241D, 0xFF342B22, 0xFFF1E6D6, 0xFFBBA88F, 0xFFE3975F, 0xFF2B1407, 0xFF5A2E17, 0xFFF8D9C2, 0xFFC9A27A, 0xFF5C4B3A)
private val CassetteLight = scheme(false, 0xFFF1E7D0, 0xFFEADDC0, 0xFFE3D4B3, 0xFFDBC9A3, 0xFFD2BE94, 0xFF2A1A10, 0xFF6A4E36, 0xFFD9541E, 0xFFFFFFFF, 0xFFF6CBB2, 0xFF4A1A05, 0xFF6B3E26, 0xFFBFA884)
private val CassetteDark = scheme(true, 0xFF1B1410, 0xFF241B15, 0xFF2B211A, 0xFF33281F, 0xFF3C2F25, 0xFFF3E6D0, 0xFFC4AC8C, 0xFFF28A3C, 0xFF2A1205, 0xFF5C2A10, 0xFFFFDCC4, 0xFFB98A5E, 0xFF5E4A38)
private val NeonScheme = scheme(true, 0xFF0D0221, 0xFF150533, 0xFF1C0840, 0xFF240B4F, 0xFF2C0E5E, 0xFFF5E9FF, 0xFFB9A3D9, 0xFFFF2E97, 0xFF1A0010, 0xFF4A0D3A, 0xFFFFD6EC, 0xFF00F0FF, 0xFF5B2A8C)
private val PaperLight = scheme(false, 0xFFFAF8F3, 0xFFF3F0E8, 0xFFEEEAE0, 0xFFE8E4D9, 0xFFE2DDD1, 0xFF111111, 0xFF5E5A52, 0xFF111111, 0xFFFFFFFF, 0xFFE6E2D6, 0xFF111111, 0xFF444444, 0xFFCFC9BB)
private val PaperDark = scheme(true, 0xFF0F0F0E, 0xFF171716, 0xFF1D1D1B, 0xFF242422, 0xFF2B2B28, 0xFFF2F0EA, 0xFFA8A49B, 0xFFF2F0EA, 0xFF111111, 0xFF2E2D2A, 0xFFF2F0EA, 0xFFBBBBBB, 0xFF44423D)

private fun typeWith(family: androidx.compose.ui.text.font.FontFamily, weight: FontWeight = FontWeight.Bold) = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontFamily = family, fontWeight = weight),
        headlineLarge = headlineLarge.copy(fontFamily = family, fontWeight = weight),
        headlineMedium = headlineMedium.copy(fontFamily = family, fontWeight = weight),
        headlineSmall = headlineSmall.copy(fontFamily = family, fontWeight = weight),
        titleLarge = titleLarge.copy(fontFamily = family, fontWeight = weight),
        titleMedium = titleMedium.copy(fontFamily = family, fontWeight = FontWeight.SemiBold),
        titleSmall = titleSmall.copy(fontFamily = family, fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontFamily = family, fontWeight = FontWeight.SemiBold),
    )
}

private val SerifType = typeWith(androidx.compose.ui.text.font.FontFamily.Serif)
private val MonoType = typeWith(androidx.compose.ui.text.font.FontFamily.Monospace)

private fun shapes(f: Float) = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape((8 * f).dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape((12 * f).dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape((18 * f).dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape((24 * f).dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape((32 * f).dp),
)

@Composable
fun MusicTheme(mode: ThemeMode, pureBlack: Boolean = false, style: com.vitube.music.data.Style = com.vitube.music.data.Style.CLASSIC, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val classic = if (dark) (if (pureBlack) Black else Dark) else Light
    val colors = when (style) {
        com.vitube.music.data.Style.VINYL -> if (dark) VinylDark else VinylLight
        com.vitube.music.data.Style.CASSETTE -> if (dark) CassetteDark else CassetteLight
        com.vitube.music.data.Style.NEON -> NeonScheme // always dark
        com.vitube.music.data.Style.PAPER -> if (dark) (if (pureBlack) PaperDark.copy(background = Color.Black, surface = Color.Black) else PaperDark) else PaperLight
        else -> classic
    }
    val type = when (style) {
        com.vitube.music.data.Style.VINYL, com.vitube.music.data.Style.PAPER -> SerifType
        com.vitube.music.data.Style.CASSETTE -> MonoType
        else -> Type
    }
    val shapes = if (cornerFactor(style) < 1f) shapes(cornerFactor(style)) else Shapes
    androidx.compose.runtime.CompositionLocalProvider(LocalStyle provides style) {
        MaterialTheme(colorScheme = colors, typography = type, shapes = shapes, content = content)
    }
}
