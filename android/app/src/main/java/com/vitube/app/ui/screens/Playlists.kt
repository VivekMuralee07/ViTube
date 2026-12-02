package com.vitube.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.filled.Download
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Paged
import com.vitube.app.data.PlaylistRef
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.data.YouTube.toVideo
import com.vitube.app.player.PlayerManager
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.LocalSnackbar
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.ErrorState
import com.vitube.app.ui.components.LoadMoreEffect
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.MenuAction
import com.vitube.app.ui.components.VideoRow
import com.vitube.app.ui.theme.BrandGradient

private val app get() = ViTubeApp.instance

@Composable
private fun PlaylistHeader(title: String, subtitle: String, thumb: String?, description: String, local: Boolean, buttons: @Composable () -> Unit) {
    val nav = LocalNav.current
    Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(BrandGradient[0].copy(alpha = 0.28f), MaterialTheme.colorScheme.background)))) {
        IconButton(onClick = { nav.back() }, modifier = Modifier.statusBarsPadding()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(BrandGradient))) {
            if (thumb != null) AsyncImage(thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Outlined.PlaylistPlay, null, Modifier.size(64.dp).align(Alignment.Center))
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp))
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (local) { Icon(Icons.Default.Lock, null, Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp))
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { buttons() }
    }
}

@Composable
private fun PlayButtons(videos: List<Video>, title: String, audioOnly: Boolean = false) {
    val nav = LocalNav.current
    Button(onClick = { PlayerManager.playQueue(videos, 0, title, audioOnly); nav.watch() }, enabled = videos.isNotEmpty()) { Icon(Icons.Default.PlayArrow, null); Text(" Play all") }
    FilledTonalButton(onClick = { PlayerManager.playQueue(videos.shuffled(), 0, "$title (shuffled)", audioOnly); nav.watch() }, enabled = videos.isNotEmpty()) { Icon(Icons.Default.Shuffle, null); Text(" Shuffle") }
    DownloadAllButton(videos)
}

/** Downloads every video of the list (pick a quality first). */
@Composable
private fun DownloadAllButton(videos: List<Video>) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val snackbar = com.vitube.app.ui.LocalSnackbar.current
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        androidx.compose.material3.IconButton(onClick = { open = true }, enabled = videos.isNotEmpty()) { Icon(Icons.Default.Download, "Download all") }
        androidx.compose.material3.DropdownMenu(open, { open = false }) {
            Text("Download ${videos.size} videos", style = androidx.compose.material3.MaterialTheme.typography.labelMedium, modifier = androidx.compose.ui.Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            listOf(1080 to "1080p", 720 to "720p", 480 to "480p (smaller)", 0 to "Audio only").forEach { (q, label) ->
                androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = {
                    open = false
                    com.vitube.app.data.Downloads.enqueueAll(context, videos, q)
                    snackbar("Downloading ${videos.size} videos · see Library → Downloads")
                })
            }
        }
    }
}

/** A YouTube playlist. */
@Composable
fun PlaylistScreen(id: String) {
    val nav = LocalNav.current
    val snackbar = LocalSnackbar.current
    val lib by app.library.state.collectAsStateWithLifecycle()
    var ref by remember { mutableStateOf<PlaylistRef?>(null) }
    var desc by remember { mutableStateOf("") }
    val videos = remember { mutableStateListOf<Video>() }
    var next by remember { mutableStateOf<(suspend () -> Paged<Video>)?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    LaunchedEffect(id, reload) {
        error = null
        runCatching { YouTube.playlist(id) }.onSuccess { (r, d, page) ->
            ref = r; desc = d; videos.clear(); videos.addAll(page.items); next = page.next
        }.onFailure { error = it.message ?: "Could not load playlist" }
    }
    LoadMoreEffect(listState, next != null) {
        val more = next?.invoke() ?: return@LoadMoreEffect
        videos.addAll(more.items); next = more.next
    }
    val r = ref
    if (r == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            if (error != null) ErrorState(error!!) { reload++ } else Loading()
        }
        return
    }
    val saved = lib.savedPlaylists.any { it.id == id }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        item {
            PlaylistHeader(r.title, listOfNotNull(r.uploader.ifBlank { null }, if (r.count >= 0) "${r.count} videos" else null).joinToString(" · "), r.thumbnail ?: videos.firstOrNull()?.thumb, desc, false) {
                PlayButtons(videos, r.title)
                IconButton(onClick = { snackbar(if (app.library.toggleSavedPlaylist(r)) "Saved to library" else "Removed from library") }) {
                    Icon(if (saved) Icons.Default.Check else Icons.AutoMirrored.Filled.PlaylistAdd, "Save")
                }
                IconButton(onClick = {
                    val pl = app.library.createPlaylist(r.title, videos.toList(), desc)
                    snackbar("Copied into a private playlist")
                    nav.playlist(pl.id)
                }) { Icon(Icons.Default.ContentCopy, "Copy to local playlist") }
            }
        }
        itemsIndexed(videos, key = { i, v -> "$i${v.id}" }) { i, v -> VideoRow(v, videos, r.title) { PlayerManager.playQueue(videos, i, r.title); nav.watch() } }
        if (next != null) item { Loading() }
    }
}

/** Watch later (WL), Liked videos (LL) or a private local playlist. */
@Composable
fun LocalPlaylistScreen(id: String) {
    val nav = LocalNav.current
    val snackbar = LocalSnackbar.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val lib by app.library.state.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val local = lib.playlists.firstOrNull { it.id == id }
    val (title, videos) = when (id) {
        "WL" -> "Watch later" to lib.watchLater
        "LL" -> "Liked videos" to lib.liked
        else -> (local?.title ?: "Playlist") to (local?.videos ?: emptyList())
    }
    // Imported entries may only have an id: fetch their titles lazily.
    LaunchedEffect(id, videos.size) {
        val missing = videos.filter { it.title.isBlank() }.take(30)
        if (missing.isEmpty()) return@LaunchedEffect
        val found = mutableMapOf<String, Video>()
        missing.forEach { v -> runCatching { YouTube.stream(v.id).toVideo() }.onSuccess { found[v.id] = it } }
        if (found.isNotEmpty()) app.library.patchVideos(found)
    }
    if (id.startsWith("local-") && local == null) {
        Column(Modifier.statusBarsPadding()) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            EmptyState(Icons.Outlined.PlaylistPlay, "Playlist not found")
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PlaylistHeader(title, "Private · ${videos.size} ${if (local?.music == true) "songs · music playlist" else "videos"} · stored on this device", videos.firstOrNull()?.thumb, local?.description.orEmpty(), true) {
                PlayButtons(videos, title)
                if (local?.music == true) androidx.compose.material3.TextButton(onClick = { com.vitube.app.ui.ViMusic.play(context, videos, 0, title) }, enabled = videos.isNotEmpty()) { Text("Play in ViMusic") }
                if (local != null) {
                    IconButton(onClick = { renaming = true }) { Icon(Icons.Default.Edit, "Rename") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete") }
                }
            }
        }
        if (videos.isEmpty()) item { EmptyState(Icons.Outlined.PlaylistPlay, "No videos yet", "Use “Save” on any video to add it here.") }
        itemsIndexed(videos, key = { _, v -> v.id }) { i, v ->
            val actions = buildList {
                add(MenuAction("Remove from $title", Icons.Default.Delete) {
                    when (id) {
                        "WL" -> app.library.toggleWatchLater(v)
                        "LL" -> app.library.toggleLike(v)
                        else -> app.library.removeFromPlaylist(id, v.id)
                    }
                    snackbar("Removed")
                })
                if (local != null && i > 0) add(MenuAction("Move up", Icons.Default.ArrowUpward) { app.library.moveInPlaylist(id, i, i - 1) })
                if (local != null && i < videos.size - 1) add(MenuAction("Move down", Icons.Default.ArrowDownward) { app.library.moveInPlaylist(id, i, i + 1) })
            }
            VideoRow(v, extraMenu = actions) { PlayerManager.playQueue(videos, i, title); nav.watch() }
        }
    }
    if (renaming && local != null) {
        var name by remember { mutableStateOf(local.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename playlist") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { app.library.renamePlaylist(id, name.trim()); renaming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete “$title”?") },
            text = { Text("This cannot be undone.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; app.library.deletePlaylist(id); nav.back() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
