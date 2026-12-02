package com.vitube.app.ui.screens

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Channel
import com.vitube.app.data.Feed
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.player.PlayerManager
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.LocalSnackbar
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.Fmt
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.SubscribeButton
import com.vitube.app.ui.components.shareVideo

private val app get() = ViTubeApp.instance

/** Full-screen vertical Shorts player: swipe up/down, tap to pause. */
@Composable
fun ShortsScreen() {
    val lib by app.library.state.collectAsStateWithLifecycle()
    val feed by Feed.items.collectAsStateWithLifecycle()
    var shorts by remember { mutableStateOf<List<Video>?>(null) }

    LaunchedEffect(Unit) { Feed.load(lib.subscriptions) }
    LaunchedEffect(feed) {
        if (shorts != null && shorts!!.size >= 10) return@LaunchedEffect
        val hidden = lib.hiddenVideos.toSet()
        val fromSubs = feed.orEmpty().filter { it.isShort && it.id !in hidden }.shuffled()
        val more = if (fromSubs.size < 20) runCatching { YouTube.discoverShorts() }.getOrDefault(emptyList()) else emptyList()
        shorts = (fromSubs + more.shuffled()).distinctBy { it.id }
    }
    DisposableEffect(Unit) {
        onDispose { if (PlayerManager.now.value?.asShort == true) PlayerManager.stop() }
    }

    val list = shorts
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            list == null -> Loading(Modifier.fillMaxSize())
            list.isEmpty() -> EmptyState(Icons.Outlined.Bolt, "No Shorts yet", "Shorts from your subscriptions appear here.")
            else -> {
                val pager = rememberPagerState { list.size }
                // Start the short as soon as the swipe passes halfway, and have the next few ready to go.
                LaunchedEffect(pager.currentPage, list) {
                    val i = pager.currentPage
                    PlayerManager.play(list[i], asShort = true)
                    PlayerManager.prefetch(list.subList((i + 1).coerceAtMost(list.size), (i + 4).coerceAtMost(list.size)) + listOfNotNull(list.getOrNull(i - 1)))
                }
                // When a short ends, glide to the next one.
                LaunchedEffect(list) {
                    PlayerManager.shortEnded.collect { id ->
                        val i = pager.currentPage
                        if (list.getOrNull(i)?.id == id && i + 1 < list.size) pager.animateScrollToPage(i + 1)
                    }
                }
                VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 2) { page ->
                    ShortPage(list[page], active = page == pager.currentPage)
                }
            }
        }
        Text(
            "Shorts", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.statusBarsPadding().padding(16.dp),
        )
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ShortPage(video: Video, active: Boolean) {
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    val lib by app.library.state.collectAsStateWithLifecycle()
    val nav = LocalNav.current
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    var paused by remember { mutableStateOf(false) }
    var commentsOpen by remember { mutableStateOf(false) }
    val meta = if (active && now?.video?.id == video.id) now?.video ?: video else video

    Box(
        Modifier.fillMaxSize().background(Color.Black).clickable {
            val p = PlayerManager.player
            if (p.isPlaying) { p.pause(); paused = true } else { p.play(); paused = false }
        },
    ) {
        AsyncImage(meta.thumb, null, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        if (active) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        player = PlayerManager.player
                        keepScreenOn = true
                    }
                },
                update = { if (it.player !== PlayerManager.player) it.player = PlayerManager.player },
                onRelease = { it.player = null },
            )
        }
        if (paused && active) Icon(Icons.Default.Pause, "Paused", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.Center).size(72.dp))

        // Bottom: channel + title
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                .padding(start = 16.dp, end = 80.dp, top = 40.dp, bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.vitube.app.ui.components.Avatar(meta.channelAvatar, meta.channelName.ifBlank { "?" }, 32.dp, Modifier.clickable { if (meta.channelId.isNotBlank()) nav.channel(meta.channelId) })
                Text(" ${meta.channelName}", color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                if (meta.channelId.isNotBlank()) SubscribeButton(Channel(meta.channelId, meta.channelName, meta.channelAvatar), small = true)
            }
            Text(meta.title, color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            if (meta.views >= 0) Text(Fmt.views(meta.views), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
        }

        // Right: actions
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val liked = lib.liked.any { it.id == video.id }
            ShortAction(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Like") { snackbar(if (app.library.toggleLike(meta)) "Liked" else "Removed like") }
            ShortAction(Icons.AutoMirrored.Filled.Comment, "Comments") { commentsOpen = true }
            ShortAction(Icons.Default.Share, "Share") { shareVideo(context, meta) }
            ShortAction(Icons.AutoMirrored.Filled.OpenInNew, "Open") {
                if (now?.video?.id == video.id) PlayerManager.leaveShortsMode() else PlayerManager.play(meta.copy(isShort = false))
                nav.watch()
            }
        }
    }
    if (commentsOpen) {
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { commentsOpen = false }) { CommentsSheet(video.id) }
    }
}

@Composable
private fun ShortAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = Color.White)
        }
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}
