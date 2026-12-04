package com.vitube.tv.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vitube.app.data.Chapter
import com.vitube.app.data.Video
import com.vitube.app.ui.components.Fmt
import com.vitube.tv.data.Lyrics
import com.vitube.tv.data.SongLyrics
import com.vitube.tv.player.TvNow

/** Progress bar with gaps at chapter starts and a marker where you're seeking to. */
@Composable
fun ChapterBar(position: Long, duration: Long, chapters: List<Chapter>, seekTo: Long?, modifier: Modifier, color: Color = Color(0xFFFF2D55)) {
    Canvas(modifier.height(10.dp)) {
        val h = size.height; val r = CornerRadius(h / 2)
        val starts = chapters.map { it.startSec * 1000L }.filter { it in 1 until duration }
        drawRoundRect(Color.White.copy(alpha = 0.25f), size = size, cornerRadius = r)
        if (duration > 0) {
            val played = size.width * (position.toFloat() / duration).coerceIn(0f, 1f)
            drawRoundRect(color, size = Size(played, h), cornerRadius = r)
            // chapter gaps
            starts.forEach { s -> val x = size.width * s / duration; drawRect(Color.Black, Offset(x - 2f, 0f), Size(4f, h)) }
            seekTo?.let { t ->
                val x = size.width * (t.toFloat() / duration).coerceIn(0f, 1f)
                drawRoundRect(Color.White, Offset(x - 5f, -h * 0.6f), Size(10f, h * 2.2f), CornerRadius(5f))
            }
        }
    }
}

private val sheetCache = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 12
}

/** Thumbnail of the frame at [positionMs] (YouTube's storyboard images), the time and the chapter. */
@Composable
fun SeekPreview(now: TvNow?, positionMs: Long, duration: Long, modifier: Modifier) {
    val context = LocalContext.current
    val frames = remember(now?.info) { now?.info?.previewFrames.orEmpty().filter { it.urls.isNotEmpty() }.maxByOrNull { it.frameWidth } }
    val bounds = remember(frames, positionMs) { frames?.let { runCatching { it.getFrameBoundsAt(positionMs) }.getOrNull() } }
    val url = bounds?.let { frames?.urls?.getOrNull(it[0]) }
    var sheet by remember { mutableStateOf<Pair<String, ImageBitmap>?>(null) }
    LaunchedEffect(url) {
        if (url == null || sheet?.first == url) return@LaunchedEffect
        val bmp = sheetCache[url] ?: runCatching {
            val req = coil3.request.ImageRequest.Builder(context).data(url).build()
            val img = (coil3.SingletonImageLoader.get(context).execute(req) as? coil3.request.SuccessResult)?.image
            img?.let { i -> Bitmap.createBitmap(i.width, i.height, Bitmap.Config.ARGB_8888).also { b -> i.draw(android.graphics.Canvas(b)) }.asImageBitmap() }
        }.getOrNull()?.also { sheetCache[url] = it }
        if (bmp != null) sheet = url to bmp
    }
    val chapter = now?.chapters.orEmpty().lastOrNull { it.startSec * 1000L <= positionMs }?.title
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        val w = 320.dp
        val x = (maxWidth - w) * (if (duration > 0) (positionMs.toFloat() / duration).coerceIn(0f, 1f) else 0f)
        Column(Modifier.padding(start = x).width(w), horizontalAlignment = Alignment.CenterHorizontally) {
            val img = sheet?.takeIf { it.first == url }?.second
            if (img != null && bounds != null) Canvas(
                Modifier.fillMaxWidth().aspectRatio((bounds[3] - bounds[1]).toFloat() / (bounds[4] - bounds[2]).coerceAtLeast(1)).clip(RoundedCornerShape(12.dp)).background(Color.Black),
            ) {
                drawImage(img, IntOffset(bounds[1], bounds[2]), IntSize(bounds[3] - bounds[1], bounds[4] - bounds[2]), dstSize = IntSize(size.width.toInt(), size.height.toInt()))
            }
            Text(
                listOfNotNull(Fmt.duration(positionMs / 1000).ifBlank { "0:00" }, chapter).joinToString("  ·  "),
                color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 14.dp, vertical = 4.dp),
            )
        }
    }
}

/** Music mode: big artwork on a blurred backdrop, with lyrics that follow the song. */
@Composable
fun MusicStage(song: Video, position: Long) {
    var lyrics by remember(song.id) { mutableStateOf<SongLyrics?>(null) }
    var loaded by remember(song.id) { mutableStateOf(false) }
    LaunchedEffect(song.id) { lyrics = Lyrics.get(song); loaded = true }
    val art = "https://i.ytimg.com/vi/${song.id}/maxresdefault.jpg"
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0B10))) {
        AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(60.dp).graphicsLayer { alpha = 0.45f })
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.3f), Color.Black.copy(alpha = 0.75f)))))
        Row(Modifier.fillMaxSize().padding(start = 72.dp, end = 72.dp, top = 56.dp, bottom = 200.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().aspectRatio(1f).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(Brand))) {
                Thumb(song, Modifier.fillMaxSize())
            }
            Box(Modifier.weight(1f).fillMaxHeight().padding(start = 56.dp)) {
                val l = lyrics
                when {
                    !loaded -> Text("Finding lyrics…", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.titleLarge)
                    l == null || l.isEmpty -> Text("♪  No lyrics for this song", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.headlineSmall)
                    l.synced.isNotEmpty() -> {
                        val current = l.synced.indexOfLast { it.timeMs <= position + 300 }
                        val list = rememberLazyListState()
                        LaunchedEffect(current) { if (current >= 0) list.animateScrollToItem((current - 2).coerceAtLeast(0)) }
                        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(vertical = 24.dp)) {
                            itemsIndexed(l.synced) { i, line ->
                                Text(
                                    line.text.ifBlank { "♪" },
                                    color = if (i == current) Color.White else Color.White.copy(alpha = if (i < current) 0.3f else 0.5f),
                                    style = MaterialTheme.typography.headlineMedium, fontWeight = if (i == current) FontWeight.ExtraBold else FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    else -> LazyColumn { item { Text(l.plain.orEmpty(), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleLarge) } }
                }
            }
        }
    }
}
