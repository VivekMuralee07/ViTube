package com.vitube.tv.ui

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.List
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
    LaunchedEffect(touched, panel, playing) { if (panel == 0 && playing) { delay(3000); overlay = false } }
    LaunchedEffect(hint) { if (hint != null) { delay(900); hint = null } }
    LaunchedEffect(panel) {
        if (panel == 0) repeat(5) { delay(80); if (runCatching { root.requestFocus() }.isSuccess) return@LaunchedEffect }
        else repeat(5) { delay(80); if (runCatching { panelFocus.requestFocus() }.isSuccess) return@LaunchedEffect }
    }
    BackHandler { if (panel != 0) panel = 0 else { TvPlayer.stop(); onExit() } }

    // Seeking with ◀ ▶: hold to move faster; a preview shows where you'll land; it jumps when you let go.
    var seekTarget by remember { mutableStateOf<Long?>(null) }
    var lastSeekKey by remember { mutableLongStateOf(0L) }
    fun poke() { overlay = true; touched = System.currentTimeMillis() }
    fun commitSeek() { seekTarget?.let { p.seekTo(it) }; seekTarget = null }
    fun scrub(forward: Boolean, repeat: Int) {
        val step = when { repeat < 3 -> 10_000L; repeat < 10 -> 30_000L; repeat < 20 -> 60_000L; else -> 120_000L }
        val max = if (p.duration > 0) p.duration else Long.MAX_VALUE
        seekTarget = ((seekTarget ?: p.currentPosition) + if (forward) step else -step).coerceIn(0, max)
        lastSeekKey = System.currentTimeMillis()
    }
    fun seek(ms: Long) {
        val target = (p.currentPosition + ms).coerceIn(0, if (p.duration > 0) p.duration else Long.MAX_VALUE)
        p.seekTo(target)
        hint = (if (ms > 0) "+${ms / 1000} s  ››" else "‹‹  −${-ms / 1000} s")
    }
    // "Up next" card in the last 10 seconds: Play now or Cancel (OK / ◀ ▶ / Back).
    val upNext = remember(now?.video?.id, now?.related, now?.queue) { TvPlayer.nextVideo() }
    var cancelledFor by remember { mutableStateOf<String?>(null) }
    val nowCur = now
    val showUpNext = nowCur != null && !nowCur.audioOnly && data.autoplay && upNext != null && dur > 30_000 && (dur - pos) in 1..10_000 &&
        panel == 0 && seekTarget == null && cancelledFor != nowCur.video.id && playing
    val upNextFocus = remember { FocusRequester() }
    LaunchedEffect(showUpNext) {
        if (showUpNext) repeat(5) { delay(80); if (runCatching { upNextFocus.requestFocus() }.isSuccess) return@LaunchedEffect }
        else if (panel == 0) runCatching { root.requestFocus() }
    }
    BackHandler(enabled = showUpNext) { nowCur?.video?.id?.let { cancelledFor = it; TvPlayer.autoplayCancelledFor = it } }

    // If the key release is missed, jump anyway shortly after the last press.
    LaunchedEffect(lastSeekKey) { if (seekTarget != null) { delay(1200); commitSeek() } }

    Box(
        Modifier.fillMaxSize().background(Color.Black).focusRequester(root).focusable()
            .onKeyEvent { e ->
                if (panel != 0) return@onKeyEvent false
                // While the Up next card is showing, the remote moves between its buttons.
                if (showUpNext && e.key in listOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter, Key.NumPadEnter)) return@onKeyEvent false
                if (e.type == KeyEventType.KeyUp) {
                    if ((e.key == Key.DirectionLeft || e.key == Key.DirectionRight) && seekTarget != null) { commitSeek(); return@onKeyEvent true }
                    return@onKeyEvent false
                }
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                poke()
                when (e.key) {
                    Key.DirectionLeft -> { scrub(false, e.nativeKeyEvent.repeatCount); true }
                    Key.DirectionRight -> { scrub(true, e.nativeKeyEvent.repeatCount); true }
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
                        // Captions are drawn by the screen itself (smaller and centred).
                        subtitleView?.visibility = android.view.View.GONE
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
        // Music mode: artwork and lyrics instead of a video picture.
        if (cur?.audioOnly == true) MusicStage(cur.video, pos)
        if (cur?.loading == true) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        cur?.error?.let { Text(it, color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.Center).padding(48.dp)) }
        hint?.let {
            Text(
                it, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.align(if (it.startsWith("‹")) Alignment.CenterStart else Alignment.CenterEnd).padding(64.dp)
                    .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }

        val glow = accent()
        val visible = overlay || panel != 0 || seekTarget != null
        // Captions: smaller, centred near the bottom, lifted above the controls when they show.
        val captions by TvPlayer.captions.collectAsState()
        if (data.captions && captions.isNotBlank() && cur?.audioOnly != true) Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = if (visible) 150.dp else 36.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                captions.replace(">>", "").lines().map { it.trim() }.filter { it.isNotEmpty() }.takeLast(2).joinToString("\n"),
                color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth(0.7f).wrapContentWidth().clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        // Up next card (bottom right) with a countdown.
        AnimatedVisibility(showUpNext, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomEnd).padding(end = 56.dp, bottom = 120.dp)) {
            val n = upNext
            if (n != null) Column(
                Modifier.width(460.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF16161C).copy(alpha = 0.94f))
                    .border(2.dp, glow.copy(alpha = 0.6f), RoundedCornerShape(22.dp)).padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(168.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))) { Thumb(n, Modifier.fillMaxSize()) }
                    Column(Modifier.padding(start = 14.dp)) {
                        Text("Up next in ${((dur - pos) / 1000 + 1).coerceAtLeast(1)}", style = MaterialTheme.typography.titleSmall, color = glow)
                        Text(n.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(n.channelName, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
                    }
                }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton("Play now", Icons.Default.PlayArrow, focusRequester = upNextFocus) { TvPlayer.next() }
                    TvButton("Cancel") { nowCur?.video?.id?.let { cancelledFor = it; TvPlayer.autoplayCancelledFor = it } }
                }
            }
        }
        // top: title, channel and chapter
        AnimatedVisibility(visible && cur != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)))
                    .padding(start = 56.dp, end = 56.dp, top = 36.dp, bottom = 64.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(cur?.video?.title?.ifBlank { "Loading…" }.orEmpty(), style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val chapter = cur?.chapters?.lastOrNull { it.startSec * 1000L <= pos }?.title
                    Text(listOfNotNull(cur?.video?.channelName, chapter?.let { "Chapter: $it" }).joinToString("  ·  "), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.75f), maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                }
                Text(java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date()), style = MaterialTheme.typography.titleLarge, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(start = 24.dp))
            }
        }
        // bottom: progress bar, then the panels (only after ▲ / ▼)
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Column(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                    .padding(start = 56.dp, end = 56.dp, top = 64.dp, bottom = 32.dp),
            ) {
                seekTarget?.let { t -> SeekPreview(cur, t, dur, Modifier.padding(bottom = 12.dp)) }
                ChapterBar(pos, dur, cur?.chapters.orEmpty(), seekTarget, Modifier.fillMaxWidth(), color = glow)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Fmt.duration(pos / 1000).ifBlank { "0:00" }, color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    if (panel == 0) Text("▲ options    ▼ up next", color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    Text("−" + Fmt.duration(((dur - pos).coerceAtLeast(0)) / 1000).ifBlank { "0:00" }, color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
                when (panel) {
                    1 -> Row(Modifier.padding(top = 20.dp).fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (cur?.audioOnly != true) TvButton("Quality · ${TvPlayer.qualityLabel(cur?.quality ?: 0)}", Icons.Default.HighQuality, focusRequester = panelFocus) { panel = 3 }
                        if (!cur?.chapters.isNullOrEmpty()) TvButton("Chapters", Icons.Default.List, focusRequester = if (cur?.audioOnly == true) panelFocus else null) { panel = 4 }
                        if (TvPlayer.audioTracks().size > 1) TvButton("Audio", Icons.Default.Language) { panel = 5 }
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
                    3 -> Row(Modifier.padding(top = 20.dp).fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        val qs = (listOf(0) + (cur?.qualities ?: emptyList())).let { l ->
                            // 1080p Enhanced sits just above plain 1080p.
                            if (TvPlayer.hasEnhanced()) l.flatMap { if (it == 1080) listOf(com.vitube.app.player.DashBuilder.ENHANCED_1080, 1080) else listOf(it) } else l
                        }
                        qs.forEachIndexed { i, q ->
                            TvButton(TvPlayer.qualityLabel(q) + if (q >= 2160) " 4K" else "", icon = if (q == com.vitube.app.player.DashBuilder.ENHANCED_1080) Icons.Default.HighQuality else null, selected = q == (cur?.quality ?: 0), focusRequester = if (i == 0) panelFocus else null) {
                                TvPlayer.setQuality(q); panel = 0
                            }
                        }
                    }
                    4 -> {
                        val chapters = cur?.chapters.orEmpty()
                        Text("Chapters", style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.padding(top = 20.dp))
                        LazyRow(contentPadding = PaddingValues(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            itemsIndexed(chapters) { i, c -> ChapterCard(c, if (i == 0) panelFocus else null) { p.seekTo(c.startSec * 1000L); panel = 0 } }
                        }
                    }
                    5 -> Row(Modifier.padding(top = 20.dp).fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvPlayer.audioTracks().forEachIndexed { i, (name, group, selected) ->
                            TvButton(name, selected = selected, focusRequester = if (i == 0) panelFocus else null) { TvPlayer.selectAudio(group); panel = 0 }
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
                                VideoCard(v, width = 260.dp, focusRequester = if (i == 0) panelFocus else null) { panel = 0; TvPlayer.play(v, cur?.queue.orEmpty(), audioOnly = cur?.audioOnly == true) }
                            }
                        }
                    }
                }
            }
        }
    }
}


/** Chapter card: thumbnail, start time and title. */
@Composable
private fun ChapterCard(c: com.vitube.app.data.Chapter, focusRequester: FocusRequester?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.width(240.dp).optionalFocus(focusRequester).onFocusChanged { focused = it.isFocused }.remoteClick(onClick),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF26262E))
                .border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(12.dp)),
        ) {
            if (c.thumbnail != null) coil3.compose.AsyncImage(c.thumbnail, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text(
                Fmt.duration(c.startSec.toLong()).ifBlank { "0:00" }, color = Color.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Text(c.title, color = if (focused) Color.White else Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    }
}
