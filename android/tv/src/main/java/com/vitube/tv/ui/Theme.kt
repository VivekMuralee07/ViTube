package com.vitube.tv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vitube.tv.R

val Violet = Color(0xFF8B5CF6)
val PinkC = Color(0xFFEC4899)
val Brand = listOf(Violet, PinkC)

@kotlin.OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun outfit(w: Int) = Font(R.font.outfit, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
val Outfit = FontFamily(outfit(400), outfit(600), outfit(700), outfit(800))

private val Colors = darkColorScheme(
    primary = Color(0xFFB794FF), onPrimary = Color(0xFF1B0B3A),
    primaryContainer = Color(0xFF3B2470), onPrimaryContainer = Color(0xFFE9DDFF),
    secondary = PinkC,
    background = Color(0xFF0F0F12), onBackground = Color(0xFFF2F2F6),
    surface = Color(0xFF0F0F12), onSurface = Color(0xFFF2F2F6),
    surfaceVariant = Color(0xFF26262E), onSurfaceVariant = Color(0xFFB4B4C2),
    surfaceContainer = Color(0xFF1B1B21), surfaceContainerHigh = Color(0xFF22222A), surfaceContainerHighest = Color(0xFF2A2A33),
)

/** Larger than phone sizes: TVs are read from the sofa. */
private val Type = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold, fontSize = 40.sp, lineHeight = 46.sp),
        headlineLarge = headlineLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 42.sp),
        headlineMedium = headlineMedium.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 38.sp),
        headlineSmall = headlineSmall.copy(fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 32.sp),
        titleLarge = titleLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
        titleMedium = titleMedium.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
        titleSmall = titleSmall.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
        bodyLarge = bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
        bodyMedium = bodyMedium.copy(fontSize = 16.sp, lineHeight = 22.sp),
        bodySmall = bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = labelLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    )
}

/** Always dark: TVs are usually watched in dim rooms. */
@Composable
fun TvTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, typography = Type) {
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Colors.onBackground, content = content)
}
