package com.vitube.tv.ui

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.vitube.app.ui.components.Fmt
import com.vitube.tv.TvApp
import com.vitube.tv.player.TvPlayer
import kotlinx.coroutines.delay

/**
 * Full-screen player for the remote:
 * OK = play / pause · ◀ ▶ = 10 s back / ahead · ▲ = options (quality, captions, speed…) ·
 * ▼ = Up next · Back = close the panel, then leave. Media keys work too.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(onExit: () -> Unit) {
    val nav = LocalTvNav.current
    val now by TvPlayer.now.collectAsState()
    val data by TvApp.instance.store.state.collectAsState()
    var overlay by remember { mutableStateOf(true) }
    var panel by remember { mutableIntStateOf(0) } // 0 none, 1 options, 2 up next, 3 quality list
    var touched by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var hint by remember { mutableStateOf<String?>(null) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    val root = remember { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val p = TvPlayer.player

    LaunchedEffect(Unit) {
        while (true) {
            pos = p.currentPosition; dur = p.duration.coerceAtLeast(0)
            playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED
            delay(250)
        }
    }
    // Controls fade out a few seconds after the last key press while playing.
    LaunchedEffect(touched, panel, playing) { if (panel == 0 && playing) { delay(4000); overlay = false } }
    LaunchedEffect(hint) { if (hint != null) { delay(900); hint = null } }
    LaunchedEffect(panel) {
        if (panel == 0) repeat(5) { delay(80); if (runCatching { root.requestFocus() }.isSuccess) return@LaunchedEffect }
        else repeat(5) { delay(80); if (runCatching { panelFocus.requestFocus() }.isSuccess) return@LaunchedEffect }
    }
    BackHandler { if (panel != 0) panel = 0 else { TvPlayer.stop(); onExit() } }

    fun poke() { overlay = true; touched = System.currentTimeMillis() }
    fun seek(ms: Long) {
        val target = (p.currentPosition + ms).coerceIn(0, if (p.duration > 0) p.duration else Long.MAX_VALUE)
        p.seekTo(target)
        hint = (if (ms > 0) "+${ms / 1000} s  ››" else "‹‹  −${-ms / 1000} s")
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(root).focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || panel != 0) return@onKeyEvent false
                poke()
                when (e.key) {
                    Key.DirectionLeft -> { seek(-10_000); true }
                    Key.DirectionRight -> { seek(10_000); true }
                    Key.MediaRewind -> { seek(-30_000); true }
                    Key.MediaFastForward -> { seek(30_000); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause, Key.Spacebar -> { if (p.isPlaying) p.pause() else p.play(); true }
                    Key.MediaPlay -> { p.play(); true }
                    Key.MediaPause -> { p.pause(); true }
                    Key.MediaNext -> { TvPlayer.next(); true }
                    Key.MediaPrevious -> { TvPlayer.previous(); true }
                    Key.DirectionUp -> { panel = 1; true }
                    Key.DirectionDown -> { panel = 2; true }
                    else -> false
                }
            },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                // The player view; if this TV can't create it, a plain video surface is used instead.
                runCatching {
                    PlayerView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        useController = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        keepScreenOn = true
                        player = TvPlayer.player
                    } as android.view.View
                }.getOrElse {
                    android.view.SurfaceView(ctx).apply {
                        isFocusable = false
                        keepScreenOn = true
                        TvPlayer.player.setVideoSurfaceView(this)
                    }
                }
            },
            update = { v -> if (v is PlayerView && v.player !== TvPlayer.player) v.player = TvPlayer.player },
            onRelease = { v -> if (v is PlayerView) v.player = null else if (v is android.view.SurfaceView) TvPlayer.player.clearVideoSurfaceView(v) },
        )
        val cur = now
        if (cur?.loading == true) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        cur?.error?.let { Text(it, color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.Center).padding(48.dp)) }
        hint?.let {
            Text(
                it, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.align(if (it.startsWith("‹")) Alignment.CenterStart else Alignment.CenterEnd).padding(64.dp)
                    .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }

        // bottom: title, progress and the panels
        AnimatedVisibility(overlay || panel != 0, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Column(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                    .padding(start = 56.dp, end = 56.dp, top = 80.dp, bottom = 36.dp),
            ) {
                if (cur != null) {
                    Text(cur.video.title.ifBlank { "Loading…" }, style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(cur.video.channelName, style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.75f))
                }
                LinearProgressIndicator(
                    progress = { if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = Color(0xFFFF2D55), trackColor = Color.White.copy(alpha = 0.25f), drawStopIndicator = {}, gapSize = 0.dp,
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(Fmt.duration(pos / 1000).ifBlank { "0:00" } + " / " + Fmt.duration(dur / 1000).ifBlank { "0:00" }, color = Color.White, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    if (panel == 0) Text(
                        (if (playing) "OK pause" else "OK play") + "   ◀ ▶ 10 s   ▲ options   ▼ up next",
                        color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.titleSmall,
                    )
                }
                when (panel) {
                    1 -> Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        TvButton("Quality · ${TvPlayer.qualityLabel(cur?.quality ?: 0)}", Icons.Default.HighQuality, focusRequester = panelFocus) { panel = 3 }
                        TvButton(if (data.captions) "Captions on" else "Captions off", Icons.Default.ClosedCaption, selected = data.captions) { TvPlayer.setCaptions(!data.captions) }
                        val speed = p.playbackParameters.speed
                        TvButton("Speed ${if (speed == 1f) "1×" else "$speed×"}", Icons.Default.Speed) {
                            val speeds = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)
                            p.setPlaybackSpeed(speeds[(speeds.indexOf(speed).coerceAtLeast(0) + 1) % speeds.size])
                        }
                        if (cur != null) {
                            val liked = data.liked.any { it.id == cur.video.id }
                            TvButton(if (liked) "Liked" else "Like", Icons.Default.ThumbUp, selected = liked) { TvApp.instance.store.toggleLike(cur.video) }
                            val later = data.watchLater.any { it.id == cur.video.id }
                            TvButton(if (later) "Saved" else "Watch later", Icons.Default.WatchLater, selected = later) { TvApp.instance.store.toggleWatchLater(cur.video) }
                            if (cur.video.channelId.isNotBlank()) TvButton("Channel", Icons.Default.Person) { panel = 0; TvPlayer.stop(); nav.back(); nav.channel(cur.video.channelId) }
                        }
                    }
                    3 -> Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        val qs = listOf(0) + (cur?.qualities ?: emptyList())
                        qs.forEachIndexed { i, q ->
                            TvButton(TvPlayer.qualityLabel(q) + if (q >= 2160) " 4K" else "", selected = q == (cur?.quality ?: 0), focusRequester = if (i == 0) panelFocus else null) {
                                TvPlayer.setQuality(q); panel = 0
                            }
                        }
                    }
                    2 -> {
                        val upNext = cur?.let { c ->
                            val i = c.queue.indexOfFirst { it.id == c.video.id }
                            (if (i >= 0) c.queue.drop(i + 1) else emptyList()) + c.related
                        }.orEmpty().distinctBy { it.id }.take(30)
                        Text("Up next", style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.padding(top = 20.dp))
                        LazyRow(contentPadding = PaddingValues(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            itemsIndexed(upNext, key = { i, v -> "$i${v.id}" }) { i, v ->
                                VideoCard(v, width = 260.dp, focusRequester = if (i == 0) panelFocus else null) { panel = 0; TvPlayer.play(v, cur?.queue.orEmpty()) }
                            }
                        }
                    }
                }
            }
        }
    }
}
