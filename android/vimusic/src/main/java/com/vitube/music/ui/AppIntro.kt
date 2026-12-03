package com.vitube.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shown once per app start (not again on rotation or when coming back to the app). */
object Intro { var shown = false }

/**
 * The opening animation: the logo pops in, the app name types itself out and a loading line
 * fills, then everything fades into the app (about a second). The app loads underneath meanwhile.
 */
@Composable
fun AppIntro(logo: Int, parts: List<Pair<String, Color>>, font: FontFamily, accent: List<Color>, scale: Float = 1f, onDone: () -> Unit) {
    val pop = remember { Animatable(0f) }
    val reveal = remember { Animatable(0f) }
    val line = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        launch { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 320f)) }
        launch { delay(160); reveal.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) }
        launch { delay(120); line.animateTo(1f, tween(880, easing = LinearOutSlowInEasing)) }
        delay(1050)
        fade.animateTo(0f, tween(300))
        onDone()
    }
    val count = parts.sumOf { it.first.length }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }.background(Color(0xFF0B0B10))
            // Swallow touches while it's on screen.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painterResource(logo), null,
                Modifier.size(104.dp * scale).graphicsLayer {
                    val s = 0.35f + 0.65f * pop.value
                    scaleX = s; scaleY = s; alpha = pop.value.coerceIn(0f, 1f); rotationZ = (1f - pop.value) * -12f
                },
            )
            Spacer(Modifier.height(20.dp * scale))
            Row {
                var i = 0
                parts.forEach { (text, color) ->
                    text.forEach { ch ->
                        val p = (reveal.value * (count + 3) - i++).coerceIn(0f, 1f)
                        Text(
                            ch.toString(), color = color, fontFamily = font, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp * scale,
                            modifier = Modifier.graphicsLayer { alpha = p; translationY = (1f - p) * 18.dp.toPx() },
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp * scale))
            Box(Modifier.width(150.dp * scale).height(4.dp * scale).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(line.value).clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(accent)))
            }
        }
    }
}
