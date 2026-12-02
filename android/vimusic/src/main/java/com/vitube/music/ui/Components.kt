package com.vitube.music.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.vitube.app.data.Video
import com.vitube.app.ui.components.Fmt
import com.vitube.music.MusicApp
import com.vitube.music.data.AudioDownloads
import com.vitube.music.data.Music
import kotlinx.coroutines.launch
import com.vitube.music.player.MusicPlayer

private val store get() = MusicApp.instance.store

/** Square artwork (YouTube thumbnails are 16:9, so the centre is cropped). Falls back to smaller sizes. */
@Composable
fun Artwork(song: Video, modifier: Modifier = Modifier, corner: Dp = 8.dp, hq: Boolean = false) {
    val urls = remember(song.id, song.thumbnail, hq) {
        val base = "https://i.ytimg.com/vi/${song.id}"
        buildList {
            if (hq) add("$base/maxresdefault.jpg")
            add("$base/hqdefault.jpg")
            song.thumbnail?.let { add(it) }
        }.distinct()
    }
    var i by remember(urls) { mutableIntStateOf(0) }
    Box(modifier.clip(RoundedCornerShape(corner)).background(Brush.linearGradient(Brand))) {
        AsyncImage(
            model = urls[i.coerceAtMost(urls.lastIndex)], contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(), onError = { if (i < urls.lastIndex) i++ },
        )
    }
}

data class SongAction(val label: String, val icon: ImageVector, val action: () -> Unit)

@Composable
fun SongRow(
    song: Video,
    onClick: () -> Unit,
    number: Int? = null,
    playing: Boolean = false,
    extra: List<SongAction> = emptyList(),
) {
    val downloads by store.state.collectAsStateWithLifecycle()
    val progress by AudioDownloads.progress.collectAsStateWithLifecycle()
    val downloaded = downloads.downloads.any { it.song.id == song.id }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Text(
                "$number", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(28.dp),
            )
        }
        Artwork(song, Modifier.size(52.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                song.title.ifBlank { "Loading…" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (downloaded) Icon(Icons.Default.CheckCircle, "Downloaded", Modifier.size(14.dp).padding(end = 2.dp), tint = MaterialTheme.colorScheme.primary)
                progress[song.id]?.let { CircularProgressIndicator(progress = { it }, modifier = Modifier.size(12.dp).padding(end = 2.dp), strokeWidth = 2.dp) }
                Text(
                    listOf(Music.artist(song), Fmt.duration(song.duration)).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SongMenu(song, extra)
    }
}

@Composable
fun SongMenu(song: Video, extra: List<SongAction> = emptyList()) {
    var open by remember { mutableStateOf(false) }
    var addTo by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val data by store.state.collectAsStateWithLifecycle()
    val liked = data.liked.any { it.id == song.id }
    val downloaded = data.downloads.any { it.song.id == song.id }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, "More") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            extra.forEach { a -> DropdownMenuItem(text = { Text(a.label) }, leadingIcon = { Icon(a.icon, null) }, onClick = { open = false; a.action() }) }
            if (extra.isNotEmpty()) HorizontalDivider()
            DropdownMenuItem(text = { Text("Play next") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null) }, onClick = { open = false; MusicPlayer.playNext(song) })
            DropdownMenuItem(text = { Text("Add to queue") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) }, onClick = { open = false; MusicPlayer.addToQueue(song) })
            DropdownMenuItem(text = { Text("Add to playlist") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) }, onClick = { open = false; addTo = true })
            DropdownMenuItem(
                text = { Text(if (liked) "Remove from Liked songs" else "Like") },
                leadingIcon = { Icon(if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null) },
                onClick = { open = false; UiEvents.message(if (store.toggleLike(song)) "Added to Liked songs" else "Removed from Liked songs") },
            )
            DropdownMenuItem(
                text = { Text(if (downloaded) "Remove download" else "Download") },
                leadingIcon = { Icon(if (downloaded) Icons.Outlined.DeleteOutline else Icons.Default.Download, null) },
                onClick = {
                    open = false
                    if (downloaded) { store.removeDownload(song.id); UiEvents.message("Download removed") }
                    else { AudioDownloads.start(context, song); UiEvents.message("Downloading…") }
                },
            )
            DropdownMenuItem(text = { Text("Start radio") }, leadingIcon = { Icon(Icons.Default.Radio, null) }, onClick = { open = false; MusicPlayer.startRadio(song); UiEvents.openNowPlaying() })
            if (Music.artist(song).isNotBlank()) DropdownMenuItem(text = { Text("More from ${Music.artist(song)}") }, leadingIcon = { Icon(Icons.Default.Person, null) }, onClick = { open = false; UiEvents.openArtist(Music.artist(song)) })
            DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Default.Share, null) }, onClick = { open = false; share(context, song) })
            DropdownMenuItem(text = { Text("Watch video in ViTube") }, leadingIcon = { Icon(Icons.Default.OndemandVideo, null) }, onClick = { open = false; openInViTube(context, song) })
        }
    }
    if (addTo) AddToPlaylistsDialog(listOf(song)) { addTo = false }
}

/** Add one or more songs to any number of playlists (tick boxes), or to a new one. */
@Composable
fun AddToPlaylistsDialog(songs: List<Video>, onDismiss: () -> Unit) {
    val data by store.state.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    val single = songs.singleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (single != null) "Add to playlists" else "Add ${songs.size} songs to…") },
        text = {
            Column {
                if (data.playlists.isEmpty()) Text("No playlists yet — create one below.", style = MaterialTheme.typography.bodySmall)
                data.playlists.forEach { p ->
                    val inIt = if (single != null) p.songs.any { it.id == single.id } else songs.all { s -> p.songs.any { it.id == s.id } }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable {
                            if (single != null) store.togglePlaylistSong(p.id, single)
                            else songs.filterNot { s -> p.songs.any { it.id == s.id } }.forEach { store.togglePlaylistSong(p.id, it) }
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = inIt, onCheckedChange = null, modifier = Modifier.padding(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${p.songs.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedTextField(name, { name = it }, placeholder = { Text("New playlist") }, singleLine = true, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        if (name.isNotBlank()) { store.createPlaylist(name.trim(), songs); UiEvents.message("Created “${name.trim()}”"); name = "" }
                    }) { Icon(Icons.Default.Add, "Create") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

/** Square song card for horizontal shelves. */
@Composable
fun SongCard(song: Video, onClick: () -> Unit, size: Dp = 150.dp) {
    Column(Modifier.width(size).clickable(onClick = onClick)) {
        Artwork(song, Modifier.fillMaxWidth().aspectRatio(1f), corner = 10.dp)
        Text(song.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(Music.artist(song), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Shelf(title: String, songs: List<Video>, action: Pair<String, () -> Unit>? = null, onPlay: (Int) -> Unit) {
    if (songs.isEmpty()) return
    Column(Modifier.padding(bottom = 8.dp)) {
        SectionTitle(title, action)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(songs.size, key = { songs[it].id }) { i -> SongCard(songs[i], { onPlay(i) }) }
        }
    }
}

@Composable
fun SectionTitle(title: String, action: Pair<String, () -> Unit>? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        action?.let { (label, fn) -> TextButton(onClick = fn) { Text(label) } }
    }
}

@Composable
fun EmptyMessage(title: String, text: String? = null) {
    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.MusicNote, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

fun share(context: Context, song: Video) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${song.id}")
    context.startActivity(Intent.createChooser(i, "Share song"))
}

/** Opens the song as a video in ViTube (or any app that handles YouTube links). */
/** Opens the song's actual music video (not the audio / lyric upload) in ViTube. */
fun openInViTube(context: Context, song: Video) {
    UiEvents.message("Finding the music video…")
    kotlinx.coroutines.MainScope().launch {
        val video = Music.officialVideo(song)
        val view = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${video.id}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(Intent(view).setPackage("com.vitube.app")) }
            .onFailure { runCatching { context.startActivity(view) } }
    }
}
