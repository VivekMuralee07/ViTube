package com.vitube.music.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.vitube.music.data.Style
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.ui.components.Fmt
import com.vitube.music.MusicApp
import com.vitube.music.data.AudioDownloads
import com.vitube.music.data.Music
import com.vitube.music.player.MusicPlayer
import com.vitube.music.player.Repeat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Position / duration / play state of the player, refreshed several times a second. */
class Progress(val position: Long, val duration: Long, val playing: Boolean, val buffering: Boolean)

@Composable
fun rememberProgress(): Progress {
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            val p = MusicPlayer.exo
            pos = p.currentPosition
            dur = p.duration.coerceAtLeast(0)
            playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED
            buffering = p.playbackState == Player.STATE_BUFFERING
            delay(120)
        }
    }
    return Progress(pos, dur, playing, buffering)
}

/** Darkened artwork colour for backgrounds behind white text. */
private fun Color.deep(f: Float = 0.45f) = lerp(this, Color.Black, f)

/**
 * Now Playing: the background takes its colour from the artwork, swipe the artwork for the
 * next / previous song, swipe down to close, a wavy seek bar, and Up next / Lyrics / Related tabs.
 */
@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlaying(onClose: () -> Unit, artModifier: Modifier = Modifier) {
    val st by MusicPlayer.state.collectAsStateWithLifecycle()
    val data by MusicApp.instance.store.state.collectAsStateWithLifecycle()
    val dl by AudioDownloads.progress.collectAsStateWithLifecycle()
    val sleep by MusicPlayer.sleepLabel.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val p = rememberProgress()
    val song = st.current
    val art by rememberArtColor(song)
    // Design style: each one has its own background, artwork stage, seek bar and colours.
    val style = LocalStyle.current
    val paperLight = style == com.vitube.music.data.Style.PAPER && MaterialTheme.colorScheme.background.luminance() > 0.5f
    val fg = if (paperLight) Color(0xFF111111) else Color.White
    val accent = when (style) {
        com.vitube.music.data.Style.NEON -> Color(0xFFFF2E97)
        com.vitube.music.data.Style.VINYL -> Color(0xFFE3975F)
        com.vitube.music.data.Style.CASSETTE -> Color(0xFFF28A3C)
        com.vitube.music.data.Style.PAPER -> fg
        else -> lerp(art, Color.White, 0.35f)
    }
    val levels = if (style == com.vitube.music.data.Style.VISUALIZER || style == com.vitube.music.data.Style.CASSETTE) rememberLevels(p.playing && !p.buffering, data.realVisualizer) else null
    var fullViz by remember { mutableStateOf(false) }
    var panel by remember { mutableIntStateOf(if (data.lyricsFirst) 1 else -1) } // -1 closed, 0 up next, 1 lyrics, 2 related
    var addTo by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }
    var playMenu by remember { mutableStateOf(false) }
    var remaining by remember { mutableStateOf(false) }
    // Swipe down to close.
    val dragY = remember { Animatable(0f) }
    // Swipe the artwork sideways to change songs.
    val swipeX = remember { Animatable(0f) }
    BackHandler { if (panel >= 0) panel = -1 else onClose() }

    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = dragY.value; alpha = 1f - (dragY.value / 2500f).coerceIn(0f, 0.4f) }
            .background(Color.Black)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (dragY.value > with(density) { 140.dp.toPx() }) onClose() else dragY.animateTo(0f)
                        }
                    },
                    onDragCancel = { scope.launch { dragY.animateTo(0f) } },
                ) { change, amount ->
                    change.consume()
                    scope.launch { dragY.snapTo((dragY.value + amount).coerceAtLeast(0f)) }
                }
            },
    ) {
        // Background in the chosen style (blurred artwork, vinyl grain, neon grid, glass…).
        StyleBackground(style, song, art, levels)

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // top bar
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.KeyboardArrowDown, "Close", Modifier.size(32.dp), tint = fg) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PLAYING FROM", style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
                    Text(st.queueTitle.ifBlank { "Your queue" }, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More", tint = fg) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (song != null) {
                            DropdownMenuItem(text = { Text("Start radio") }, leadingIcon = { Icon(Icons.Default.Radio, null) }, onClick = { menu = false; MusicPlayer.startRadio(song) })
                            DropdownMenuItem(text = { Text("Watch video in ViTube") }, leadingIcon = { Icon(Icons.Default.OndemandVideo, null) }, onClick = {
                                menu = false; MusicPlayer.exo.pause(); openInViTube(context, song)
                            })
                            DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Default.Share, null) }, onClick = { menu = false; share(context, song) })
                        }
                        DropdownMenuItem(text = { Text("Speed") }, leadingIcon = { Icon(Icons.Default.Speed, null) }, onClick = { menu = false; speedMenu = true })
                        DropdownMenuItem(text = { Text(sleep?.let { "Sleep timer: $it" } ?: "Sleep timer") }, leadingIcon = { Icon(Icons.Default.Bedtime, null) }, onClick = { menu = false; sleepMenu = true })
                        DropdownMenuItem(text = { Text("Equalizer & sound") }, leadingIcon = { Icon(Icons.Default.Equalizer, null) }, onClick = { menu = false; UiEvents.route("equalizer") })
                        if (style == com.vitube.music.data.Style.VISUALIZER) DropdownMenuItem(text = { Text("Full-screen visualizer") }, leadingIcon = { Icon(Icons.Default.GraphicEq, null) }, onClick = { menu = false; fullViz = true })
                        DropdownMenuItem(text = { Text("Change style") }, leadingIcon = { Icon(Icons.Default.Palette, null) }, onClick = { menu = false; UiEvents.route("settings") })
                    }
                    SpeedMenu(speedMenu) { speedMenu = false }
                    SleepMenu(sleepMenu, sleep) { sleepMenu = false }
                }
            }

            Spacer(Modifier.weight(0.5f))
            // artwork — swipe sideways for next / previous
            Box(
                Modifier.widthIn(max = 440.dp).fillMaxWidth().aspectRatio(1f)
                    .graphicsLayer {
                        translationX = swipeX.value
                        // Glass tilts in 3D as you swipe; the others lean.
                        if (style == com.vitube.music.data.Style.GLASS) { rotationY = swipeX.value / 18f; cameraDistance = 14f * density.density } else { rotationZ = swipeX.value / 60f }
                        alpha = 1f - (abs(swipeX.value) / 1400f).coerceIn(0f, 0.6f)
                    }
                    .pointerInput(st.index) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    val limit = with(density) { 90.dp.toPx() }
                                    when {
                                        swipeX.value < -limit -> { swipeX.animateTo(-size.width.toFloat(), tween(160)); MusicPlayer.next(); swipeX.snapTo(size.width.toFloat()); swipeX.animateTo(0f, tween(220)) }
                                        swipeX.value > limit -> { swipeX.animateTo(size.width.toFloat(), tween(160)); MusicPlayer.previous(); swipeX.snapTo(-size.width.toFloat()); swipeX.animateTo(0f, tween(220)) }
                                        else -> swipeX.animateTo(0f)
                                    }
                                }
                            },
                            onDragCancel = { scope.launch { swipeX.animateTo(0f) } },
                        ) { change, amount -> change.consume(); scope.launch { swipeX.snapTo(swipeX.value + amount) } }
                    }
                    .clickable(enabled = song != null) { panel = 1 },
                contentAlignment = Alignment.Center,
            ) {
                if (song != null) StyleStage(style, song, artModifier, p.playing && !p.buffering, p.position, p.duration, levels, art) { MusicPlayer.seekTo(it) }
                if (st.loading || p.buffering) CircularProgressIndicator(color = fg)
            }
            Spacer(Modifier.weight(0.4f))

            // Glass: the controls sit on a frosted panel.
            Column(
                if (style == com.vitube.music.data.Style.GLASS) Modifier.clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.12f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(28.dp)).padding(horizontal = 14.dp, vertical = 10.dp) else Modifier,
            ) {
            // title / artist / actions
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        song?.title?.ifBlank { "Loading…" } ?: "Nothing playing", style = MaterialTheme.typography.headlineSmall, color = fg,
                        maxLines = 1, modifier = Modifier.basicMarquee(),
                    )
                    Text(
                        song?.let { Music.artist(it) }.orEmpty(), style = MaterialTheme.typography.titleMedium, color = fg.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(enabled = song != null) { song?.let { UiEvents.openArtist(Music.artist(it)) } },
                    )
                }
                if (song != null) {
                    val liked = data.liked.any { it.id == song.id }
                    BounceIconButton(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Like", tint = if (liked) Color(0xFFFF5C8A) else fg) {
                        UiEvents.message(if (MusicApp.instance.store.toggleLike(song)) "Added to Liked songs" else "Removed from Liked songs")
                    }
                    BounceIconButton(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist", tint = fg) { addTo = true }
                    val downloaded = data.downloads.any { it.song.id == song.id }
                    val progress = dl[song.id]
                    when {
                        progress != null -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = fg) }
                        downloaded -> BounceIconButton(Icons.Default.CheckCircle, "Downloaded", tint = fg) { UiEvents.message("Downloaded · plays offline") }
                        else -> BounceIconButton(Icons.Default.Download, "Download", tint = fg) { AudioDownloads.start(context, song); UiEvents.message("Downloading…") }
                    }
                }
            }
            st.error?.let { Text(it, color = Color(0xFFFFB4B4), style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) }

            // wavy seek bar
            StyledSeekBar(style, p.position, p.duration, p.playing && !p.buffering, fg, accent, Modifier.fillMaxWidth().padding(top = 14.dp)) { MusicPlayer.seekTo(it) }
            Row(Modifier.fillMaxWidth()) {
                Text(Fmt.duration(p.position / 1000).ifBlank { "0:00" }, style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.75f))
                Spacer(Modifier.weight(1f))
                Text(
                    if (remaining && p.duration > 0) "−" + Fmt.duration((p.duration - p.position).coerceAtLeast(0) / 1000).ifBlank { "0:00" } else Fmt.duration(p.duration / 1000).ifBlank { "0:00" },
                    style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.75f),
                    modifier = Modifier.clickable { remaining = !remaining },
                )
            }

            // transport controls (Cassette: chunky deck keys)
            if (style == com.vitube.music.data.Style.CASSETTE) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { MusicPlayer.toggleShuffle() }) { Icon(Icons.Default.Shuffle, "Shuffle", tint = if (st.shuffle) accent else fg.copy(alpha = 0.6f)) }
                CassetteKeys(p.playing, Modifier.weight(1f))
                IconButton(onClick = { MusicPlayer.cycleRepeat() }) {
                    Icon(if (st.repeat == Repeat.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, "Repeat", tint = if (st.repeat != Repeat.OFF) accent else fg.copy(alpha = 0.6f))
                }
            } else Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { MusicPlayer.toggleShuffle() }) {
                    Icon(Icons.Default.Shuffle, "Shuffle", tint = if (st.shuffle) art.copy(alpha = 1f).let { lerp(it, fg, 0.35f) } else fg.copy(alpha = 0.6f))
                }
                IconButton(onClick = { MusicPlayer.previous() }) { Icon(Icons.Default.SkipPrevious, "Previous", Modifier.size(36.dp), tint = fg) }
                IconButton(onClick = { MusicPlayer.seekBy(-10_000) }) { Icon(Icons.Default.Replay10, "Back 10 seconds", Modifier.size(28.dp), tint = fg) }
                Box {
                    // Tap: play / pause. Long-press: speed and sleep timer shortcuts.
                    Box(
                        Modifier.size(74.dp).clip(CircleShape).background(fg)
                            .combinedClickable(onClick = { MusicPlayer.togglePlay() }, onLongClick = { playMenu = true }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (p.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (p.playing) "Pause" else "Play", Modifier.size(42.dp), tint = if (paperLight) Color.White else if (style == com.vitube.music.data.Style.NEON) Color(0xFF0D0221) else art.deep(0.35f))
                    }
                    DropdownMenu(expanded = playMenu, onDismissRequest = { playMenu = false }) {
                        Text("Speed", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                        Row(Modifier.padding(horizontal = 8.dp)) {
                            listOf(0.75f, 1f, 1.25f, 1.5f).forEach { s -> TextButton(onClick = { playMenu = false; MusicPlayer.setSpeed(s) }) { Text(if (s == 1f) "1×" else "${s}×") } }
                        }
                        HorizontalDivider()
                        Text("Sleep timer", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                        Row(Modifier.padding(horizontal = 8.dp)) {
                            listOf(15, 30, 60).forEach { m -> TextButton(onClick = { playMenu = false; MusicPlayer.sleepIn(m) }) { Text("$m min") } }
                            TextButton(onClick = { playMenu = false; MusicPlayer.sleepAtEndOfSong() }) { Text("Song end") }
                        }
                    }
                }
                IconButton(onClick = { MusicPlayer.seekBy(10_000) }) { Icon(Icons.Default.Forward10, "Forward 10 seconds", Modifier.size(28.dp), tint = fg) }
                IconButton(onClick = { MusicPlayer.next() }) { Icon(Icons.Default.SkipNext, "Next", Modifier.size(36.dp), tint = fg) }
                IconButton(onClick = { MusicPlayer.cycleRepeat() }) {
                    Icon(
                        if (st.repeat == Repeat.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, "Repeat",
                        tint = if (st.repeat != Repeat.OFF) lerp(art, fg, 0.35f) else fg.copy(alpha = 0.6f),
                    )
                }
            }
            }
            if (sleep != null) Text("Sleep timer · $sleep", style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
            Spacer(Modifier.weight(0.3f))
            // Up next · Lyrics · Related
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("Up next", "Lyrics", "Related").forEachIndexed { i, label ->
                    TextButton(onClick = { panel = i }, enabled = song != null) { Text(label.uppercase(), color = fg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
                }
            }
        }

        if (fullViz && song != null) FullVisualizer(song, art, levels ?: FloatArray(BANDS)) { fullViz = false }

        // the tab panel slides up over the player
        AnimatedVisibility(panel >= 0 && song != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            if (song != null) PlayerPanel(song, art, panel.coerceAtLeast(0), p.position, onTab = { panel = it }, onClose = { panel = -1 })
        }
    }

    if (addTo && song != null) AddToPlaylistsDialog(listOf(song)) { addTo = false }
}

@Composable
private fun SpeedMenu(open: Boolean, onDismiss: () -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { s ->
            DropdownMenuItem(text = { Text(if (s == 1f) "Normal" else "${s}×") }, onClick = { onDismiss(); MusicPlayer.setSpeed(s) })
        }
    }
}

@Composable
private fun SleepMenu(open: Boolean, current: String?, onDismiss: () -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        if (current != null) DropdownMenuItem(text = { Text("Turn off") }, onClick = { onDismiss(); MusicPlayer.cancelSleep() })
        listOf(5, 10, 15, 30, 45, 60).forEach { m -> DropdownMenuItem(text = { Text("$m minutes") }, onClick = { onDismiss(); MusicPlayer.sleepIn(m) }) }
        DropdownMenuItem(text = { Text("End of song") }, onClick = { onDismiss(); MusicPlayer.sleepAtEndOfSong() })
    }
}

/**
 * Seek bar whose played part is a gently moving wave while music plays (flat when paused).
 * Tap or drag anywhere on it to seek.
 */
@Composable
fun WavySeekBar(position: Long, duration: Long, playing: Boolean, color: Color, modifier: Modifier = Modifier, onSeek: (Long) -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val amp by animateFloatAsState(if (playing && drag == null) 1f else 0f, tween(400), label = "amp")
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val fraction = drag ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Canvas(
        modifier.height(28.dp)
            .pointerInput(duration) {
                detectTapGestures { o -> if (duration > 0) onSeek((o.x / size.width * duration).toLong().coerceIn(0, duration)) }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let { if (duration > 0) onSeek((it * duration).toLong()) }; drag = null },
                    onDragCancel = { drag = null },
                ) { change, _ -> change.consume(); drag = (change.position.x / size.width).coerceIn(0f, 1f) }
            },
    ) {
        val mid = size.height / 2
        val x = size.width * fraction
        val stroke = 4.dp.toPx()
        // remaining part: thin straight line
        drawLine(color.copy(alpha = 0.3f), Offset(x, mid), Offset(size.width, mid), stroke, StrokeCap.Round)
        // played part: wave
        val path = Path()
        val wavelength = 30.dp.toPx()
        val a = 3.5.dp.toPx() * amp
        var px = 0f
        path.moveTo(0f, mid)
        while (px <= x) {
            path.lineTo(px, mid + a * sin(px / wavelength * 2 * PI.toFloat() - phase))
            px += 2f
        }
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
        // thumb
        drawRoundRect(color, Offset(x - 3.dp.toPx(), mid - 9.dp.toPx()), androidx.compose.ui.geometry.Size(6.dp.toPx(), 18.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
    }
}

/** Up next / Lyrics / Related, over a blurred copy of the artwork. */
@Composable
private fun PlayerPanel(song: Video, art: Color, tab: Int, position: Long, onTab: (Int) -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (Build.VERSION.SDK_INT >= 31) Artwork(song, Modifier.fillMaxSize().blur(100.dp).graphicsLayer { alpha = 0.6f }, corner = 0.dp)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(art.deep(0.35f).copy(alpha = 0.9f), Color.Black.copy(alpha = 0.92f)))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.KeyboardArrowDown, "Back to player", Modifier.size(30.dp), tint = Color.White) }
                Artwork(song, Modifier.size(40.dp), corner = 8.dp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(song.title, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Music.artist(song), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
                }
                IconButton(onClick = { MusicPlayer.togglePlay() }) {
                    val playing by MusicPlayer.playing.collectAsStateWithLifecycle()
                    Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", tint = Color.White)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Up next", "Lyrics", "Related").forEachIndexed { i, label ->
                    val sel = i == tab
                    Surface(
                        onClick = { onTab(i) }, shape = RoundedCornerShape(50),
                        color = if (sel) Color.White else Color.White.copy(alpha = 0.12f),
                    ) {
                        Text(label, color = if (sel) Color.Black else Color.White, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                MaterialTheme(colorScheme = PanelScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
                    when (tab) {
                        0 -> QueueList()
                        1 -> LyricsView(song, position, Modifier.fillMaxSize().padding(horizontal = 24.dp), big = true)
                        else -> RelatedList(song)
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueList() {
    val st by MusicPlayer.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState(initialFirstVisibleItemIndex = st.index.coerceAtLeast(0))
    var saving by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${st.queue.size} songs", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
            TextButton(onClick = { saving = true }, enabled = st.queue.isNotEmpty()) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = Color.White); Text(" Save as playlist", color = Color.White)
            }
        }
        LazyColumn(state = list) {
            itemsIndexed(st.queue, key = { i, s -> "$i${s.id}" }) { i, s ->
                val actions = buildList {
                    if (i != st.index) add(SongAction("Remove from queue", Icons.Default.Close) { MusicPlayer.removeFromQueue(i) })
                    if (i > 0) add(SongAction("Move up", Icons.Default.ArrowUpward) { MusicPlayer.moveInQueue(i, i - 1) })
                    if (i < st.queue.size - 1) add(SongAction("Move down", Icons.Default.ArrowDownward) { MusicPlayer.moveInQueue(i, i + 1) })
                }
                Box(Modifier.background(if (i == st.index) Color.White.copy(alpha = 0.10f) else Color.Transparent)) {
                    SongRow(s, onClick = { MusicPlayer.skipTo(i) }, playing = i == st.index, extra = actions)
                }
            }
        }
    }
    if (saving) NameDialog("Save queue as playlist", st.queueTitle, "Save", { saving = false }) { MusicPlayer.saveQueueAsPlaylist(it) }
}

private val relatedCache = HashMap<String, List<Video>>()

@Composable
private fun RelatedList(song: Video) {
    var songs by remember(song.id) { mutableStateOf(relatedCache[song.id]) }
    LaunchedEffect(song.id) {
        if (songs == null) songs = runCatching { YouTube.radio(song.id, 30).filterNot { it.id == song.id } }.getOrDefault(emptyList()).also { relatedCache[song.id] = it }
    }
    val l = songs
    when {
        l == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(24.dp))
        l.isEmpty() -> EmptyMessage("Nothing related found")
        else -> LazyColumn {
            itemsIndexed(l, key = { i, s -> "r$i${s.id}" }) { i, s -> SongRow(s, onClick = { MusicPlayer.playList(l, i, "Related to ${song.title}") }) }
        }
    }
}

/**
 * Floating mini player above the tabs: tinted with the artwork colour, tap to open, swipe
 * sideways to skip.
 */
@Composable
fun MiniPlayer(onOpen: () -> Unit, modifier: Modifier = Modifier, artModifier: Modifier = Modifier) {
    val st by MusicPlayer.state.collectAsStateWithLifecycle()
    val song = st.current ?: return
    val p = rememberProgress()
    val art by rememberArtColor(song)
    var drag by remember { mutableFloatStateOf(0f) }
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val style = LocalStyle.current
    val shape = RoundedCornerShape(if (style == Style.PAPER) 4.dp else if (style == Style.CASSETTE) 6.dp else 18.dp)
    val bg = when (style) {
        Style.PAPER -> MaterialTheme.colorScheme.surface
        Style.NEON -> Color(0xFF1C0840)
        Style.GLASS -> lerp(surface, art, 0.25f).copy(alpha = 0.82f)
        else -> lerp(surface, art, 0.35f)
    }
    val edge = when (style) {
        Style.PAPER -> Modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape)
        Style.NEON -> Modifier.border(1.5.dp, Color(0xFFFF2E97), shape)
        Style.GLASS -> Modifier.border(1.dp, Color.White.copy(alpha = 0.3f), shape)
        else -> Modifier
    }
    // Vinyl: the thumbnail is a little record that spins while playing.
    var spin by remember { mutableFloatStateOf(0f) }
    if (style == Style.VINYL) LaunchedEffect(p.playing) {
        if (!p.playing) return@LaunchedEffect
        var last = 0L
        while (true) androidx.compose.runtime.withFrameNanos { t -> if (last != 0L) spin = (spin + (t - last) / 1e9f * 198f) % 360f; last = t }
    }
    Surface(
        shape = shape, shadowElevation = if (style == Style.PAPER) 0.dp else 6.dp,
        color = bg,
        modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp).fillMaxWidth().then(edge)
            .clickable(onClick = onOpen)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = {
                        if (drag < -120f) MusicPlayer.next() else if (drag > 120f) MusicPlayer.previous()
                        drag = 0f
                    },
                    onDragCancel = { drag = 0f },
                ) { _, amount -> drag += amount }
            },
    ) {
        Column {
            Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).graphicsLayer { translationX = drag / 3; if (style == Style.VINYL) rotationZ = spin }) {
                    if (style == Style.VINYL) {
                        Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFF0E0E0E)), contentAlignment = Alignment.Center) {
                            Artwork(song, artModifier.fillMaxSize(0.5f), corner = 100.dp)
                        }
                    } else Artwork(song, artModifier.fillMaxSize(), corner = 10.dp)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(song.title.ifBlank { "Loading…" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.basicMarquee())
                    Text(Music.artist(song), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { MusicPlayer.togglePlay() }) {
                    if (st.loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    else Icon(if (p.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (p.playing) "Pause" else "Play", Modifier.size(30.dp))
                }
                IconButton(onClick = { MusicPlayer.next() }) { Icon(Icons.Default.SkipNext, "Next") }
            }
            // progress
            Box(Modifier.padding(horizontal = 14.dp).padding(bottom = 6.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))) {
                Box(Modifier.fillMaxWidth(if (p.duration > 0) (p.position.toFloat() / p.duration).coerceIn(0f, 1f) else 0f).height(3.dp).background(lerp(art, Color.White, 0.2f)))
            }
        }
    }
}
