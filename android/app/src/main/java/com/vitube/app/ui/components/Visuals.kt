package com.vitube.app.ui.components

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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vitube.app.data.Video
import com.vitube.app.ui.theme.BrandGradient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A colour taken from a video's thumbnail (for the watch screen and featured cards). */
object ThumbColors {
    private val cache = HashMap<String, Int>()

    suspend fun of(context: Context, video: Video): Int? {
        cache[video.id]?.let { return it }
        val bmp = runCatching {
            val req = coil3.request.ImageRequest.Builder(context).data("https://i.ytimg.com/vi/${video.id}/mqdefault.jpg").build()
            val img = (coil3.SingletonImageLoader.get(context).execute(req) as? coil3.request.SuccessResult)?.image ?: return null
            val full = Bitmap.createBitmap(img.width.coerceAtLeast(1), img.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            img.draw(android.graphics.Canvas(full))
            Bitmap.createScaledBitmap(full, 48, 27, true)
        }.getOrNull() ?: return null
        val c = withContext(Dispatchers.Default) { pick(bmp) }
        cache[video.id] = c
        return c
    }

    /** The most common vivid hue, toned down to sit behind text. */
    private fun pick(b: Bitmap): Int {
        val buckets = DoubleArray(24)
        val sums = Array(24) { DoubleArray(3) }
        var ar = 0.0; var ag = 0.0; var ab = 0.0
        val hsv = FloatArray(3)
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        for (p in px) {
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val bl = p and 0xFF
            ar += r; ag += g; ab += bl
            android.graphics.Color.RGBToHSV(r, g, bl, hsv)
            if (hsv[2] < 0.15f || hsv[1] < 0.2f) continue
            val w = (hsv[1] * hsv[1] * (0.4f + hsv[2])).toDouble()
            val i = (hsv[0] / 15f).toInt().coerceIn(0, 23)
            buckets[i] += w; sums[i][0] += r * w; sums[i][1] += g * w; sums[i][2] += bl * w
        }
        val best = buckets.indices.maxBy { buckets[it] }
        val base = if (buckets[best] > px.size * 0.02) {
            val w = buckets[best]
            android.graphics.Color.rgb((sums[best][0] / w).toInt(), (sums[best][1] / w).toInt(), (sums[best][2] / w).toInt())
        } else android.graphics.Color.rgb((ar / px.size).toInt(), (ag / px.size).toInt(), (ab / px.size).toInt())
        android.graphics.Color.colorToHSV(base, hsv)
        hsv[1] = hsv[1].coerceIn(0.2f, 0.8f)
        hsv[2] = hsv[2].coerceIn(0.4f, 0.7f)
        return android.graphics.Color.HSVToColor(hsv)
    }
}

/** The thumbnail colour of [video], gliding when the video changes. */
@Composable
fun rememberThumbColor(video: Video?, fallback: Color = MaterialTheme.colorScheme.primary): State<Color> {
    val context = LocalContext.current
    var target by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(video?.id) { if (video != null) ThumbColors.of(context, video)?.let { target = Color(it) } }
    return animateColorAsState(target ?: fallback, tween(800), label = "thumbColor")
}

/** Pops when tapped, with a light vibration (Like, Subscribe, Save…). */
@Composable
fun rememberBounce(): Pair<Float, () -> Unit> {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    return scale.value to {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        scope.launch {
            scale.animateTo(0.82f, tween(70))
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
}

/** Rounded pill button with an icon and label that bounces when tapped. */
@Composable
fun PillButton(icon: ImageVector, label: String, selected: Boolean = false, onClick: () -> Unit) {
    val (scale, bounce) = rememberBounce()
    Surface(
        onClick = { bounce(); onClick() }, shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.scale(scale),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp))
            Text("  $label", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Shimmering grey shape used while content loads. */
@Composable
fun shimmer(): Brush {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-400f, 1400f, infiniteRepeatable(tween(1300), RepeatMode.Restart), label = "x")
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val hi = MaterialTheme.colorScheme.surfaceContainerHighest
    return Brush.linearGradient(listOf(base, hi, base), start = androidx.compose.ui.geometry.Offset(x, 0f), end = androidx.compose.ui.geometry.Offset(x + 400f, 200f))
}

/** Placeholder in the shape of a video card. */
@Composable
fun SkeletonCard() {
    val b = shimmer()
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Box(Modifier.padding(horizontal = 12.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).background(b))
        Row(Modifier.padding(start = 14.dp, top = 10.dp, end = 14.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(b))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Box(Modifier.fillMaxWidth(0.9f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(b))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth(0.55f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(b))
            }
        }
    }
}

/** Placeholder in the shape of a video row. */
@Composable
fun SkeletonRow() {
    val b = shimmer()
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Box(Modifier.width(164.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(b))
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(b))
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(0.6f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(b))
        }
    }
}

/** Playlist cover: a 2×2 collage of video thumbnails. */
@Composable
fun Collage(videos: List<Video>, modifier: Modifier, corner: Dp = 14.dp) {
    val v = videos.distinctBy { it.id }
    Box(modifier.clip(RoundedCornerShape(corner)).background(Brush.linearGradient(BrandGradient)), contentAlignment = Alignment.Center) {
        when {
            v.isEmpty() -> Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.PlaylistPlay, null, Modifier.size(32.dp), tint = Color.White)
            v.size < 4 -> VideoThumbImage(v.first(), Modifier.fillMaxSize())
            else -> Column(Modifier.fillMaxSize()) {
                for (r in 0..1) Row(Modifier.weight(1f).fillMaxWidth()) {
                    for (c in 0..1) VideoThumbImage(v[r * 2 + c], Modifier.weight(1f).fillMaxSize())
                }
            }
        }
    }
}

/**
 * Sharp vertical thumbnail for a Short. YouTube's usual thumbnails are 480×360 landscape images
 * that look blurry when cropped to 9:16; Shorts also have an original-aspect-ratio thumbnail
 * (oar2 / oardefault, up to 1080 px tall). Falls back step by step when one doesn't exist.
 */
@Composable
fun ShortThumbImage(video: Video, modifier: Modifier = Modifier) {
    val candidates = remember(video.id, video.thumbnail) {
        val base = "https://i.ytimg.com/vi/${video.id}"
        buildList {
            add("$base/oar2.jpg")
            add("$base/oardefault.jpg")
            video.thumbnail?.takeIf { "oar" in it || "frame" in it }?.let { add(it) }
            add("$base/maxresdefault.jpg")
            add("$base/hq720.jpg")
            video.thumbnail?.let { add(it) }
            add("$base/hqdefault.jpg")
        }.distinct()
    }
    var index by remember(candidates) { androidx.compose.runtime.mutableIntStateOf(0) }
    coil3.compose.AsyncImage(
        model = candidates[index.coerceAtMost(candidates.lastIndex)],
        contentDescription = null,
        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        modifier = modifier,
        onError = { if (index < candidates.lastIndex) index++ },
    )
}
