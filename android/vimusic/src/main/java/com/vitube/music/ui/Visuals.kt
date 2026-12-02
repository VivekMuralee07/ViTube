package com.vitube.music.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.data.Video
import com.vitube.music.player.MusicPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Colours taken from a song's artwork, so Now Playing and the mini player match each song. */
object ArtColors {
    private val cache = HashMap<String, Int>()

    /** A vivid colour from the artwork of [song] (ARGB), or null if it can't be loaded. */
    suspend fun of(context: Context, song: Video): Int? {
        cache[song.id]?.let { return it }
        val bmp = loadSmall(context, "https://i.ytimg.com/vi/${song.id}/hqdefault.jpg") ?: return null
        val c = withContext(Dispatchers.Default) { pick(bmp) }
        cache[song.id] = c
        return c
    }

    /** Loads an image into a small software bitmap ([size]×[size]). */
    suspend fun loadSmall(context: Context, url: String, size: Int = 40): Bitmap? = runCatching {
        val req = coil3.request.ImageRequest.Builder(context).data(url).build()
        val img = (coil3.SingletonImageLoader.get(context).execute(req) as? coil3.request.SuccessResult)?.image ?: return null
        val full = Bitmap.createBitmap(img.width.coerceAtLeast(1), img.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        img.draw(android.graphics.Canvas(full))
        // YouTube thumbnails are 16:9 with the square artwork in the middle.
        val side = minOf(full.width, full.height)
        val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
        Bitmap.createScaledBitmap(square, size, size, true)
    }.getOrNull()

    /** The most common vivid hue (weighted by saturation), toned to sit well behind white text. */
    private fun pick(b: Bitmap): Int {
        val buckets = DoubleArray(24)
        val sums = Array(24) { DoubleArray(3) }
        var avgR = 0.0; var avgG = 0.0; var avgB = 0.0
        val hsv = FloatArray(3)
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        for (p in px) {
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val bl = p and 0xFF
            avgR += r; avgG += g; avgB += bl
            android.graphics.Color.RGBToHSV(r, g, bl, hsv)
            if (hsv[2] < 0.15f || hsv[1] < 0.2f) continue
            val w = (hsv[1] * hsv[1] * (0.4f + hsv[2])).toDouble()
            val i = ((hsv[0] / 15f).toInt()).coerceIn(0, 23)
            buckets[i] += w; sums[i][0] += r * w; sums[i][1] += g * w; sums[i][2] += bl * w
        }
        val best = buckets.indices.maxBy { buckets[it] }
        val base = if (buckets[best] > px.size * 0.02) {
            val w = buckets[best]
            android.graphics.Color.rgb((sums[best][0] / w).toInt(), (sums[best][1] / w).toInt(), (sums[best][2] / w).toInt())
        } else {
            android.graphics.Color.rgb((avgR / px.size).toInt(), (avgG / px.size).toInt(), (avgB / px.size).toInt())
        }
        android.graphics.Color.colorToHSV(base, hsv)
        hsv[1] = hsv[1].coerceIn(0.25f, 0.85f)
        hsv[2] = hsv[2].coerceIn(0.45f, 0.72f)
        return android.graphics.Color.HSVToColor(hsv)
    }
}

/** The artwork colour of [song], gliding smoothly from one song's colour to the next. */
@Composable
fun rememberArtColor(song: Video?, fallback: Color = MaterialTheme.colorScheme.primary): State<Color> {
    val context = LocalContext.current
    var target by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(song?.id) {
        if (song == null) return@LaunchedEffect
        ArtColors.of(context, song)?.let { target = Color(it) }
    }
    return animateColorAsState(target ?: fallback, tween(900), label = "artColor")
}

/** Icon button that pops when tapped (with a light vibration) — for like, download and add. */
@Composable
fun BounceIconButton(icon: ImageVector, description: String, tint: Color = MaterialTheme.colorScheme.onSurface, size: Dp = 24.dp, onClick: () -> Unit) {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    IconButton(onClick = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            scale.animateTo(0.7f, tween(70))
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMedium))
        }
        onClick()
    }) { Icon(icon, description, Modifier.size(size).scale(scale.value), tint = tint) }
}

/** Animated equaliser bars for the song that is playing. */
@Composable
fun PlayingBars(modifier: Modifier = Modifier, color: Color = Color.White) {
    val playing by MusicPlayer.playing.collectAsStateWithLifecycle()
    val t = rememberInfiniteTransition(label = "bars")
    val a by t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(1f, 0.3f, infiniteRepeatable(tween(530), RepeatMode.Reverse), label = "b")
    val c by t.animateFloat(0.4f, 0.9f, infiniteRepeatable(tween(360), RepeatMode.Reverse), label = "c")
    val levels = if (playing) listOf(a, b, c) else listOf(0.3f, 0.3f, 0.3f)
    Canvas(modifier) {
        val w = size.width / 5
        levels.forEachIndexed { i, l ->
            val h = size.height * l
            drawRoundRect(color, Offset(w * i * 2, size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** Artwork with playing bars over it (for the current song in lists). */
@Composable
fun ArtworkWithBars(song: Video, playing: Boolean, modifier: Modifier, corner: Dp = 8.dp) {
    Box(modifier) {
        Artwork(song, Modifier.fillMaxSize(), corner = corner)
        if (playing) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(corner)).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
            PlayingBars(Modifier.size(20.dp))
        }
    }
}

/** Playlist cover: a 2×2 collage of its first four songs (or one big artwork for short lists). */
@Composable
fun Collage(songs: List<Video>, modifier: Modifier, corner: Dp = 10.dp) {
    val distinct = songs.distinctBy { it.id }
    Box(modifier.clip(RoundedCornerShape(corner * cornerFactor(LocalStyle.current))).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
        when {
            distinct.isEmpty() -> Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.QueueMusic, null, Modifier.size(36.dp), tint = Color.White)
            distinct.size < 4 -> Artwork(distinct.first(), Modifier.fillMaxSize(), corner = 0.dp)
            else -> Column(Modifier.fillMaxSize()) {
                for (r in 0..1) Row(Modifier.weight(1f).fillMaxWidth()) {
                    for (c in 0..1) Artwork(distinct[r * 2 + c], Modifier.weight(1f).fillMaxSize(), corner = 0.dp)
                }
            }
        }
    }
}

/** Friendly empty screen: an illustration, a short explanation and one clear action. */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String? = null, action: Pair<String, () -> Unit>? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(Brush.linearGradient(Brand.map { it.copy(alpha = 0.22f) })), contentAlignment = Alignment.Center) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(32.dp), tint = Color.White)
            }
        }
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
        if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        action?.let { (label, fn) -> Button(onClick = fn, modifier = Modifier.padding(top = 16.dp)) { Text(label) } }
    }
}

/** Time-of-day greeting for Home. */
fun greeting(): String = when (java.time.LocalTime.now().hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..21 -> "Good evening"
    else -> "Late-night listening"
}
