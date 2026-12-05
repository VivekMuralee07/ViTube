package com.vitube.app.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.MusicNote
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
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.material.icons.filled.Tv
import com.vitube.app.ui.components.MenuAction
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.ui.graphics.Brush
import com.vitube.app.ui.components.rememberThumbColor
import com.vitube.app.ui.components.PillButton
import androidx.compose.material.icons.filled.MoreHoriz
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val app get() = ViTubeApp.instance

@Composable
fun WatchScreen() {
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    val nav = LocalNav.current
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
            PlayerSurface(Modifier.fillMaxSize(), showControls = !pip, isFullscreen = true, onFullscreen = { fullscreen = it }, onQuality = { qualityDialog = true })
        }
        return
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.background(Color.Black).statusBarsPadding()) {
            PlayerSurface(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f), showControls = true, isFullscreen = false,
                onFullscreen = { fullscreen = it }, onQuality = { qualityDialog = true }, onMinimize = { nav.back() },
            )
        }
        // Thin bar while the video is loading.
        if (now?.let { it.loading || it.retrying } == true) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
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
private fun PlayerSurface(modifier: Modifier, showControls: Boolean, isFullscreen: Boolean, onFullscreen: (Boolean) -> Unit, onQuality: () -> Unit, onMinimize: () -> Unit = {}) {
    var controlsVisible by remember { mutableStateOf(true) }
    val locked = remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var speedOpen by remember { mutableStateOf(false) }
    var statsOpen by remember { mutableStateOf(false) }
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    var playerView by remember { mutableStateOf<PlayerView?>(null) }
    // Pinch to zoom: 1× (whole picture) up to 4×. "Fill" crops the video to cover the screen.
    var zoom by remember { mutableFloatStateOf(1f) }
    var fill by remember { mutableStateOf(false) }
    // Drag position of a zoomed video (in pixels).
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    fun applyZoom(view: PlayerView?) {
        val frame = view?.findViewById<android.view.View>(androidx.media3.ui.R.id.exo_content_frame) ?: return
        // Keep the picture covering the screen: you can drag only as far as the zoomed edges.
        val maxX = (zoom - 1f) * frame.width / 2f
        val maxY = (zoom - 1f) * frame.height / 2f
        panX = panX.coerceIn(-maxX, maxX); panY = panY.coerceIn(-maxY, maxY)
        frame.scaleX = zoom; frame.scaleY = zoom
        frame.translationX = panX; frame.translationY = panY
        view.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
    // Seek-bar scrubbing (for the preview thumbnail): position being dragged to, or null.
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    // Brightness set by swiping is only for this player: back to the system level when it closes.
    DisposableEffect(Unit) {
        onDispose {
            activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
        }
    }
    LaunchedEffect(now?.chapters, playerView) {
        // Chapter marks on the seek bar.
        val marks = now?.chapters.orEmpty().map { it.startSec * 1000L }.filter { it > 0 }
        playerView?.setExtraAdGroupMarkers(marks.toLongArray(), BooleanArray(marks.size))
    }

    // Hide the "+10 s" / "2×" hint shortly after it appears.
    LaunchedEffect(hint) { if (hint != null && hint?.startsWith("2×") != true && hint?.startsWith("Release") != true) { delay(700); hint = null } }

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
                    var pinched = false
                    // One-finger drags: pan a zoomed video; in full screen, brightness (left) / volume (right) / swipe down to exit.
                    val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
                    val audio = ctx.getSystemService(android.media.AudioManager::class.java)
                    var downX = 0f; var downY = 0f; var lastX = 0f; var lastY = 0f
                    var drag = 0 // 0 none, 1 pan, 2 brightness, 3 volume, 4 exit/enter full screen
                    var startLevel = 0f
                    fun currentBrightness(): Float {
                        val b = activity?.window?.attributes?.screenBrightness ?: -1f
                        if (b >= 0f) return b
                        return runCatching { android.provider.Settings.System.getInt(ctx.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f }.getOrDefault(0.5f)
                    }
                    findViewById<androidx.media3.ui.DefaultTimeBar>(androidx.media3.ui.R.id.exo_progress)?.let { bar ->
                        bar.setAdMarkerColor(0xCCFFFFFF.toInt())
                        bar.setPlayedAdMarkerColor(0x99FFFFFF.toInt())
                        bar.addListener(object : androidx.media3.ui.TimeBar.OnScrubListener {
                            override fun onScrubStart(timeBar: androidx.media3.ui.TimeBar, position: Long) { scrubMs = position }
                            override fun onScrubMove(timeBar: androidx.media3.ui.TimeBar, position: Long) { scrubMs = position }
                            override fun onScrubStop(timeBar: androidx.media3.ui.TimeBar, position: Long, canceled: Boolean) { scrubMs = null }
                        })
                    }
                    val scaler = android.view.ScaleGestureDetector(ctx, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        override fun onScale(d: android.view.ScaleGestureDetector): Boolean {
                            if (locked.value) return false
                            zoom = (zoom * d.scaleFactor).coerceIn(1f, 4f)
                            applyZoom(this@apply)
                            hint = "Zoom %.1f×".format(zoom)
                            return true
                        }
                        override fun onScaleEnd(d: android.view.ScaleGestureDetector) {
                            if (zoom < 1.1f) { zoom = 1f; panX = 0f; panY = 0f } // snap back to the whole picture
                            applyZoom(this@apply)
                            hint = if (zoom == 1f) "Original size" else "Zoom %.1f×".format(zoom)
                        }
                    })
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
                        scaler.onTouchEvent(ev)
                        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                            pinched = false; drag = 0
                            downX = ev.x; downY = ev.y; lastX = ev.x; lastY = ev.y
                        }
                        if (ev.pointerCount > 1 || scaler.isInProgress) pinched = true
                        if (!pinched && !locked.value && ev.actionMasked == android.view.MotionEvent.ACTION_MOVE) {
                            val dx = ev.x - downX; val dy = ev.y - downY
                            if (drag == 0 && (kotlin.math.abs(dx) > slop * 1.5f || kotlin.math.abs(dy) > slop * 1.5f)) {
                                val vertical = kotlin.math.abs(dy) > kotlin.math.abs(dx)
                                drag = when {
                                    zoom > 1f -> 1
                                    isFullscreen && vertical && downX < width * 0.4f -> 2.also { startLevel = currentBrightness() }
                                    isFullscreen && vertical && downX > width * 0.6f -> 3.also { startLevel = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() }
                                    vertical && ((isFullscreen && dy > 0) || (!isFullscreen && dy < 0)) -> 4
                                    vertical && !isFullscreen && dy > 0 -> 5
                                    else -> 0
                                }
                                if (drag != 0) {
                                    // A drag, not a tap or a long press.
                                    detector.onTouchEvent(android.view.MotionEvent.obtain(ev).apply { action = android.view.MotionEvent.ACTION_CANCEL })
                                    if (holding) { holding = false; PlayerManager.player.setPlaybackSpeed(savedSpeed) }
                                }
                            }
                            when (drag) {
                                1 -> { panX += ev.x - lastX; panY += ev.y - lastY; applyZoom(this) }
                                2 -> {
                                    val level = (startLevel - dy / (height * 0.8f)).coerceIn(0.01f, 1f)
                                    activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = level } }
                                    hint = "☀  ${(level * 100).toInt()}%"
                                }
                                3 -> {
                                    val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
                                    val v = (startLevel - dy / (height * 0.8f) * max).toInt().coerceIn(0, max)
                                    audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, v, 0)
                                    hint = "🔊  ${v * 100 / max.coerceAtLeast(1)}%"
                                }
                                4 -> hint = if (isFullscreen) "Release to exit full screen" else "Release for full screen"
                                5 -> {
                                    // Follow the finger down a little, then shrink into the floating player.
                                    translationY = (ev.y - downY).coerceAtLeast(0f) / 2
                                    alpha = 1f - ((ev.y - downY) / (height * 3f)).coerceIn(0f, 0.4f)
                                    hint = "Release to minimise"
                                }
                            }
                            lastX = ev.x; lastY = ev.y
                        }
                        if (drag == 5 && (ev.actionMasked == android.view.MotionEvent.ACTION_UP || ev.actionMasked == android.view.MotionEvent.ACTION_CANCEL)) {
                            val dy = ev.y - downY
                            translationY = 0f; alpha = 1f; hint = null
                            if (ev.actionMasked == android.view.MotionEvent.ACTION_UP && dy > height * 0.2f) onMinimize()
                        }
                        if (drag == 4 && ev.actionMasked == android.view.MotionEvent.ACTION_UP) {
                            val dy = ev.y - downY
                            hint = null
                            if (kotlin.math.abs(dy) > height * 0.15f) onFullscreen(!isFullscreen)
                        }
                        // The whole gesture counts as a pinch / drag, so lifting the finger doesn't toggle the controls.
                        val pinching = pinched || drag != 0
                        if (pinching && holding) { holding = false; PlayerManager.player.setPlaybackSpeed(savedSpeed) }
                        if (!pinching) detector.onTouchEvent(ev)
                        if (holding && (ev.action == android.view.MotionEvent.ACTION_UP || ev.action == android.view.MotionEvent.ACTION_CANCEL)) {
                            holding = false
                            PlayerManager.player.setPlaybackSpeed(savedSpeed)
                            hint = null
                        }
                        locked.value || pinching // while locked (or pinching), the controls don't react
                    }
                    playerView = this
                }
            },
            update = { view ->
                if (view.player !== PlayerManager.player) view.player = PlayerManager.player
                view.useController = showControls && !locked.value
                view.setFullscreenButtonState(isFullscreen)
            },
            onRelease = { it.player = null },
        )

        hint?.let { h ->
            Text(
                h, color = Color.White, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(if (h.startsWith("‹")) Alignment.CenterStart else if (h.startsWith("+")) Alignment.CenterEnd else Alignment.TopCenter)
                    .padding(24.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        scrubMs?.let { pos -> SeekPreview(now, pos, Modifier.fillMaxSize()) }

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
                    OverlayButton(Icons.Default.HighQuality, PlayerManager.qualityLabel(cur.quality).replace(" Enhanced", "+"), onClick = onQuality)
                }
                Box {
                    OverlayButton(Icons.Default.MoreVert, null) { menuOpen = true }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (isFullscreen) "Exit full screen" else "Full screen") },
                            leadingIcon = { Icon(if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, null) },
                            onClick = { menuOpen = false; onFullscreen(!isFullscreen) },
                        )
                        DropdownMenuItem(
                            text = { Text(if (fill) "Fit to screen" else "Zoom to fill") },
                            leadingIcon = { Icon(if (fill) Icons.Default.FitScreen else Icons.Default.ZoomOutMap, null) },
                            onClick = { menuOpen = false; fill = !fill; zoom = 1f; panX = 0f; panY = 0f; applyZoom(playerView); hint = if (fill) "Zoomed to fill" else "Original size" },
                        )
                        if (zoom > 1f) DropdownMenuItem(
                            text = { Text("Reset zoom") }, leadingIcon = { Icon(Icons.Default.ZoomIn, null) },
                            onClick = { menuOpen = false; zoom = 1f; panX = 0f; panY = 0f; applyZoom(playerView); hint = "Original size" },
                        )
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

@kotlin.OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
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
    // Title and description unfold in place; the full sheet is one more tap away.
    var titleExpanded by remember(v.id) { mutableStateOf(false) }
    var descExpanded by remember(v.id) { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
    // Current chapter (highlighted and kept in view in the chapters strip).
    var chapterIndex by remember(v.id) { mutableIntStateOf(-1) }
    LaunchedEffect(v.id, cur.chapters) {
        val chapters = cur.chapters
        if (chapters.isEmpty()) return@LaunchedEffect
        while (true) {
            val pos = PlayerManager.player.currentPosition
            chapterIndex = chapters.indexOfLast { it.startSec * 1000L <= pos }
            kotlinx.coroutines.delay(1000)
        }
    }
    var commentsOpen by remember(v.id) { mutableStateOf(false) }
    var playlistDialog by remember { mutableStateOf(false) }
    var votes by remember(v.id) { mutableStateOf<Votes?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(v.id, settings.dislikes) { if (settings.dislikes) votes = app.community.votes(v.id) }
    LaunchedEffect(v.id) { listState.scrollToItem(0) }

    var moreOpen by remember { mutableStateOf(false) }
    var topComment by remember(v.id) { mutableStateOf<Comment?>(null) }
    var commentCount by remember(v.id) { mutableIntStateOf(-1) }
    LaunchedEffect(v.id, (settings.showComments && !app.library.kidsMode)) {
        if ((settings.showComments && !app.library.kidsMode)) runCatching { YouTube.comments(v.id) }.onSuccess { (c, page) -> commentCount = c; topComment = page.items.firstOrNull() }
    }
    val tint by rememberThumbColor(v)
    val bg = MaterialTheme.colorScheme.background

    // The area under the player takes a soft colour from the video's thumbnail.
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to tint.copy(alpha = 0.32f), 0.45f to bg))) {
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        // title + stats: tap for the full description
        item {
            Column(Modifier.clickable { titleExpanded = !titleExpanded }.animateContentSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(v.title.ifBlank { "Loading…" }, style = MaterialTheme.typography.titleLarge, maxLines = if (titleExpanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        listOf(Fmt.views(v.views), Fmt.ago(v.uploadedAt, v.uploaded)).filter { it.isNotBlank() }.joinToString(" • ") + if (titleExpanded) "" else "  ·  more",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        val isMusic = info?.category.equals("Music", true) || v.channelName.endsWith(" - Topic")
        if (isMusic) item {
            var dismissed by remember(v.id) { mutableStateOf(false) }
            if (!dismissed) Surface(
                color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text("This is a song. Play it as video or as music?", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                    TextButton(onClick = { dismissed = true }) { Text("Video") }
                    TextButton(onClick = {
                        val queue = cur.queue.ifEmpty { listOf(v) }
                        if (com.vitube.app.ui.ViMusic.play(context, queue, queue.indexOfFirst { it.id == v.id }.coerceAtLeast(0), cur.queueTitle ?: v.title)) {
                            PlayerManager.player.pause()
                        }
                    }) { Text("Music") }
                }
            }
        }
        if (cur.loading && info == null) item { Loading() }
        cur.error?.let { err ->
            item {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.padding(16.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(err, color = MaterialTheme.colorScheme.onErrorContainer)
                        TextButton(onClick = { PlayerManager.reload() }) { Text("Retry") }
                    }
                }
            }
        }
        // channel
        item {
            Row(Modifier.fillMaxWidth().clickable { if (v.channelId.isNotBlank()) nav.channel(v.channelId) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(v.channelAvatar, v.channelName, 42.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(v.channelName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    info?.uploaderSubscriberCount?.takeIf { it >= 0 }?.let {
                        Text("${Fmt.count(it)} subscribers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (v.channelId.isNotBlank()) SubscribeButton(com.vitube.app.data.Channel(v.channelId, v.channelName, v.channelAvatar), small = true)
            }
        }
        // main actions; everything else is under More
        item {
            val liked = lib.liked.any { it.id == v.id }
            val likeCount = (info?.likeCount ?: -1).takeIf { it >= 0 } ?: votes?.likes
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                item {
                    PillButton(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, likeCount?.let { Fmt.count(it) } ?: "Like", selected = liked) {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                        snackbar(if (app.library.toggleLike(v)) "Added to Liked videos" else "Removed from Liked videos")
                    }
                }
                if (settings.dislikes) item { PillButton(Icons.Outlined.ThumbDown, votes?.let { Fmt.count(it.dislikes) } ?: "…") { snackbar("Estimated by Return YouTube Dislike") } }
                item { PillButton(Icons.AutoMirrored.Filled.PlaylistAdd, "Save") { playlistDialog = true } }
                item { PillButton(Icons.Default.Share, "Share") { shareVideo(context, v, PlayerManager.player.currentPosition / 1000) } }
                if (info != null) item { DownloadChip(context, info) }
                item { PillButton(Icons.Default.MoreHoriz, "More") { moreOpen = true } }
            }
        }
        // description card
        if (info != null) item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f), shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).clickable { descExpanded = !descExpanded },
            ) {
                Column(Modifier.animateContentSize().padding(14.dp)) {
                    Text(
                        listOfNotNull(
                            info.viewCount.takeIf { it >= 0 }?.let { "%,d views".format(it) },
                            info.uploadDate?.instant?.toEpochMilli()?.let { Fmt.date(it) } ?: info.textualUploadDate,
                            info.category?.takeIf { it.isNotBlank() },
                        ).joinToString("  •  "),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    val text = remember(info.id) { htmlToText(info.description?.content()) }
                    if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = if (descExpanded) 40 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (descExpanded) "Show less" else "Show more", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        if (descExpanded) TextButton(onClick = { descOpen = true }) { Text("Full description, links and tags") }
                    }
                }
            }
        }
        // chapters strip
        if (cur.chapters.isNotEmpty()) item {
            Text("Chapters", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            val chapterRow = rememberLazyListState()
            LaunchedEffect(chapterIndex) { if (chapterIndex >= 0) chapterRow.animateScrollToItem((chapterIndex - 1).coerceAtLeast(0)) }
            LazyRow(state = chapterRow, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(cur.chapters) { ci, c ->
                    val current = ci == chapterIndex
                    Column(
                        Modifier.width(156.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { PlayerManager.player.seekTo(c.startSec * 1000L); chapterIndex = ci }
                            .padding(if (current) 4.dp else 0.dp),
                    ) {
                        Box {
                            if (c.thumbnail != null) AsyncImage(c.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)))
                            else Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh))
                            Text(
                                Fmt.duration(c.startSec.toLong()).ifBlank { "0:00" }, color = Color.White, style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                        Text(
                            c.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                            color = if (current) MaterialTheme.colorScheme.onPrimaryContainer else Color.Unspecified,
                            fontWeight = if (current) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                        )
                    }
                }
            }
        }
        // comments preview
        if ((settings.showComments && !app.library.kidsMode) && info != null && commentCount != -2) item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f), shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp).clickable { commentsOpen = true },
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Comments", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (commentCount > 0) Text(Fmt.count(commentCount.toLong()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(Icons.Default.ExpandMore, null)
                    }
                    topComment?.let { c ->
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(c.authorAvatar, c.author, 26.dp)
                            Text(c.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp))
                        }
                    } ?: Text("Tap to read the comments", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        // queue
        if (cur.queue.size > 1) {
            item {
                Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null)
                    Column(Modifier.padding(start = 8.dp).weight(1f)) {
                        Text(cur.queueTitle ?: "Queue", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${cur.queueIndex + 1} of ${cur.queue.size} · ⋮ on a video to reorder or remove", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { PlayerManager.clearQueue() }) { Text("Clear") }
                }
            }
            itemsIndexed(cur.queue, key = { i, q -> "q$i${q.id}" }) { i, q ->
                val actions = buildList {
                    if (i > 0) add(MenuAction("Move up", Icons.Default.ArrowUpward) { PlayerManager.moveInQueue(i, i - 1) })
                    if (i < cur.queue.size - 1) add(MenuAction("Move down", Icons.Default.ArrowDownward) { PlayerManager.moveInQueue(i, i + 1) })
                    if (i != cur.queueIndex) add(MenuAction("Remove from queue", Icons.Default.Close) { PlayerManager.removeFromQueue(i) })
                }
                VideoRow(q, extraMenu = actions, highlighted = i == cur.queueIndex) { PlayerManager.play(q, cur.queue, cur.queueTitle) }
            }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        }
        // up next: stays pinned at the top while you scroll through the suggestions
        stickyHeader(key = "upnext") {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(18.dp), shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Row(Modifier.padding(start = 16.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Up next", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text("Autoplay", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 8.dp))
                    Switch(checked = settings.autoplay, onCheckedChange = { on -> app.settings.update { it.copy(autoplay = on) } })
                }
            }
        }
        items(filter(cur.related).filterNot { it is Item.V && it.video.isShort }, key = { it.hashCode() }) { ItemView(it, layout = "row") }
        // Suggestions still loading: placeholder rows in their shape.
        if (cur.related.isEmpty() && (cur.loading || info == null)) items(5) { com.vitube.app.ui.components.SkeletonRow() }
    }
    }

    if (playlistDialog) SaveToPlaylistDialog(v) { playlistDialog = false }
    if (commentsOpen) {
        ModalBottomSheet(onDismissRequest = { commentsOpen = false }) { CommentsSheet(v.id) }
    }
    if (descOpen && info != null) ModalBottomSheet(onDismissRequest = { descOpen = false }) { DescriptionSheet(cur, info) }
    if (moreOpen) ModalBottomSheet(onDismissRequest = { moreOpen = false }) { MoreSheet(cur, onQuality = { moreOpen = false; onQuality() }) { moreOpen = false } }
}

/** Full description: title, stats, text with tappable timestamps, chapters and tags. */
@Composable
private fun DescriptionSheet(cur: com.vitube.app.player.NowPlaying, info: org.schabi.newpipe.extractor.stream.StreamInfo) {
    val text = remember(info.id) { htmlToText(info.description?.content()) }
    LazyColumn(Modifier.fillMaxWidth().height(620.dp), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
        item { Text(cur.video.title, style = MaterialTheme.typography.titleLarge) }
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatBlock(info.likeCount.takeIf { it >= 0 }?.let { Fmt.count(it) } ?: "–", "Likes")
                StatBlock(info.viewCount.takeIf { it >= 0 }?.let { "%,d".format(it) } ?: "–", "Views")
                StatBlock(info.uploadDate?.instant?.toEpochMilli()?.let { Fmt.date(it) } ?: info.textualUploadDate ?: "–", "Uploaded")
            }
        }
        if (text.isNotBlank()) item { Text(linkify(text) { PlayerManager.player.seekTo(it * 1000L) }, style = MaterialTheme.typography.bodyMedium) }
        if (cur.chapters.isNotEmpty()) {
            item { Text("Chapters", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)) }
            items(cur.chapters) { c ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { PlayerManager.player.seekTo(c.startSec * 1000L) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (c.thumbnail != null) AsyncImage(c.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.width(96.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(c.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(Fmt.duration(c.startSec.toLong()).ifBlank { "0:00" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (info.tags.isNotEmpty()) item {
            Text(info.tags.take(20).joinToString("  ") { "#" + it.replace(" ", "") }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 16.dp))
        }
    }
}

@Composable
private fun StatBlock(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Everything that isn't a main action: captions, quality, loop, sleep timer, music, YouTube. */
@Composable
private fun MoreSheet(cur: com.vitube.app.player.NowPlaying, onQuality: () -> Unit, onDismiss: () -> Unit) {
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    val nav = LocalNav.current
    val context = LocalContext.current
    var loop by remember { mutableStateOf(PlayerManager.player.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) }
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        androidx.compose.material3.ListItem(
            headlineContent = { Text("Captions (English)") }, leadingContent = { Icon(Icons.Outlined.ClosedCaption, null) },
            trailingContent = { Switch(settings.captions, { PlayerManager.setCaptions(it) }) },
        )
        androidx.compose.material3.ListItem(
            headlineContent = { Text("Quality") }, supportingContent = { Text(PlayerManager.qualityLabel(cur.quality)) }, leadingContent = { Icon(Icons.Default.HighQuality, null) },
            modifier = Modifier.clickable(onClick = onQuality),
        )
        androidx.compose.material3.ListItem(
            headlineContent = { Text("Loop video") }, leadingContent = { Icon(Icons.Default.Repeat, null) },
            trailingContent = {
                Switch(loop, { on ->
                    loop = on
                    PlayerManager.player.repeatMode = if (on) androidx.media3.common.Player.REPEAT_MODE_ONE else androidx.media3.common.Player.REPEAT_MODE_OFF
                })
            },
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Sleep timer", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            SleepTimerChip()
        }
        androidx.compose.material3.ListItem(
            headlineContent = { Text("Play on TV") }, supportingContent = { Text("Continue this video on ViTube TV") }, leadingContent = { Icon(Icons.Default.Tv, null) },
            modifier = Modifier.clickable {
                onDismiss()
                com.vitube.app.ui.components.playOnTv(cur.video, PlayerManager.player.currentPosition, snackbar, nav) { PlayerManager.player.pause() }
            },
        )
        androidx.compose.material3.ListItem(
            headlineContent = { Text("Play as music (ViMusic)") }, leadingContent = { Icon(Icons.Filled.MusicNote, null) },
            modifier = Modifier.clickable { onDismiss(); com.vitube.app.ui.ViMusic.play(context, listOf(cur.video), 0, cur.video.title) },
        )
        androidx.compose.material3.ListItem(
            headlineContent = { Text("Open in YouTube") }, leadingContent = { Icon(Icons.Default.OpenInBrowser, null) },
            modifier = Modifier.clickable { onDismiss(); context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(cur.video.url))) },
        )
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
    val label by PlayerManager.sleepLabel.collectAsStateWithLifecycle()
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    Box {
        Chip(Icons.Default.Bedtime, label?.let { "Sleep: $it" } ?: "Sleep", selected = label != null) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (label != null) DropdownMenuItem(text = { Text("Turn off") }, onClick = { open = false; PlayerManager.cancelSleep(); snackbar("Sleep timer off") })
            listOf(10, 15, 30, 45, 60, 90).forEach { m -> DropdownMenuItem(text = { Text("$m minutes") }, onClick = { open = false; PlayerManager.sleepIn(m) }) }
            if (now?.chapters?.isNotEmpty() == true) {
                DropdownMenuItem(text = { Text("End of chapter") }, onClick = {
                    open = false
                    if (!PlayerManager.sleepAtChapterEnd()) snackbar("This is the last chapter — use End of video")
                })
            }
            DropdownMenuItem(text = { Text("End of video") }, onClick = { open = false; PlayerManager.sleepAtVideoEnd() })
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
                    if (q == 1080 && now?.info?.let { com.vitube.app.player.DashBuilder.enhanced1080(it) } != null) {
                        QualityOption(
                            "1080p Enhanced", "Highest-bitrate 1080p your phone decodes in hardware, never drops",
                            current == com.vitube.app.player.DashBuilder.ENHANCED_1080,
                        ) { PlayerManager.setQuality(com.vitube.app.player.DashBuilder.ENHANCED_1080); onDismiss() }
                    }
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
    val nav = LocalNav.current
    val downloads by com.vitube.app.data.Downloads.items.collectAsStateWithLifecycle()
    val mine = downloads.filter { it.video.id == info.id }
    val label = when {
        mine.any { it.status == "done" } -> "Downloaded"
        mine.any { it.status == "downloading" || it.status == "merging" || it.status == "queued" } -> "Downloading…"
        else -> "Download"
    }
    Box {
        Chip(Icons.Default.Download, label, selected = mine.any { it.status == "done" }) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val video = with(YouTube) { info.toVideo() }
            com.vitube.app.data.Downloads.choices(info).forEach { c ->
                DropdownMenuItem(text = { Text(c.label) }, onClick = {
                    open = false
                    com.vitube.app.data.Downloads.enqueue(context, video, c)
                    snackbar("Downloading ${c.label} — see Library → Downloads")
                })
            }
            if (mine.isNotEmpty()) DropdownMenuItem(text = { Text("Open Downloads") }, onClick = { open = false; nav.go("downloads") })
        }
    }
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
internal fun CommentsSheet(videoId: String) {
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
                        val page = c.repliesPage!!
                        TextButton(onClick = {
                            scope.launch { runCatching { YouTube.replies(videoId, page) }.onSuccess { replies[c.id] = it.items } }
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

/** Thumbnail of the frame at [positionMs] (from YouTube's storyboard images) and the chapter, shown while dragging the seek bar. */
@Composable
private fun SeekPreview(now: com.vitube.app.player.NowPlaying?, positionMs: Long, modifier: Modifier) {
    val context = LocalContext.current
    val frames = remember(now?.info) { now?.info?.previewFrames.orEmpty().filter { it.urls.isNotEmpty() }.maxByOrNull { it.frameWidth } }
    val bounds = remember(frames, positionMs) { frames?.let { runCatching { it.getFrameBoundsAt(positionMs) }.getOrNull() } }
    val url = bounds?.let { frames?.urls?.getOrNull(it[0]) }
    var sheet by remember { mutableStateOf<Pair<String, androidx.compose.ui.graphics.ImageBitmap>?>(null) }
    LaunchedEffect(url) {
        if (url == null || sheet?.first == url) return@LaunchedEffect
        val bmp = previewCache[url] ?: runCatching {
            val req = coil3.request.ImageRequest.Builder(context).data(url).build()
            val result = coil3.SingletonImageLoader.get(context).execute(req) as? coil3.request.SuccessResult
            result?.image?.let { img ->
                // Copy into a software bitmap so a part of it can be drawn.
                val b = android.graphics.Bitmap.createBitmap(img.width, img.height, android.graphics.Bitmap.Config.ARGB_8888)
                img.draw(android.graphics.Canvas(b))
                b.asImageBitmap()
            }
        }.getOrNull()?.also { previewCache[url] = it }
        if (bmp != null) sheet = url to bmp
    }
    val chapter = now?.chapters.orEmpty().lastOrNull { it.startSec * 1000L <= positionMs }?.title
    val duration = PlayerManager.player.duration.takeIf { it > 0 } ?: 1L
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val w = 168.dp
        val x = ((maxWidth - w) * (positionMs.toFloat() / duration).coerceIn(0f, 1f))
        Column(
            Modifier.align(Alignment.BottomStart).padding(bottom = 64.dp).offset(x = x).width(w),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val img = sheet?.takeIf { it.first == url }?.second
            if (img != null && bounds != null) {
                androidx.compose.foundation.Canvas(
                    Modifier.fillMaxWidth().aspectRatio((bounds[3] - bounds[1]).toFloat() / (bounds[4] - bounds[2]).coerceAtLeast(1))
                        .clip(RoundedCornerShape(8.dp)).background(Color.Black),
                ) {
                    drawImage(
                        img,
                        srcOffset = androidx.compose.ui.unit.IntOffset(bounds[1], bounds[2]),
                        srcSize = androidx.compose.ui.unit.IntSize(bounds[3] - bounds[1], bounds[4] - bounds[2]),
                        dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                    )
                }
            }
            Text(
                listOfNotNull(Fmt.duration(positionMs / 1000).ifBlank { "0:00" }, chapter).joinToString("  ·  "),
                color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

private val previewCache = object : LinkedHashMap<String, androidx.compose.ui.graphics.ImageBitmap>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, androidx.compose.ui.graphics.ImageBitmap>?) = size > 12
}
