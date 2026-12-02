package com.vitube.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.vitube.app.ui.components.Fmt
import com.vitube.music.MusicApp
import com.vitube.music.data.AudioDownloads
import com.vitube.music.data.Music
import com.vitube.music.player.MusicPlayer
import com.vitube.music.player.Repeat
import kotlinx.coroutines.delay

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
            delay(200)
        }
    }
    return Progress(pos, dur, playing, buffering)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlaying(onClose: () -> Unit) {
    val st by MusicPlayer.state.collectAsStateWithLifecycle()
    val data by MusicApp.instance.store.state.collectAsStateWithLifecycle()
    val dl by AudioDownloads.progress.collectAsStateWithLifecycle()
    val sleep by MusicPlayer.sleepLabel.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val p = rememberProgress()
    var queueOpen by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    var showLyrics by remember { mutableStateOf(data.lyricsFirst) }
    BackHandler(onBack = onClose)

    val song = st.current
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background)))
            .clickable(enabled = false) {},
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // top bar
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.KeyboardArrowDown, "Close", Modifier.size(32.dp)) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PLAYING FROM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(st.queueTitle.ifBlank { "Your queue" }, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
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
                    }
                    DropdownMenu(expanded = speedMenu, onDismissRequest = { speedMenu = false }) {
                        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { s ->
                            DropdownMenuItem(text = { Text(if (s == 1f) "Normal" else "${s}×") }, onClick = { speedMenu = false; MusicPlayer.setSpeed(s) })
                        }
                    }
                    DropdownMenu(expanded = sleepMenu, onDismissRequest = { sleepMenu = false }) {
                        if (sleep != null) DropdownMenuItem(text = { Text("Turn off") }, onClick = { sleepMenu = false; MusicPlayer.cancelSleep() })
                        listOf(5, 10, 15, 30, 45, 60).forEach { m -> DropdownMenuItem(text = { Text("$m minutes") }, onClick = { sleepMenu = false; MusicPlayer.sleepIn(m) }) }
                        DropdownMenuItem(text = { Text("End of song") }, onClick = { sleepMenu = false; MusicPlayer.sleepAtEndOfSong() })
                    }
                }
            }

            if (showLyrics && song != null) {
                LyricsView(song, p.position, Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp))
            } else {
                Spacer(Modifier.weight(0.6f))
                // artwork (tap for lyrics)
                Box(
                    Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)).clickable(enabled = song != null) { showLyrics = true },
                    contentAlignment = Alignment.Center,
                ) {
                    if (song != null) Artwork(song, Modifier.fillMaxSize(), corner = 20.dp, hq = true)
                    if (st.loading || p.buffering) CircularProgressIndicator(color = Color.White)
                }
                Spacer(Modifier.weight(0.5f))
            }

            // title / artist / actions
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(song?.title?.ifBlank { "Loading…" } ?: "Nothing playing", style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        song?.let { Music.artist(it) }.orEmpty(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(enabled = song != null) { song?.let { UiEvents.openArtist(Music.artist(it)) } },
                    )
                }
                if (song != null) {
                    val liked = data.liked.any { it.id == song.id }
                    IconButton(onClick = { UiEvents.message(if (MusicApp.instance.store.toggleLike(song)) "Added to Liked songs" else "Removed from Liked songs") }) {
                        Icon(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Like", tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = { addTo = true }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") }
                    val downloaded = data.downloads.any { it.song.id == song.id }
                    val progress = dl[song.id]
                    IconButton(onClick = {
                        if (!downloaded && progress == null) { AudioDownloads.start(context, song); UiEvents.message("Downloading…") }
                    }) {
                        when {
                            downloaded -> Icon(Icons.Default.CheckCircle, "Downloaded", tint = MaterialTheme.colorScheme.primary)
                            progress != null -> CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            else -> Icon(Icons.Default.Download, "Download")
                        }
                    }
                }
            }
            st.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) }

            // seek bar
            val dur = p.duration.toFloat().coerceAtLeast(1f)
            Slider(
                value = dragging ?: (p.position / dur).coerceIn(0f, 1f),
                onValueChange = { dragging = it },
                onValueChangeFinished = { dragging?.let { MusicPlayer.seekTo((it * dur).toLong()) }; dragging = null },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            Row(Modifier.fillMaxWidth()) {
                Text(Fmt.duration(((dragging?.times(dur))?.toLong() ?: p.position) / 1000).ifBlank { "0:00" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(Fmt.duration(p.duration / 1000).ifBlank { "0:00" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // transport controls
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { MusicPlayer.toggleShuffle() }) {
                    Icon(Icons.Default.Shuffle, "Shuffle", tint = if (st.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { MusicPlayer.previous() }) { Icon(Icons.Default.SkipPrevious, "Previous", Modifier.size(36.dp)) }
                IconButton(onClick = { MusicPlayer.seekBy(-10_000) }) { Icon(Icons.Default.Replay10, "Back 10 seconds", Modifier.size(30.dp)) }
                FilledIconButton(
                    onClick = { MusicPlayer.togglePlay() }, modifier = Modifier.size(72.dp), shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) { Icon(if (p.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (p.playing) "Pause" else "Play", Modifier.size(40.dp)) }
                IconButton(onClick = { MusicPlayer.seekBy(10_000) }) { Icon(Icons.Default.Forward10, "Forward 10 seconds", Modifier.size(30.dp)) }
                IconButton(onClick = { MusicPlayer.next() }) { Icon(Icons.Default.SkipNext, "Next", Modifier.size(36.dp)) }
                IconButton(onClick = { MusicPlayer.cycleRepeat() }) {
                    Icon(
                        if (st.repeat == Repeat.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, "Repeat",
                        tint = if (st.repeat != Repeat.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.weight(if (showLyrics) 0.05f else 0.4f))
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton(onClick = { showLyrics = !showLyrics }, enabled = song != null) {
                    Icon(Icons.AutoMirrored.Filled.Notes, null)
                    Text(if (showLyrics) "  Artwork" else "  Lyrics")
                }
                TextButton(onClick = { queueOpen = true }) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, null)
                    Text("  Up next · ${(st.queue.size - st.index - 1).coerceAtLeast(0)}")
                }
            }
        }
    }

    if (addTo && song != null) AddToPlaylistsDialog(listOf(song)) { addTo = false }
    if (queueOpen) ModalBottomSheet(onDismissRequest = { queueOpen = false }) { QueueSheet() }
}

@Composable
private fun QueueSheet() {
    val st by MusicPlayer.state.collectAsStateWithLifecycle()
    val list = rememberLazyListState(initialFirstVisibleItemIndex = st.index.coerceAtLeast(0))
    var saving by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().height(560.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Queue", style = MaterialTheme.typography.titleLarge)
                Text("${st.queue.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { saving = true }, enabled = st.queue.isNotEmpty()) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null); Text(" Save as playlist")
            }
        }
        if (saving) NameDialog("Save queue as playlist", st.queueTitle, "Save", { saving = false }) { MusicPlayer.saveQueueAsPlaylist(it) }
        HorizontalDivider(Modifier.padding(top = 8.dp))
        LazyColumn(state = list) {
            itemsIndexed(st.queue, key = { i, s -> "$i${s.id}" }) { i, s ->
                val actions = buildList {
                    if (i != st.index) add(SongAction("Remove from queue", Icons.Default.Close) { MusicPlayer.removeFromQueue(i) })
                    if (i > 0) add(SongAction("Move up", Icons.Default.ArrowUpward) { MusicPlayer.moveInQueue(i, i - 1) })
                    if (i < st.queue.size - 1) add(SongAction("Move down", Icons.Default.ArrowDownward) { MusicPlayer.moveInQueue(i, i + 1) })
                }
                Box(Modifier.background(if (i == st.index) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent)) {
                    SongRow(s, onClick = { MusicPlayer.skipTo(i) }, playing = i == st.index, extra = actions)
                }
            }
        }
    }
}

/** Compact player above the bottom bar: tap to open, swipe-free close button. */
@Composable
fun MiniPlayer(onOpen: () -> Unit) {
    val st by MusicPlayer.state.collectAsStateWithLifecycle()
    val song = st.current ?: return
    val p = rememberProgress()
    var drag by remember { mutableFloatStateOf(0f) }
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onOpen)
            .pointerInput(Unit) {
                // Swipe left for the next song, right for the previous one.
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
        Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(if (p.duration > 0) (p.position.toFloat() / p.duration).coerceIn(0f, 1f) else 0f).height(2.dp).background(MaterialTheme.colorScheme.primary))
        }
        Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(song, Modifier.size(46.dp).graphicsLayer { translationX = drag / 3 }, corner = 6.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(song.title.ifBlank { "Loading…" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Music.artist(song), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start)
            }
            IconButton(onClick = { MusicPlayer.previous() }) { Icon(Icons.Default.SkipPrevious, "Previous") }
            IconButton(onClick = { MusicPlayer.togglePlay() }) {
                if (st.loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else Icon(if (p.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (p.playing) "Pause" else "Play")
            }
            IconButton(onClick = { MusicPlayer.next() }) { Icon(Icons.Default.SkipNext, "Next") }
            IconButton(onClick = { MusicPlayer.stop() }) { Icon(Icons.Default.Close, "Close", Modifier.clip(CircleShape)) }
        }
    }
}
