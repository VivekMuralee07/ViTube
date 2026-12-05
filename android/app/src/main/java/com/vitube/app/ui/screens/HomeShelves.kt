package com.vitube.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Item
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.components.Avatar
import com.vitube.app.ui.components.Fmt
import com.vitube.app.ui.components.fadeInOnce
import com.vitube.app.ui.components.openOrigin
import com.vitube.app.ui.components.VideoThumbImage
import com.vitube.app.ui.components.rememberThumbColor
import com.vitube.app.ui.components.statsLine

private val app get() = ViTubeApp.instance

/** Big featured video at the top of Home, tinted with its thumbnail's colour. */
@Composable
fun FeaturedCard(video: Video, queue: List<Video>, title: String) {
    val nav = LocalNav.current
    val tint by rememberThumbColor(video)
    Box(
        Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(lerp(tint, Color.Black, 0.35f)).clickable { nav.play(video, queue, title) },
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                VideoThumbImage(video, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to lerp(tint, Color.Black, 0.35f))))
                Text(
                    "FEATURED", color = Color.White, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(12.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 10.dp, vertical = 4.dp),
                )
                if (video.duration > 0) Text(
                    Fmt.duration(video.duration), color = Color.White, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(video.channelAvatar, video.channelName, 40.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(video.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOf(video.channelName, video.statsLine()).filter { it.isNotBlank() }.joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, "Play", tint = lerp(tint, Color.Black, 0.35f))
                }
            }
        }
    }
}

/** A titled horizontal shelf. */
@Composable
fun ShelfSection(title: String, action: Pair<String, () -> Unit>? = null, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            action?.let { (label, fn) -> TextButton(onClick = fn) { Text(label) } }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** Compact card for horizontal shelves, with an optional watched-progress bar. */
@Composable
fun ShelfVideoCard(video: Video, queue: List<Video>, title: String?, progress: Float = 0f, width: androidx.compose.ui.unit.Dp = 240.dp) {
    val nav = LocalNav.current
    androidx.compose.runtime.LaunchedEffect(video.id) { com.vitube.app.data.Signals.seen(video.id) }
    Column(Modifier.width(width).fadeInOnce().clip(RoundedCornerShape(16.dp)).openOrigin().clickable { nav.play(video, queue, title) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            VideoThumbImage(video, Modifier.fillMaxSize())
            if (video.duration > 0) Text(
                Fmt.duration(video.duration), color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.78f)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
            if (progress > 0.02f) LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                color = Color(0xFFFF2D55), trackColor = Color.White.copy(alpha = 0.35f), drawStopIndicator = {}, gapSize = 0.dp,
            )
        }
        Text(video.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(video.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Tall card for Shorts shelves. */
@Composable
fun ShortCard(video: Video, onClick: () -> Unit) {
    Box(Modifier.width(140.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick)) {
        com.vitube.app.ui.components.ShortThumbImage(video, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))))
        Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            Text(video.title, color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (video.views >= 0) Text(Fmt.views(video.views), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Videos watched part-way, most recent first. */
fun continueWatching(): List<Pair<Video, Float>> {
    val lib = app.library.data
    return lib.history.asSequence().map { it.video }.distinctBy { it.id }
        .mapNotNull { v -> lib.progress[v.id]?.let { p -> if (p.durationMs > 0) v to p.positionMs.toFloat() / p.durationMs else null } }
        .filter { (_, r) -> r in 0.05f..0.92f }
        .take(15).toList()
}

private val becauseCache = HashMap<String, List<Video>>()

/** "Because you watched …": related videos of the last thing you watched. */
@Composable
fun BecauseYouWatched(last: Video?, hide: (Video) -> Boolean) {
    last ?: return
    var related by remember(last.id) { mutableStateOf(becauseCache[last.id]) }
    LaunchedEffect(last.id) {
        if (related == null) related = runCatching {
            // On-topic related videos only (see Relevance).
            com.vitube.app.data.Relevance.relatedFor(last, app.library.state.value.history.map { it.video }).filterNot { it.isShort || hide(it) || com.vitube.app.data.Signals.key(it) in com.vitube.app.data.Signals.data.blockedChannels || it.id in com.vitube.app.data.Signals.data.hiddenVideos }.take(15)
        }.getOrDefault(emptyList()).also { becauseCache[last.id] = it }
    }
    val list = related.orEmpty()
    if (list.isEmpty()) return
    ShelfSection("Because you watched “${last.title.take(40)}”") {
        items(list, key = { "b" + it.id }) { ShelfVideoCard(it, list, "Because you watched") }
    }
}
