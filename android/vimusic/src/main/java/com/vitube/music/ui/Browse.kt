package com.vitube.music.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.vitube.app.data.Channel
import com.vitube.app.data.PlaylistRef
import com.vitube.app.data.Video
import com.vitube.music.MusicApp
import com.vitube.music.data.Music
import com.vitube.music.player.MusicPlayer

private val store get() = MusicApp.instance.store

/** Album / playlist tile (square cover, title, artist). */
@Composable
fun AlbumTile(a: PlaylistRef, onClick: () -> Unit) {
    Column(Modifier.width(150.dp).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Album, null, Modifier.size(40.dp), tint = Color.White)
            if (a.thumbnail != null) AsyncImage(a.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Text(a.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(a.uploader, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Album / playlist as a list row. */
@Composable
fun AlbumRow(a: PlaylistRef, kind: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
            Icon(if (kind == "Album") Icons.Default.Album else Icons.AutoMirrored.Filled.QueueMusic, null, tint = Color.White)
            if (a.thumbnail != null) AsyncImage(a.thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(a.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(kind, a.uploader, if (a.count > 0) "${a.count} songs" else "").filter { it.isNotBlank() }.joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun ArtistRow(c: Channel, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Person, null, tint = Color.White)
            if (c.avatar != null) AsyncImage(c.avatar, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(c.name.removeSuffix(" - Topic"), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Artist", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** An artist: play / shuffle / radio, top songs, albums and singles. */
@Composable
fun ArtistScreen(name: String, nav: (String) -> Unit, back: () -> Unit) {
    val st by MusicPlayer.state.collectAsStateWithLifecycle()
    var songs by remember { mutableStateOf<List<Video>?>(null) }
    var albums by remember { mutableStateOf<List<PlaylistRef>>(emptyList()) }
    var showAll by remember { mutableStateOf(false) }
    LaunchedEffect(name) { val (s, a) = Music.artistPage(name); songs = s; albums = a }
    val list = songs
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.background)))) {
                IconButton(onClick = back, modifier = Modifier.statusBarsPadding()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(96.dp).clip(CircleShape).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
                        list?.firstOrNull()?.let { Artwork(it, Modifier.fillMaxSize(), corner = 48.dp) } ?: Icon(Icons.Default.Person, null, Modifier.size(48.dp), tint = Color.White)
                    }
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("Artist", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { list?.let { playFrom(it, 0, name) } }, enabled = !list.isNullOrEmpty()) { Icon(Icons.Default.PlayArrow, null); Text(" Play") }
                    FilledTonalButton(onClick = { list?.let { playFrom(it.shuffled(), 0, name) } }, enabled = !list.isNullOrEmpty()) { Icon(Icons.Default.Shuffle, null); Text(" Shuffle") }
                    FilledTonalButton(onClick = { list?.firstOrNull()?.let { MusicPlayer.startRadio(it); UiEvents.openNowPlaying() } }, enabled = !list.isNullOrEmpty()) { Icon(Icons.Default.Radio, null); Text(" Radio") }
                }
            }
        }
        if (list == null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) }
        else {
            item { SectionTitle("Top songs") }
            if (list.isEmpty()) item { EmptyMessage("No songs found") }
            itemsIndexed(if (showAll) list else list.take(8), key = { i, s -> "s$i${s.id}" }) { i, s ->
                SongRow(s, onClick = { playFrom(list, i, name) }, playing = st.current?.id == s.id)
            }
            if (!showAll && list.size > 8) item { TextButton(onClick = { showAll = true }, modifier = Modifier.padding(start = 8.dp)) { Text("Show all ${list.size}") } }
            if (albums.isNotEmpty()) item {
                SectionTitle("Albums & singles")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(albums, key = { it.id }) { a -> AlbumTile(a) { nav(albumRoute(a)) } }
                }
            }
        }
    }
}

fun albumRoute(a: PlaylistRef) = "album/${a.id}?title=${android.net.Uri.encode(a.title)}"

/** An album (or any YouTube Music playlist): play, shuffle, download all, save to your library. */
@Composable
fun AlbumScreen(id: String, title: String, back: () -> Unit) {
    var ref by remember { mutableStateOf<PlaylistRef?>(null) }
    var songs by remember { mutableStateOf<List<Video>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(id) {
        runCatching { Music.album(id) }.onSuccess { (r, s) -> ref = r; songs = s }.onFailure { error = it.message ?: "Couldn't open this album" }
    }
    val list = songs
    when {
        error != null -> Column(Modifier.statusBarsPadding()) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            EmptyMessage("Couldn't open this album", error)
        }
        list == null -> Column(Modifier.statusBarsPadding()) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        }
        else -> {
            val name = ref?.title?.ifBlank { null } ?: title
            SongList(
                title = name, songs = list, back = back,
                subtitle = listOf(ref?.uploader.orEmpty(), "${list.size} songs").filter { it.isNotBlank() }.joinToString(" • "),
                headerActions = {
                    TextButton(onClick = { store.createPlaylist(name, list, album = true, artist = ref?.uploader.orEmpty()); UiEvents.message("Saved “$name” to Library → Albums") }) { Text("Save") }
                    IconButton(onClick = { com.vitube.music.data.AudioDownloads.startAll(context, list); UiEvents.message("Downloading ${list.size} songs") }) {
                        Icon(Icons.Default.Download, "Download all")
                    }
                },
            )
        }
    }
}
