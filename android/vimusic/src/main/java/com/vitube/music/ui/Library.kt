package com.vitube.music.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.data.Video
import com.vitube.music.MusicApp
import com.vitube.music.data.Music
import com.vitube.music.data.MusicPlaylist
import com.vitube.music.player.MusicPlayer

private val store get() = MusicApp.instance.store

private val TABS = listOf("Playlists", "Songs", "Albums", "Artists", "Downloads")

private class Pin(val icon: ImageVector?, val title: String, val subtitle: String, val songs: List<Video>, val onClick: () -> Unit)

/** Library with tabs: Playlists · Songs · Albums · Artists · Downloads, pinned favourites on top. */
@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(nav: (String) -> Unit) {
    val data by store.state.collectAsStateWithLifecycle()
    val st by MusicPlayer.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    var grid by rememberSaveable { mutableStateOf(true) }
    var songFilter by rememberSaveable { mutableStateOf(0) } // all, liked, downloaded, made by you
    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var playlistMenu by remember { mutableStateOf<MusicPlaylist?>(null) }

    val playlists = data.playlists.filter { !it.album }
    val albums = data.playlists.filter { it.album }
    val pinned = data.playlists.filter { it.id in data.pinned }
    val librarySongs = remember(data.liked, data.playlists, data.downloads) {
        (data.liked + data.playlists.flatMap { it.songs } + data.downloads.map { it.song }).distinctBy { it.id }
    }
    val columns = if (grid && (tab == 0 || tab == 2 || tab == 3)) 2 else 1
    val full = GridItemSpan(columns)
    fun openPlaylist(p: MusicPlaylist) = nav("playlist/${p.id}")

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns), modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { full }) {
            Header("Library") {
                IconButton(onClick = { store.edit { it.copy(offlineMode = !it.offlineMode) }; UiEvents.message(if (!data.offlineMode) "Offline mode on: only downloads" else "Offline mode off") }) {
                    Icon(if (data.offlineMode) Icons.Default.CloudOff else Icons.Default.Cloud, if (data.offlineMode) "Offline mode on" else "Offline mode off", tint = if (data.offlineMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { importing = true }) { Icon(Icons.Default.Link, "Import playlist from a link") }
                IconButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "New playlist") }
                IconButton(onClick = { nav("settings") }) { Icon(Icons.Default.Settings, "Settings") }
            }
        }
        // pinned favourites: Liked, History and pinned playlists as compact tiles
        item(span = { full }) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val tiles = listOf(
                    Pin(Icons.Default.Favorite, "Liked songs", "${data.liked.size} songs", emptyList()) { nav("list/liked") },
                    Pin(Icons.Default.History, "History", "${data.history.size} songs", emptyList()) { nav("list/history") },
                ) + pinned.map { p -> Pin(null, p.name, "${p.songs.size} songs", p.songs) { openPlaylist(p) } }
                tiles.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { t -> Box(Modifier.weight(1f)) { PinTile(t.icon, t.title, t.subtitle, t.songs, t.onClick) } }
                        if (row.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }
        }
        // tabs
        item(span = { full }) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.lazy.LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TABS.size) { i -> FilterChip(tab == i, { tab = i }, { Text(TABS[i]) }, shape = RoundedCornerShape(50)) }
                }
                if (tab == 0 || tab == 2 || tab == 3) IconButton(onClick = { grid = !grid }) {
                    Icon(if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView, if (grid) "List view" else "Grid view")
                }
            }
        }
        when (tab) {
            0 -> {
                item(span = { full }) {
                    Column {
                        SectionTitle("Made for you")
                        androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            item { val l = store.monthTop(data); PlaylistTile("Most played this month", "${l.size} songs", l) { nav("list/month") } }
                            item { val l = store.topSongs(data, 100); PlaylistTile("Most played", "${l.size} songs", l) { nav("list/top") } }
                            item { val l = store.forgottenFavourites(data); PlaylistTile("Forgotten favourites", "${l.size} songs", l) { nav("list/forgotten") } }
                        }
                        SectionTitle("Your playlists", "New" to { creating = true })
                    }
                }
                if (playlists.isEmpty()) item(span = { full }) {
                    EmptyState(Icons.Default.Add, "No playlists yet", "Create one, import one from a YouTube Music link, or add songs with ⋮ → Add to playlist.", "New playlist" to { creating = true })
                }
                items(playlists, key = { it.id }) { p ->
                    PlaylistItem(p, grid, p.id in data.pinned, Modifier.combinedClickable(onClick = { openPlaylist(p) }, onLongClick = { playlistMenu = p }))
                }
            }
            1 -> {
                item(span = { full }) {
                    androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val labels = listOf("All", "Liked", "Downloaded", "In your playlists")
                        items(labels.size) { i -> FilterChip(songFilter == i, { songFilter = i }, { Text(labels[i]) }, shape = RoundedCornerShape(50)) }
                    }
                }
                val songs = when (songFilter) {
                    1 -> data.liked
                    2 -> data.downloads.map { it.song }
                    3 -> data.playlists.filter { !it.album }.flatMap { it.songs }.distinctBy { it.id }
                    else -> librarySongs
                }
                item(span = { full }) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${songs.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        FilledTonalButton(onClick = { playFrom(songs.shuffled(), 0, "Your library") }, enabled = songs.isNotEmpty()) { Icon(Icons.Default.Shuffle, null); Text(" Shuffle") }
                    }
                }
                if (songs.isEmpty()) item(span = { full }) { EmptyState(Icons.Default.Favorite, "No songs here yet", "Like songs or add them to playlists and they show up here.") }
                itemsIndexed(songs, key = { i, s -> "s$i${s.id}" }) { i, s -> SongRow(s, onClick = { playFrom(songs, i, "Your library") }, playing = st.current?.id == s.id) }
            }
            2 -> {
                if (albums.isEmpty()) item(span = { full }) {
                    EmptyState(Icons.Default.Add, "No albums saved", "Open an album from Search → Albums or an artist page and tap Save.", "Search albums" to { nav("search") })
                }
                items(albums, key = { it.id }) { p ->
                    PlaylistItem(p, grid, p.id in data.pinned, Modifier.combinedClickable(onClick = { openPlaylist(p) }, onLongClick = { playlistMenu = p }))
                }
            }
            3 -> {
                val artists = librarySongs.groupBy { Music.artist(it) }.filterKeys { it.isNotBlank() }.entries.sortedByDescending { it.value.size }
                if (artists.isEmpty()) item(span = { full }) { EmptyState(Icons.Default.Favorite, "No artists yet", "Artists of the songs in your library appear here.") }
                items(artists, key = { "a" + it.key }) { (name, songs) ->
                    if (grid) Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp).clickable { nav("artist/${android.net.Uri.encode(name)}") }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Artwork(songs.first(), Modifier.fillMaxWidth(0.8f).aspectRatio(1f), corner = 200.dp)
                        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        Text("${songs.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else Row(Modifier.fillMaxWidth().clickable { nav("artist/${android.net.Uri.encode(name)}") }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(songs.first(), Modifier.size(56.dp), corner = 28.dp)
                        Column(Modifier.padding(horizontal = 12.dp)) {
                            Text(name, style = MaterialTheme.typography.titleSmall)
                            Text("${songs.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            else -> {
                val songs = data.downloads.map { it.song }
                item(span = { full }) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${songs.size} songs · %.0f MB".format(data.downloads.sumOf { it.size } / 1_048_576.0), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        FilledTonalButton(onClick = { playFrom(songs.shuffled(), 0, "Downloads") }, enabled = songs.isNotEmpty()) { Icon(Icons.Default.Shuffle, null); Text(" Shuffle") }
                    }
                }
                if (songs.isEmpty()) item(span = { full }) { EmptyState(Icons.Default.DownloadDone, "No downloads yet", "Download songs with ⋮ → Download to play them without internet.") }
                itemsIndexed(songs, key = { _, s -> "d" + s.id }) { i, s ->
                    SongRow(s, onClick = { playFrom(songs, i, "Downloads") }, playing = st.current?.id == s.id, extra = listOf(SongAction("Remove download", Icons.Default.Delete) { store.removeDownload(s.id) }))
                }
            }
        }
    }
    playlistMenu?.let { p ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { playlistMenu = null },
            title = { Text(p.name) },
            text = {
                Column {
                    TextButton(onClick = { store.togglePin(p.id); playlistMenu = null }) { Icon(Icons.Default.PushPin, null); Text(if (p.id in data.pinned) "  Unpin from top" else "  Pin to top") }
                    TextButton(onClick = { playlistMenu = null; if (p.songs.isNotEmpty()) playFrom(p.songs, 0, p.name) }) { Text("Play") }
                    TextButton(onClick = { playlistMenu = null; if (p.songs.isNotEmpty()) playFrom(p.songs.shuffled(), 0, p.name) }) { Text("Shuffle") }
                }
            },
            confirmButton = { TextButton(onClick = { playlistMenu = null }) { Text("Close") } },
        )
    }
    if (creating) NameDialog("New playlist", "", "Create", { creating = false }) { name -> store.createPlaylist(name); UiEvents.message("Playlist created") }
    if (importing) ImportDialog { importing = false }
}

@Composable
private fun PinTile(icon: ImageVector?, title: String, subtitle: String, songs: List<Video> = emptyList(), onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Box(Modifier.size(56.dp).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White) }
        else Collage(songs, Modifier.size(56.dp), corner = 0.dp)
        Column(Modifier.padding(horizontal = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun PlaylistItem(p: MusicPlaylist, grid: Boolean, pinned: Boolean, click: Modifier) {
    val subtitle = (if (p.album) "Album" + (if (p.artist.isNotBlank()) " · ${p.artist}" else "") else "Playlist") + " · ${p.songs.size} songs"
    if (grid) Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp).then(click).padding(horizontal = 12.dp)) {
        Box {
            Collage(p.songs, Modifier.fillMaxWidth().aspectRatio(1f), corner = 18.dp)
            if (pinned) Icon(Icons.Default.PushPin, "Pinned", Modifier.align(Alignment.TopEnd).padding(8.dp).size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).padding(3.dp), tint = Color.White)
        }
        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    } else Row(Modifier.fillMaxWidth().then(click).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Collage(p.songs, Modifier.size(60.dp), corner = 12.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (pinned) Icon(Icons.Default.PushPin, "Pinned", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
    }
}
