package com.vitube.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.vitube.app.data.Channel
import com.vitube.app.data.Video
import com.vitube.app.ui.components.Fmt

fun Modifier.optionalFocus(fr: FocusRequester?) = if (fr != null) this.focusRequester(fr) else this

private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

/**
 * Runs a remote click just after the key press has been handled. Opening a screen removes the
 * card or button that was pressed; doing that while the key event is still being delivered
 * crashes Compose ("key input node is not active"), so the action waits a moment.
 */
fun afterKey(action: () -> Unit) { mainHandler.post(action) }

/** clickable() for the remote: the action runs after the key press (see [afterKey]). */
fun Modifier.remoteClick(onClick: () -> Unit) = this.clickable { afterKey(onClick) }

/** Sharpest available thumbnail, stepping down when a size doesn't exist. */
@Composable
fun Thumb(video: Video, modifier: Modifier) {
    val candidates = remember(video.id, video.thumbnail) { video.thumbCandidates(true) }
    var i by remember(candidates) { mutableIntStateOf(0) }
    AsyncImage(candidates[i.coerceAtMost(candidates.lastIndex)], null, contentScale = ContentScale.Crop, modifier = modifier, onError = { if (i < candidates.lastIndex) i++ })
}

/** Video card for the remote: grows and gets a white outline when selected. */
@Composable
fun VideoCard(video: Video, width: Dp = 300.dp, progress: Float = 0f, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, label = "card")
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.width(width).graphicsLayer { scaleX = scale; scaleY = scale }
            .optionalFocus(focusRequester).onFocusChanged { focused = it.isFocused }.remoteClick(onClick),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
                .border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, shape),
        ) {
            Thumb(video, Modifier.fillMaxSize())
            val badge = when { video.isLive -> "LIVE"; video.duration > 0 -> Fmt.duration(video.duration); else -> null }
            if (badge != null) Text(
                badge, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (video.isLive) Color(0xFFE5484D) else Color.Black.copy(alpha = 0.78f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
            if (progress > 0.02f) LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp),
                color = Color(0xFFFF2D55), trackColor = Color.White.copy(alpha = 0.35f), drawStopIndicator = {}, gapSize = 0.dp,
            )
        }
        Text(
            video.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (focused) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f), modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            listOf(video.channelName, Fmt.views(video.views)).filter { it.isNotBlank() }.joinToString(" • "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A titled row of videos. */
@Composable
fun VideoRowSection(
    title: String,
    videos: List<Video>,
    progress: (Video) -> Float = { 0f },
    firstFocus: FocusRequester? = null,
    onClick: (Int, Video) -> Unit,
) {
    if (videos.isEmpty()) return
    Column(Modifier.padding(top = 18.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 48.dp, bottom = 10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 48.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            itemsIndexed(videos, key = { i, v -> "$i${v.id}" }) { i, v ->
                VideoCard(v, progress = progress(v), focusRequester = if (i == 0) firstFocus else null) { onClick(i, v) }
            }
        }
    }
}

/** Pill button for the remote. */
@Composable
fun TvButton(label: String, icon: ImageVector? = null, selected: Boolean = false, focusRequester: FocusRequester? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "btn")
    Row(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.optionalFocus(focusRequester).onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(50))
            .background(if (focused) Color.White else if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
            .remoteClick(onClick).padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (focused) Color(0xFF111111) else MaterialTheme.colorScheme.onSurface
        if (icon != null) Icon(icon, null, tint = c, modifier = Modifier.size(22.dp).padding(end = 0.dp))
        Text((if (icon != null) "  " else "") + label, color = c, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

/** Round channel picture with its name; grows when selected. */
@Composable
fun ChannelBubble(channel: Channel, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.1f else 1f, label = "ch")
    Column(
        Modifier.width(120.dp).graphicsLayer { scaleX = scale; scaleY = scale }.optionalFocus(focusRequester).onFocusChanged { focused = it.isFocused }.remoteClick(onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(96.dp).clip(CircleShape).background(Brush.linearGradient(Brand))
                .border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(channel.name.take(1).uppercase(), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            if (channel.avatar != null) AsyncImage(channel.avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Text(channel.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
            color = if (focused) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Big friendly message for empty screens. */
@Composable
fun TvMessage(title: String, text: String, action: Pair<String, () -> Unit>? = null, focusRequester: FocusRequester? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 40.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
        action?.let { (label, fn) -> TvButton(label, focusRequester = focusRequester, modifier = Modifier.padding(top = 20.dp), onClick = fn) }
    }
}
