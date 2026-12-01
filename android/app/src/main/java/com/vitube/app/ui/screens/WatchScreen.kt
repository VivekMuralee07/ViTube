package com.vitube.app.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Environment
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Comment
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.vitube.app.MainActivity
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Comment
import com.vitube.app.data.Item
import com.vitube.app.data.Paged
import com.vitube.app.data.Votes
import com.vitube.app.data.YouTube
import com.vitube.app.data.htmlToText
import com.vitube.app.player.PlayerManager
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.LocalPip
import com.vitube.app.ui.LocalSnackbar
import com.vitube.app.ui.components.Avatar
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.ErrorState
import com.vitube.app.ui.components.Fmt
import com.vitube.app.ui.components.ItemView
import com.vitube.app.ui.components.LoadMoreEffect
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.SaveToPlaylistDialog
import com.vitube.app.ui.components.SubscribeButton
import com.vitube.app.ui.components.VideoRow
import com.vitube.app.ui.components.rememberFilter
import com.vitube.app.ui.components.shareVideo
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val app get() = ViTubeApp.instance

@Composable
fun WatchScreen() {
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    val pip = LocalPip.current
    val context = LocalContext.current
    val activity = context as? MainActivity
    var fullscreen by remember { mutableStateOf(false) }
    var qualityDialog by remember { mutableStateOf(false) }
    if (qualityDialog) QualityDialog { qualityDialog = false }

    DisposableEffect(Unit) {
        activity?.watchVisible = true
        onDispose { activity?.watchVisible = false }
    }
    FullscreenEffect(fullscreen)
    BackHandler(enabled = fullscreen) { fullscreen = false }

    if (pip || fullscreen) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            PlayerSurface(Modifier.fillMaxSize(), showControls = !pip, onFullscreen = { fullscreen = it }, onQuality = { qualityDialog = true })
        }
        return
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.background(Color.Black).statusBarsPadding()) {
            PlayerSurface(Modifier.fillMaxWidth().aspectRatio(16f / 9f), showControls = true, onFullscreen = { fullscreen = it }, onQuality = { qualityDialog = true })
        }
        val cur = now
        when {
            cur == null -> EmptyState(Icons.Outlined.VideocamOff, "Nothing playing", "Pick a video to start watching.")
            cur.error != null && cur.info == null -> ErrorState(cur.error) { PlayerManager.reload() }
            else -> WatchDetails(onQuality = { qualityDialog = true })
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun PlayerSurface(modifier: Modifier, showControls: Boolean, onFullscreen: (Boolean) -> Unit, onQuality: () -> Unit) {
    var controlsVisible by remember { mutableStateOf(true) }
    val locked = remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var speedOpen by remember { mutableStateOf(false) }
    var statsOpen by remember { mutableStateOf(false) }
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    var playerView by remember { mutableStateOf<PlayerView?>(null) }

    // Hide the "+10 s" / "2×" hint shortly after it appears.
    LaunchedEffect(hint) { if (hint != null && hint?.startsWith("2×") != true) { delay(700); hint = null } }

    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    player = PlayerManager.player
                    setShowSubtitleButton(true)
                    setShowNextButton(true)
                    setShowPreviousButton(true)
                    setFullscreenButtonClickListener { onFullscreen(it) }
                    setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { v -> controlsVisible = v == android.view.View.VISIBLE })
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setBackgroundColor(android.graphics.Color.BLACK)
                    keepScreenOn = true
                    var holding = false
                    var savedSpeed = 1f
                    val detector = android.view.GestureDetector(ctx, object : android.view.GestureDetector.SimpleOnGestureListener() {
                        // Double-tap the left / right half to jump back / ahead 10 seconds.
                        override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
                            if (locked.value) return false
                            val p = PlayerManager.player
                            val forward = e.x > width / 2f
                            val target = (p.currentPosition + if (forward) 10_000 else -10_000).coerceAtLeast(0)
                            p.seekTo(if (p.duration > 0) target.coerceAtMost(p.duration) else target)
                            hint = if (forward) "+10 s  ››" else "‹‹  −10 s"
                            return true
                        }
                        // Press and hold: play at 2× until you let go.
                        override fun onLongPress(e: android.view.MotionEvent) {
                            if (locked.value) return
                            val p = PlayerManager.player
                            holding = true
                            savedSpeed = p.playbackParameters.speed
                            p.setPlaybackSpeed(2f)
                            hint = "2×  ››"
                        }
                    })
                    setOnTouchListener { _, ev ->
                        detector.onTouchEvent(ev)
                        if (holding && (ev.action == android.view.MotionEvent.ACTION_UP || ev.action == android.view.MotionEvent.ACTION_CANCEL)) {
                            holding = false
                            PlayerManager.player.setPlaybackSpeed(savedSpeed)
                            hint = null
                        }
                        locked.value // while locked, swallow every touch
                    }
                    playerView = this
                }
            },
            update = { view ->
                if (view.player !== PlayerManager.player) view.player = PlayerManager.player
                view.useController = showControls && !locked.value
            },
            onRelease = { it.player = null },
        )

        // Audio-only (Music): show the artwork instead of a black screen.
        now?.takeIf { it.audioOnly }?.let { cur ->
            com.vitube.app.ui.components.VideoThumbImage(cur.video, Modifier.fillMaxSize())
        }

        hint?.let { h ->
            Text(
                h, color = Color.White, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(if (h.startsWith("‹")) Alignment.CenterStart else if (h.startsWith("2×")) Alignment.TopCenter else Alignment.CenterEnd)
                    .padding(24.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        if (now?.retrying == true) {
            Text(
                "Reconnecting…", color = Color.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }

        if (locked.value && showControls) {
            // Locked: only this button works.
            OverlayButton(Icons.Default.Lock, "Tap to unlock", Modifier.align(Alignment.TopStart)) { locked.value = false }
        } else if (showControls && controlsVisible) {
            OverlayButton(Icons.Default.LockOpen, null, Modifier.align(Alignment.TopStart)) {
                locked.value = true
                playerView?.hideController()
            }
            val cur = now
            Row(Modifier.align(Alignment.TopEnd).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    OverlayButton(Icons.Default.Speed, "${PlayerManager.player.playbackParameters.speed.let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }}×") { speedOpen = true }
                    DropdownMenu(expanded = speedOpen, onDismissRequest = { speedOpen = false }) {
                        listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 3.5f, 4f).forEach { sp ->
                            DropdownMenuItem(text = { Text(if (sp == 1f) "Normal" else "${sp}×") }, onClick = {
                                speedOpen = false
                                PlayerManager.player.setPlaybackSpeed(sp)
                            })
                        }
                    }
                }
                if (cur != null && cur.qualities.isNotEmpty() && !cur.audioOnly) {
                    OverlayButton(Icons.Default.HighQuality, if (cur.quality > 0) "${cur.quality}p" else "Auto", onClick = onQuality)
                }
                Box {
                    OverlayButton(Icons.Default.MoreVert, null) { menuOpen = true }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Stats for nerds") }, leadingIcon = { Icon(Icons.Default.Info, null) }, onClick = { menuOpen = false; statsOpen = true })
                        DropdownMenuItem(text = { Text("Lock screen") }, leadingIcon = { Icon(Icons.Default.Lock, null) }, onClick = {
                            menuOpen = false; locked.value = true; playerView?.hideController()
                        })
                    }
                }
            }
        }
    }
    if (statsOpen) StatsForNerds { statsOpen = false }
}

@Composable
private fun OverlayButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.padding(4.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onClick)
            .padding(horizontal = if (label != null) 10.dp else 7.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(18.dp))
        if (label != null) Text(" $label", color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

/** What is really playing: resolution, codecs, bitrates, buffer, dropped frames. */
@OptIn(UnstableApi::class)
@Composable
private fun StatsForNerds(onDismiss: () -> Unit) {
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(500); tick++ } }
    val p = PlayerManager.player
    val rows = remember(tick, now) {
        val v = p.videoFormat
        val a = p.audioFormat
        listOf(
        "Video ID" to (now?.video?.id ?: "–"),
        "Source" to (now?.sourceKind?.ifBlank { null } ?: "–"),
        "Resolution" to (v?.let { "${it.width}×${it.height}" + (if (it.frameRate > 0) "@${it.frameRate.toInt()}" else "") } ?: "–"),
        "Video codec" to (v?.let { "${it.codecs ?: it.sampleMimeType}" + (if (it.bitrate > 0) "  ·  ${it.bitrate / 1000} kbps" else "") } ?: "–"),
        "Audio codec" to (a?.let { "${it.codecs ?: it.sampleMimeType}" + (if (it.bitrate > 0) "  ·  ${it.bitrate / 1000} kbps" else "") + (if (it.sampleRate > 0) "  ·  ${it.sampleRate} Hz" else "") + (if (it.channelCount > 0) "  ·  ${it.channelCount} ch" else "") } ?: "–"),
        "Audio language" to (a?.language ?: "–"),
        "Buffer health" to "%.1f s".format(maxOf(0L, p.bufferedPosition - p.currentPosition) / 1000.0),
        "Dropped frames" to (p.videoDecoderCounters?.droppedBufferCount?.toString() ?: "0"),
        "Speed" to "${p.playbackParameters.speed}×",
        "Selected quality" to (now?.quality?.takeIf { it > 0 }?.let { "${it}p" } ?: "Auto"),
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stats for nerds") },
        text = {
            Column {
                rows.forEach { (k, value) ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(120.dp))
                        Text(value, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun FullscreenEffect(fullscreen: Boolean) {
    val view = LocalView.current
    val activity = LocalContext.current as? Activity ?: return
    DisposableEffect(fullscreen) {
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, view)
        if (fullscreen) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (fullscreen) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatchDetails(onQuality: () -> Unit) {
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    val cur = now ?: return
    val v = cur.video
    val info = cur.info
    val nav = LocalNav.current
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val lib by app.library.state.collectAsStateWithLifecycle()
    val filter = rememberFilter()
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    var descOpen by remember(v.id) { mutableStateOf(false) }
    var commentsOpen by remember(v.id) { mutableStateOf(false) }
    var playlistDialog by remember { mutableStateOf(false) }
    var votes by remember(v.id) { mutableStateOf<Votes?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(v.id, settings.dislikes) { if (settings.dislikes) votes = app.community.votes(v.id) }
    LaunchedEffect(v.id) { listState.scrollToItem(0) }

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.clickable { descOpen = !descOpen }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(v.title.ifBlank { "Loading…" }, style = MaterialTheme.typography.titleLarge, maxLines = if (descOpen) 6 else 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        listOf(Fmt.views(v.views), Fmt.ago(v.uploadedAt, v.uploaded)).filter { it.isNotBlank() }.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Default.ExpandMore, "More", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (cur.loading && info == null) item { Loading() }
        cur.error?.let { err ->
            item {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.padding(16.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(err, color = MaterialTheme.colorScheme.onErrorContainer)
                        TextButton(onClick = { PlayerManager.reload() }) { Text("Retry") }
                    }
                }
            }
        }
        // channel
        item {
            Row(Modifier.fillMaxWidth().clickable { if (v.channelId.isNotBlank()) nav.channel(v.channelId) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(v.channelAvatar, v.channelName, 40.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(v.channelName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    info?.uploaderSubscriberCount?.takeIf { it >= 0 }?.let {
                        Text("${Fmt.count(it)} subscribers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (v.channelId.isNotBlank()) SubscribeButton(com.vitube.app.data.Channel(v.channelId, v.channelName, v.channelAvatar), small = true)
            }
        }
        // actions
        item {
            val liked = lib.liked.any { it.id == v.id }
            val likeCount = (info?.likeCount ?: -1).takeIf { it >= 0 } ?: votes?.likes
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Chip(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, likeCount?.let { Fmt.count(it) } ?: "Like", selected = liked) {
                        snackbar(if (app.library.toggleLike(v)) "Added to Liked videos" else "Removed from Liked videos")
                    }
                }
                if (settings.dislikes) item { Chip(Icons.Filled.ThumbDown, votes?.let { Fmt.count(it.dislikes) } ?: "…") { snackbar("Estimated by Return YouTube Dislike") } }
                item { Chip(Icons.AutoMirrored.Filled.PlaylistAdd, "Save") { playlistDialog = true } }
                item { Chip(Icons.Default.Share, "Share") { shareVideo(context, v, PlayerManager.player.currentPosition / 1000) } }
                item { Chip(if (settings.captions) Icons.Filled.ClosedCaption else Icons.Outlined.ClosedCaption, "CC English", selected = settings.captions) { PlayerManager.setCaptions(!settings.captions) } }
                item { Chip(Icons.Default.HighQuality, if (cur.quality > 0) "${cur.quality}p" else "Auto") { onQuality() } }
                item { SleepTimerChip() }
                item {
                    var loop by remember { mutableStateOf(PlayerManager.player.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) }
                    Chip(Icons.Default.Repeat, "Loop", selected = loop) {
                        loop = !loop
                        PlayerManager.player.repeatMode = if (loop) androidx.media3.common.Player.REPEAT_MODE_ONE else androidx.media3.common.Player.REPEAT_MODE_OFF
                    }
                }
                if (info != null) item { DownloadChip(context, info) }
                item { Chip(Icons.Default.OpenInBrowser, "YouTube") { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(v.url))) } }
            }
        }
        // description + chapters
        if (info != null) item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).clickable { descOpen = !descOpen },
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        listOfNotNull(
                            info.viewCount.takeIf { it >= 0 }?.let { "%,d views".format(it) },
                            info.uploadDate?.instant?.toEpochMilli()?.let { Fmt.date(it) } ?: info.textualUploadDate,
                            info.category?.takeIf { it.isNotBlank() },
                        ).joinToString("  •  "),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    val text = remember(info.id) { htmlToText(info.description?.content()) }
                    if (text.isNotBlank()) {
                        Text(
                            linkify(text) { PlayerManager.player.seekTo(it * 1000L) },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (descOpen) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    if (descOpen && info.tags.isNotEmpty()) {
                        Text(info.tags.take(12).joinToString("  ") { "#" + it.replace(" ", "") }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    }
                    Text(if (descOpen) "Show less" else "Show more", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        if (cur.chapters.isNotEmpty()) item {
            Text("Chapters", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(cur.chapters) { c ->
                    Column(Modifier.width(150.dp).clip(RoundedCornerShape(10.dp)).clickable { PlayerManager.player.seekTo(c.startSec * 1000L) }) {
                        if (c.thumbnail != null) AsyncImage(c.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)))
                        Text(Fmt.duration(c.startSec.toLong()).ifBlank { "0:00" }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
                        Text(c.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        // comments entry
        if (settings.showComments && info != null) item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp).clickable { commentsOpen = true },
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Comment, null)
                    Text("Comments", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 12.dp).weight(1f))
                    Icon(Icons.Default.ExpandMore, null)
                }
            }
        }
        // queue
        if (cur.queue.size > 1) {
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null)
                    Text(cur.queueTitle ?: "Queue", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp).weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${cur.queueIndex + 1} / ${cur.queue.size}", style = MaterialTheme.typography.bodySmall)
                }
            }
            itemsIndexed(cur.queue, key = { i, q -> "q$i${q.id}" }) { i, q ->
                VideoRow(q, highlighted = i == cur.queueIndex) { PlayerManager.play(q, cur.queue, cur.queueTitle) }
            }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        }
        // up next
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Up next", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("Autoplay", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 8.dp))
                Switch(checked = settings.autoplay, onCheckedChange = { on -> app.settings.update { it.copy(autoplay = on) } })
            }
        }
        items(filter(cur.related).filterNot { it is Item.V && it.video.isShort }, key = { it.hashCode() }) { ItemView(it, layout = "row") }
    }

    if (playlistDialog) SaveToPlaylistDialog(v) { playlistDialog = false }
    if (commentsOpen) {
        ModalBottomSheet(onDismissRequest = { commentsOpen = false }) { CommentsSheet(v.id) }
    }
}

@Composable
private fun Chip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean = false, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) },
        shape = RoundedCornerShape(50),
        colors = if (selected) AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else AssistChipDefaults.assistChipColors(),
    )
}

@Composable
private fun SleepTimerChip() {
    var open by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbar.current
    Box {
        Chip(Icons.Default.Bedtime, if (job?.isActive == true || PlayerManager.sleepAtEnd) "Sleep on" else "Sleep", selected = job?.isActive == true || PlayerManager.sleepAtEnd) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            fun set(min: Int?) {
                open = false
                job?.cancel()
                PlayerManager.sleepAtEnd = false
                when (min) {
                    null -> snackbar("Sleep timer off")
                    0 -> { PlayerManager.sleepAtEnd = true; snackbar("Will stop at the end of this video") }
                    else -> {
                        job = scope.launch { delay(min * 60_000L); PlayerManager.player.pause() }
                        snackbar("Sleep timer: $min minutes")
                    }
                }
            }
            DropdownMenuItem(text = { Text("Off") }, onClick = { set(null) })
            listOf(15, 30, 45, 60).forEach { m -> DropdownMenuItem(text = { Text("$m minutes") }, onClick = { set(m) }) }
            DropdownMenuItem(text = { Text("End of video") }, onClick = { set(0) })
        }
    }
}

@Composable
private fun QualityDialog(onDismiss: () -> Unit) {
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    val qualities = now?.qualities.orEmpty()
    val current = now?.quality ?: 0
    // Actual resolution being played right now (useful in Auto mode).
    val playing = PlayerManager.player.videoFormat?.let { minOf(it.width, it.height).takeIf { q -> q > 0 } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Video quality") },
        text = {
            Column {
                QualityOption("Auto" + (if (current == 0 && playing != null) "  ·  playing ${playing}p" else ""), "Adapts to your connection", current == 0) {
                    PlayerManager.setQuality(0); onDismiss()
                }
                qualities.forEach { q ->
                    QualityOption("${q}p" + qualityTag(q), null, current == q) { PlayerManager.setQuality(q); onDismiss() }
                }
                if (qualities.isEmpty()) Text("Qualities appear once the video has loaded.")
                Text(
                    "The default can be changed in Settings → Playback.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private fun qualityTag(q: Int) = when {
    q >= 2160 -> "  4K"
    q >= 1440 -> "  QHD"
    q >= 720 -> "  HD"
    else -> ""
}

@Composable
private fun QualityOption(label: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.padding(start = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DownloadChip(context: Context, info: org.schabi.newpipe.extractor.stream.StreamInfo) {
    var open by remember { mutableStateOf(false) }
    val snackbar = LocalSnackbar.current
    Box {
        Chip(Icons.Default.Download, "Download") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            info.videoStreams.filter { it.isUrl }.sortedByDescending { it.height }.distinctBy { it.height }.forEach { s ->
                DropdownMenuItem(text = { Text("Video ${s.resolution} (${s.format?.suffix ?: "mp4"})") }, onClick = {
                    open = false
                    enqueueDownload(context, s.content, info.name, s.format?.suffix ?: "mp4")
                    snackbar("Downloading to Downloads/ViTube")
                })
            }
            info.audioStreams.filter { it.isUrl && it.audioTrackType.let { t -> t == null || t == org.schabi.newpipe.extractor.stream.AudioTrackType.ORIGINAL } }
                .sortedByDescending { it.averageBitrate }.distinctBy { it.format }.forEach { a ->
                    DropdownMenuItem(text = { Text("Audio ${a.averageBitrate.takeIf { it > 0 }?.let { "${it}kbps " } ?: ""}(${a.format?.suffix ?: "m4a"})") }, onClick = {
                        open = false
                        enqueueDownload(context, a.content, info.name, a.format?.suffix ?: "m4a")
                        snackbar("Downloading to Downloads/ViTube")
                    })
                }
        }
    }
}

private fun enqueueDownload(context: Context, url: String, title: String, ext: String) {
    val safe = title.replace(Regex("""[\\/:*?"<>|]"""), " ").trim().take(120).ifBlank { "video" }
    val req = DownloadManager.Request(Uri.parse(url))
        .setTitle(title)
        .setDescription("ViTube")
        .addRequestHeader("User-Agent", com.vitube.app.data.NetworkDownloader.USER_AGENT)
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "ViTube/$safe.$ext")
    (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
}

/** Makes timestamps seekable and URLs clickable. */
@SuppressLint("ComposableNaming")
@Composable
private fun linkify(text: String, onSeek: (Int) -> Unit): AnnotatedString {
    val primary = MaterialTheme.colorScheme.primary
    return remember(text, primary) {
        val re = Regex("""(https?://\S+)|(\b(?:\d{1,2}:)?\d{1,2}:\d{2}\b)""")
        buildAnnotatedString {
            var last = 0
            for (m in re.findAll(text)) {
                append(text.substring(last, m.range.first))
                val style = TextLinkStyles(SpanStyle(color = primary, fontWeight = FontWeight.Medium))
                if (m.groupValues[1].isNotEmpty()) {
                    withLink(LinkAnnotation.Url(m.value, style)) { append(m.value) }
                } else {
                    val secs = m.value.split(':').fold(0) { acc, s -> acc * 60 + (s.toIntOrNull() ?: 0) }
                    withLink(LinkAnnotation.Clickable("t$secs", style) { onSeek(secs) }) { append(m.value) }
                }
                last = m.range.last + 1
            }
            append(text.substring(last))
        }
    }
}

// ───────── comments ─────────
@Composable
private fun CommentsSheet(videoId: String) {
    val comments = remember(videoId) { mutableStateListOf<Comment>() }
    var next by remember(videoId) { mutableStateOf<(suspend () -> Paged<Comment>)?>(null) }
    var count by remember(videoId) { mutableIntStateOf(-1) }
    var error by remember(videoId) { mutableStateOf<String?>(null) }
    var loading by remember(videoId) { mutableStateOf(true) }
    val replies = remember(videoId) { mutableStateMapOf<String, List<Comment>>() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(videoId) {
        try {
            val (c, page) = YouTube.comments(videoId)
            count = c
            comments.addAll(page.items)
            next = page.next
        } catch (e: Exception) {
            error = e.message
        }
        loading = false
    }
    LoadMoreEffect(listState, next != null) {
        val page = next?.invoke() ?: return@LoadMoreEffect
        comments.addAll(page.items)
        next = page.next
    }

    Column(Modifier.fillMaxWidth().height(620.dp)) {
        Text(
            when {
                count == -2 -> "Comments are turned off"
                count > 0 -> "Comments  ·  ${Fmt.count(count.toLong())}"
                else -> "Comments"
            },
            style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        HorizontalDivider()
        when {
            loading -> Loading()
            error != null -> Text("Comments unavailable: $error", modifier = Modifier.padding(16.dp))
            else -> LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
                items(comments, key = { it.id }) { c ->
                    CommentItem(c, false)
                    val rs = replies[c.id]
                    if (rs != null) rs.forEach { r -> CommentItem(r, true) }
                    else if (c.replyCount > 0 && c.repliesPage != null) {
                        TextButton(onClick = {
                            scope.launch { runCatching { YouTube.replies(videoId, c.repliesPage) }.onSuccess { replies[c.id] = it.items } }
                        }, modifier = Modifier.padding(start = 60.dp)) { Text("${c.replyCount} ${if (c.replyCount == 1) "reply" else "replies"}") }
                    }
                }
                if (next != null) item { Loading() }
            }
        }
    }
}

@Composable
private fun CommentItem(c: Comment, reply: Boolean) {
    val nav = LocalNav.current
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = if (reply) 60.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp)) {
        Avatar(c.authorAvatar, c.author, if (reply) 28.dp else 36.dp, Modifier.clickable { if (c.authorChannelId.isNotBlank()) nav.channel(c.authorChannelId) })
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            if (c.pinned) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PushPin, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(" Pinned", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    c.author, style = MaterialTheme.typography.labelLarge,
                    modifier = if (c.isOwner) Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 1.dp) else Modifier,
                )
                Text("  ${c.published}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(c.text, style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp).clickable { expanded = !expanded })
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Icon(Icons.Outlined.ThumbUp, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(" ${c.likes}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (c.hearted) {
                    Spacer(Modifier.width(12.dp))
                    Icon(Icons.Default.Favorite, "Loved by creator", Modifier.size(14.dp), tint = Color(0xFFE5484D))
                }
            }
        }
    }
}
