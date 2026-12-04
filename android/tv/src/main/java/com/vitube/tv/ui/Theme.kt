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

/** Compact sizes: big screen, but the text shouldn't shout. */
private val Type = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 36.sp),
        headlineLarge = headlineLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, lineHeight = 32.sp),
        headlineMedium = headlineMedium.copy(fontFamily = Outfit, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, lineHeight = 28.sp),
        headlineSmall = headlineSmall.copy(fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 24.sp),
        titleLarge = titleLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp),
        titleMedium = titleMedium.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp),
        titleSmall = titleSmall.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 17.sp),
        bodyLarge = bodyLarge.copy(fontSize = 14.sp, lineHeight = 20.sp),
        bodyMedium = bodyMedium.copy(fontSize = 12.sp, lineHeight = 17.sp),
        bodySmall = bodySmall.copy(fontSize = 11.sp, lineHeight = 15.sp),
        labelLarge = labelLarge.copy(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp),
    )
}

/** Always dark: TVs are usually watched in dim rooms. */
@Composable
fun TvTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, typography = Type) {
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Colors.onBackground, content = content)
}
