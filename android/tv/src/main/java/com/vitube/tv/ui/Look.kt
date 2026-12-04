package com.vitube.tv.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vitube.app.data.Video
import com.vitube.tv.player.TvPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The card the remote is on (Home shows it big at the top). */
object Spotlight {
    var video by mutableStateOf<Video?>(null)
}

/** Colour taken from the selected thumbnail or the playing video: tints the background, focus glow and progress bar. */
object Accent {
    val default = Color(0xFF8B5CF6)
    var color by mutableStateOf(default)
    private val cache = HashMap<String, Color>()

    /** A vivid colour from the video's thumbnail. */
    suspend fun of(context: Context, video: Video): Color? = cache[video.id] ?: withContext(Dispatchers.IO) {
        runCatching {
            val req = coil3.request.ImageRequest.Builder(context).data("https://i.ytimg.com/vi/${video.id}/mqdefault.jpg").size(48, 27).build()
            val img = (coil3.SingletonImageLoader.get(context).execute(req) as? coil3.request.SuccessResult)?.image ?: return@runCatching null
            val bmp = Bitmap.createBitmap(img.width, img.height, Bitmap.Config.ARGB_8888).also { b -> img.draw(android.graphics.Canvas(b)) }
            // Average of the most colourful pixels, then made bright enough to glow on black.
            val hsv = FloatArray(3)
            var r = 0.0; var g = 0.0; var b = 0.0; var w = 0.0
            for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
                val c = bmp.getPixel(x, y)
                android.graphics.Color.colorToHSV(c, hsv)
                val weight = (hsv[1] * hsv[2]).toDouble().let { it * it } + 0.001
                r += android.graphics.Color.red(c) * weight; g += android.graphics.Color.green(c) * weight; b += android.graphics.Color.blue(c) * weight; w += weight
            }
            android.graphics.Color.colorToHSV(android.graphics.Color.rgb((r / w).toInt(), (g / w).toInt(), (b / w).toInt()), hsv)
            hsv[1] = hsv[1].coerceIn(0.45f, 0.9f); hsv[2] = 0.88f
            Color(android.graphics.Color.HSVToColor(hsv))
        }.getOrNull()
    }?.also { cache[video.id] = it }
}

/** Keeps [Accent] in step with the playing video, or else the selected card. */
@Composable
fun AccentUpdater() {
    val context = LocalContext.current
    val playing = TvPlayer.now.collectAsState().value?.video
    val target = playing ?: Spotlight.video
    LaunchedEffect(target?.id) {
        val v = target ?: return@LaunchedEffect
        delay(250) // don't recolour on every card while moving quickly
        Accent.of(context, v)?.let { Accent.color = it }
    }
}

@Composable
fun accent(): Color = animateColorAsState(Accent.color, tween(600), label = "accent").value

/** A soft glow of the accent colour behind a screen. */
fun Modifier.accentGlow(color: Color) = this.background(
    Brush.radialGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent), center = Offset(0f, 0f), radius = 1400f),
)

/** Shimmering placeholder row while videos load. */
@Composable
fun SkeletonRow() {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-600f, 1600f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "x")
    val brush = Brush.linearGradient(
        listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.05f)),
        start = Offset(x, 0f), end = Offset(x + 400f, 200f),
    )
    Column(Modifier.padding(start = 48.dp, top = 26.dp)) {
        Box(Modifier.width(220.dp).height(24.dp).clip(RoundedCornerShape(8.dp)).background(brush))
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            repeat(4) {
                Column(Modifier.width(280.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(brush))
                    Box(Modifier.padding(top = 10.dp).fillMaxWidth(0.9f).height(16.dp).clip(RoundedCornerShape(6.dp)).background(brush))
                    Box(Modifier.padding(top = 6.dp).fillMaxWidth(0.5f).height(14.dp).clip(RoundedCornerShape(6.dp)).background(brush))
                }
            }
        }
    }
}
