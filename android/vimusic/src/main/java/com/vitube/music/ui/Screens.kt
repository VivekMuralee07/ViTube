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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.data.Item
import com.vitube.app.data.Paged
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.music.MusicApp
import com.vitube.music.data.AudioDownloads
import com.vitube.music.data.Music
import com.vitube.music.player.MusicPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private val store get() = MusicApp.instance.store

private val GENRES = listOf(
    "Pop", "Hip hop", "Bollywood", "Tamil", "Telugu", "Malayalam", "Punjabi", "K-pop", "Rock", "Lo-fi",
    "Romance", "Party", "Workout", "Chill", "Devotional", "Classical", "EDM", "Jazz",
)

/** Play [songs] from [index] and open Now Playing. */
fun playFrom(songs: List<Video>, index: Int, title: String) {
    MusicPlayer.playList(songs, index, title)
    UiEvents.openNowPlaying()
}

@Composable
fun Header(title: String, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        actions()
    }
}

// ───────── Home ─────────
@Composable
fun HomeScreen(nav: (String) -> Unit) {
    val data by store.state.collectAsStateWithLifecycle()
    val trending by Music.trending.collectAsStateWithLifecycle()
    val recs by Music.recommended.collectAsStateWithLifecycle()
    val loading by Music.loading.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Music.loadTrending() }
    LaunchedEffect(data.history.size, trending) { Music.loadRecommendations(data.history) }

    if (data.offlineMode) { OfflineHome(nav); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
                    Text("♪", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Text("ViMusic", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 10.dp).weight(1f))
                IconButton(onClick = { nav("search") }) { Icon(Icons.Default.Search, "Search") }
                IconButton(onClick = { UiEvents.openSettings() }) { Icon(Icons.Default.Settings, "Settings") }
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(GENRES) { g -> FilterChip(selected = false, onClick = { nav("search?q=${android.net.Uri.encode("$g songs")}") }, label = { Text(g) }, shape = RoundedCornerShape(10.dp)) }
            }
        }
        // Quick picks: rows of 4 songs, swipe sideways
        item {
            SectionTitle("Quick picks", if (recs.isNotEmpty()) "Play all" to { playFrom(recs, 0, "Quick picks") } else null)
            if (loading && recs.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            if (recs.isNotEmpty()) {
                val columns = recs.take(24).chunked(4)
                LazyRow(contentPadding = PaddingValues(horizontal = 4.dp)) {
                    items(columns.size) { c ->
                        Column(Modifier.width(320.dp)) {
                            columns[c].forEach { s -> SongRow(s, onClick = { playFrom(recs, recs.indexOf(s), "Quick picks") }) }
                        }
                    }
                }
            } else if (!loading) Text(
                "Play a few songs and your picks appear here.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (recs.isNotEmpty()) TextButton(onClick = { scope.launch { Music.loadRecommendations(data.history, force = true) } }, modifier = Modifier.padding(start = 8.dp)) {
                Icon(Icons.Default.Refresh, null); Text(" New picks")
            }
        }
        item { Shelf("Listen again", data.history.take(20)) { i -> playFrom(data.history, i, "Listen again") } }
        val top = store.topSongs(data)
        if (top.size >= 3) item { Shelf("Your top songs", top, "Play all" to { playFrom(top, 0, "Your top songs") }) { i -> playFrom(top, i, "Your top songs") } }
        if (data.playlists.isNotEmpty()) item {
            SectionTitle("Your playlists", "See all" to { nav("library") })
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(data.playlists, key = { it.id }) { p -> PlaylistTile(p.name, "${p.songs.size} songs", p.songs.firstOrNull()) { nav("playlist/${p.id}") } }
            }
        }
        item { SectionTitle("Trending now", trending?.let { t -> "Play all" to { playFrom(t, 0, "Trending now") } }) }
        val t = trending
        if (t == null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) }
        else itemsIndexed(t.take(50), key = { _, s -> "t" + s.id }) { i, s -> SongRow(s, onClick = { playFrom(t, i, "Trending now") }, number = i + 1) }
    }
}

/** Home while offline: your downloads and the playlists that have downloaded songs. */
@Composable
private fun OfflineHome(nav: (String) -> Unit) {
    val data by store.state.collectAsStateWithLifecycle()
    val songs = data.downloads.map { it.song }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Header("Offline") {
                TextButton(onClick = { store.edit { it.copy(offlineMode = false) }; UiEvents.message("Offline mode off") }) { Text("Go online") }
            }
        }
        item {
            Text(
                "Offline mode: only downloaded songs play. Turn it off in Library.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        val lists = data.playlists.filter { p -> p.songs.any { s -> store.isDownloaded(s.id, data) } }
        if (lists.isNotEmpty()) item {
            SectionTitle("Playlists")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(lists, key = { it.id }) { p -> PlaylistTile(p.name, "${p.songs.count { s -> store.isDownloaded(s.id, data) }} downloaded", p.songs.firstOrNull()) { nav("playlist/${p.id}") } }
            }
        }
        item { SectionTitle("Downloads", if (songs.isNotEmpty()) "Shuffle" to { playFrom(songs.shuffled(), 0, "Downloads") } else null) }
        if (songs.isEmpty()) item { EmptyMessage("No downloads yet", "Download songs with ⋮ → Download while online.") }
        itemsIndexed(songs, key = { _, s -> "d" + s.id }) { i, s -> SongRow(s, onClick = { playFrom(songs, i, "Downloads") }) }
    }
}

@Composable
fun PlaylistTile(name: String, subtitle: String, cover: Video?, onClick: () -> Unit) {
    Column(Modifier.width(150.dp).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
            if (cover != null) Artwork(cover, Modifier.fillMaxSize(), corner = 10.dp) else Icon(Icons.AutoMirrored.Filled.QueueMusic, null, Modifier.size(48.dp), tint = Color.White)
        }
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ───────── Search ─────────
@Composable
fun SearchScreen(initial: String, back: () -> Unit, go: (String) -> Unit = {}) {
    val data by store.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    var text by rememberSaveable { mutableStateOf(initial) }
    var query by rememberSaveable { mutableStateOf(initial) }
    var typing by remember { mutableStateOf(initial.isBlank()) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val results = remember { mutableStateListOf<Video>() }
    var next by remember { mutableStateOf<(suspend () -> Paged<Item>)?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun submit(q: String) {
        if (q.isBlank()) return
        text = q; query = q; typing = false; keyboard?.hide(); store.addSearch(q)
    }
    LaunchedEffect(text, typing) {
        if (!typing || text.isBlank()) { suggestions = emptyList(); return@LaunchedEffect }
        delay(150)
        suggestions = YouTube.suggestions(text)
    }
    var tab by rememberSaveable { mutableStateOf(0) } // songs, albums, artists, playlists
    var albums by remember { mutableStateOf<List<com.vitube.app.data.PlaylistRef>?>(null) }
    var artists by remember { mutableStateOf<List<com.vitube.app.data.Channel>?>(null) }
    var playlists by remember { mutableStateOf<List<com.vitube.app.data.PlaylistRef>?>(null) }
    LaunchedEffect(query, tab) {
        if (query.isBlank() || data.offlineMode) return@LaunchedEffect
        when (tab) {
            1 -> if (albums == null) albums = runCatching { Music.searchAlbums(query) }.getOrDefault(emptyList())
            2 -> if (artists == null) artists = runCatching { Music.searchArtists(query) }.getOrDefault(emptyList())
            3 -> if (playlists == null) playlists = runCatching { Music.searchPlaylists(query) }.getOrDefault(emptyList())
        }
    }
    LaunchedEffect(query) {
        if (query.isBlank()) return@LaunchedEffect
        albums = null; artists = null; playlists = null
        results.clear(); next = null; error = null; loading = true
        if (data.offlineMode) {
            // Offline: search your downloads.
            results.addAll(data.downloads.map { it.song }.filter { it.title.contains(query, true) || Music.artist(it).contains(query, true) })
            loading = false
            return@LaunchedEffect
        }
        runCatching { Music.search(query) }
            .onSuccess { p -> results.addAll(p.items.filterIsInstance<Item.V>().map { it.video }); next = p.next }
            .onFailure { error = it.message }
        loading = false
    }
    LaunchedEffect(list, next) {
        androidx.compose.runtime.snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index to list.layoutInfo.totalItemsCount }
            .distinctUntilChanged()
            .collect { (last, total) ->
                val n = next
                if (n != null && !loading && last != null && last >= total - 4) {
                    loading = true
                    scope.launch {
                        runCatching { n() }.onSuccess { p -> results.addAll(p.items.filterIsInstance<Item.V>().map { it.video }); next = p.next }
                        loading = false
                    }
                }
            }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(end = 12.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            OutlinedTextField(
                text, { text = it; typing = true }, singleLine = true, shape = RoundedCornerShape(50),
                placeholder = { Text("Songs, artists, albums") },
                trailingIcon = { if (text.isNotEmpty()) IconButton(onClick = { text = ""; typing = true }) { Icon(Icons.Default.Close, "Clear") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(text) }),
                modifier = Modifier.weight(1f),
            )
        }
        if (typing) {
            val hist = data.searches.filter { text.isBlank() || it.startsWith(text, true) }.take(8)
            LazyColumn {
                items(hist, key = { "h$it" }) { s ->
                    ListItem(
                        headlineContent = { Text(s) }, leadingContent = { Icon(Icons.Default.History, null) },
                        trailingContent = { IconButton(onClick = { store.removeSearch(s) }) { Icon(Icons.Default.Close, "Remove") } },
                        modifier = Modifier.clickable { submit(s) },
                    )
                }
                items(suggestions.filterNot { it in hist }, key = { "s$it" }) { s ->
                    ListItem(
                        headlineContent = { Text(s) }, leadingContent = { Icon(Icons.Default.Search, null) },
                        trailingContent = { IconButton(onClick = { text = s }) { Icon(Icons.Default.NorthWest, "Use") } },
                        modifier = Modifier.clickable { submit(s) },
                    )
                }
            }
            return@Column
        }
        if (!data.offlineMode) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val labels = listOf("Songs", "Albums", "Artists", "Playlists")
            items(labels.size) { i -> FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(labels[i]) }, shape = RoundedCornerShape(10.dp)) }
        }
        if (tab != 0 && !data.offlineMode) {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                when (tab) {
                    1 -> albums.let { l -> if (l == null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) } else if (l.isEmpty()) item { EmptyMessage("No albums found") } else items(l, key = { "a" + it.id }) { a -> AlbumRow(a, "Album") { go(albumRoute(a)) } } }
                    2 -> artists.let { l -> if (l == null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) } else if (l.isEmpty()) item { EmptyMessage("No artists found") } else items(l, key = { "r" + it.id }) { c -> ArtistRow(c) { go("artist/${android.net.Uri.encode(c.name.removeSuffix(" - Topic"))}") } } }
                    else -> playlists.let { l -> if (l == null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) } else if (l.isEmpty()) item { EmptyMessage("No playlists found") } else items(l, key = { "p" + it.id }) { a -> AlbumRow(a, "Playlist") { go(albumRoute(a)) } } }
                }
            }
            return@Column
        }
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = 16.dp)) {
            error?.let { e -> item { Text("Search failed: $e", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) } }
            if (results.isNotEmpty()) item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { playFrom(results.toList(), 0, "Search: $query") }) { Icon(Icons.Default.PlayArrow, null); Text(" Play all") }
                    FilledTonalButton(onClick = { MusicPlayer.startRadio(results.first()); UiEvents.openNowPlaying() }) { Text("Radio from top result") }
                }
            }
            itemsIndexed(results, key = { i, s -> "$i${s.id}" }) { i, s -> SongRow(s, onClick = { playFrom(results.toList(), i, "Search: $query") }) }
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) }
            if (!loading && results.isEmpty() && error == null) item { EmptyMessage("No songs found") }
        }
    }
}

// ───────── Library ─────────
@Composable
fun LibraryScreen(nav: (String) -> Unit) {
    val data by store.state.collectAsStateWithLifecycle()
    val dl by AudioDownloads.progress.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Header("Library") {
                IconButton(onClick = { importing = true }) { Icon(Icons.Default.Link, "Import playlist from a link") }
                IconButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "New playlist") }
                IconButton(onClick = { UiEvents.openSettings() }) { Icon(Icons.Default.Settings, "Settings") }
            }
        }
        item { LibraryEntry(Icons.Default.Favorite, "Liked songs", "${data.liked.size} songs") { nav("list/liked") } }
        item { LibraryEntry(Icons.Default.DownloadDone, "Downloads", "${data.downloads.size} songs" + if (dl.isNotEmpty()) " · ${dl.size} downloading" else "") { nav("list/downloads") } }
        item { LibraryEntry(Icons.Default.History, "History", "${data.history.size} songs") { nav("list/history") } }
        item {
            ListItem(
                headlineContent = { Text("Offline mode") },
                supportingContent = { Text(if (data.offlineMode) "Only downloaded songs are shown and played" else "Show only downloaded songs, for flights or poor signal") },
                leadingContent = { Icon(Icons.Default.CloudOff, null) },
                trailingContent = { androidx.compose.material3.Switch(data.offlineMode, { v -> store.edit { it.copy(offlineMode = v) }; UiEvents.message(if (v) "Offline mode on" else "Offline mode off") }) },
            )
        }
        item { SectionTitle("Made for you") }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                item { val l = store.monthTop(data); PlaylistTile("Most played this month", "${l.size} songs", l.firstOrNull()) { nav("list/month") } }
                item { val l = store.topSongs(data, 100); PlaylistTile("Most played", "${l.size} songs", l.firstOrNull()) { nav("list/top") } }
                item { val l = store.forgottenFavourites(data); PlaylistTile("Forgotten favourites", "${l.size} songs", l.firstOrNull()) { nav("list/forgotten") } }
            }
        }
        item { SectionTitle("Playlists", "New" to { creating = true }) }
        if (data.playlists.isEmpty()) item { EmptyMessage("No playlists yet", "Create one with +, import one with 🔗, or add songs with ⋮ → Add to playlist.") }
        items(data.playlists, key = { it.id }) { p ->
            Row(Modifier.fillMaxWidth().clickable { nav("playlist/${p.id}") }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
                    p.songs.firstOrNull()?.let { Artwork(it, Modifier.fillMaxSize()) } ?: Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = Color.White)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Playlist · ${p.songs.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { if (p.songs.isNotEmpty()) playFrom(p.songs, 0, p.name) }) { Icon(Icons.Default.PlayArrow, "Play") }
            }
        }
    }
    if (creating) NameDialog("New playlist", "", "Create", { creating = false }) { name -> store.createPlaylist(name); UiEvents.message("Playlist created") }
    if (importing) ImportDialog { importing = false }
}

@Composable
private fun LibraryEntry(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White) }
        Column(Modifier.padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Playlist name") }) },
        confirmButton = { TextButton(onClick = { onConfirm(name.trim()); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ImportDialog(onDismiss: () -> Unit) {
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Import a playlist") },
        text = {
            Column {
                Text("Paste a YouTube or YouTube Music playlist link.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(link, { link = it }, singleLine = true, placeholder = { Text("https://music.youtube.com/playlist?list=…") }, modifier = Modifier.padding(top = 8.dp))
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true; problem = null
                scope.launch {
                    runCatching { Music.importPlaylist(link) }
                        .onSuccess { (name, songs) -> store.createPlaylist(name, songs); UiEvents.message("Imported “$name” (${songs.size} songs)"); onDismiss() }
                        .onFailure { problem = it.message ?: "Couldn't import that playlist" }
                    busy = false
                }
            }) { Text("Import") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } },
    )
}

// ───────── Playlist & song lists ─────────
@Composable
fun PlaylistScreen(id: String, back: () -> Unit) {
    val data by store.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val p = data.playlists.firstOrNull { it.id == id }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    if (p == null) {
        Column(Modifier.statusBarsPadding()) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            EmptyMessage("Playlist not found")
        }
        return
    }
    SongList(
        title = p.name, songs = p.songs, back = back, subtitle = "Playlist · ${p.songs.size} songs", playlistId = p.id,
        headerActions = {
            IconButton(onClick = { AudioDownloads.startAll(context, p.songs); UiEvents.message("Downloading ${p.songs.size} songs") }) { Icon(Icons.Default.Download, "Download all") }
            IconButton(onClick = { renaming = true }) { Icon(Icons.Default.Edit, "Rename") }
            IconButton(onClick = { deleting = true }) { Icon(Icons.Default.Delete, "Delete") }
        },
        actionsFor = { i, s ->
            buildList {
                add(SongAction("Remove from playlist", Icons.Default.Close) { store.removeFromPlaylist(id, s.id) })
                if (i > 0) add(SongAction("Move up", Icons.Default.ArrowUpward) { store.moveInPlaylist(id, i, i - 1) })
                if (i < p.songs.size - 1) add(SongAction("Move down", Icons.Default.ArrowDownward) { store.moveInPlaylist(id, i, i + 1) })
            }
        },
    )
    if (renaming) NameDialog("Rename playlist", p.name, "Save", { renaming = false }) { store.renamePlaylist(id, it) }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete “${p.name}”?") },
        text = { Text("The songs stay in your other playlists and downloads.") },
        confirmButton = { TextButton(onClick = { deleting = false; store.deletePlaylist(id); back() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

@Composable
fun SpecialList(kind: String, back: () -> Unit) {
    val data by store.state.collectAsStateWithLifecycle()
    when (kind) {
        "liked" -> SongList("Liked songs", data.liked, back, actionsFor = { _, s -> listOf(SongAction("Unlike", Icons.Default.Close) { store.toggleLike(s) }) })
        "downloads" -> SongList(
            "Downloads", data.downloads.map { it.song }, back,
            subtitle = "Plays without internet · %.0f MB".format(data.downloads.sumOf { it.size } / 1_048_576.0),
            actionsFor = { _, s -> listOf(SongAction("Remove download", Icons.Default.Delete) { store.removeDownload(s.id) }) },
        )
        "month" -> SongList("Most played this month", store.monthTop(data), back, subtitle = "Auto playlist · updates as you listen")
        "top" -> SongList("Most played", store.topSongs(data, 100), back, subtitle = "Auto playlist · your all-time favourites")
        "forgotten" -> SongList("Forgotten favourites", store.forgottenFavourites(data), back, subtitle = "Liked songs you haven't played for a month")
        else -> SongList("History", data.history, back, headerActions = {
            IconButton(onClick = { store.clearHistory(); UiEvents.message("History cleared") }) { Icon(Icons.Default.DeleteSweep, "Clear history") }
        })
    }
}

private enum class SortBy(val label: String) { DEFAULT("Default order"), RECENT("Recently added"), TITLE("Title (A–Z)"), ARTIST("Artist (A–Z)"), PLAYS("Most played") }

@Composable
fun SongList(
    title: String,
    songs: List<Video>,
    back: () -> Unit,
    subtitle: String = "${songs.size} songs",
    headerActions: @Composable () -> Unit = {},
    playlistId: String? = null,
    actionsFor: (Int, Video) -> List<SongAction> = { _, _ -> emptyList() },
) {
    val st by MusicPlayer.state.collectAsStateWithLifecycle()
    val data by store.state.collectAsStateWithLifecycle()
    var addAll by remember { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(SortBy.DEFAULT) }
    var sortMenu by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }
    // (index in the original list, song): actions like "Move up" keep working on the real order.
    val shown = remember(songs, sort, filter, data.playCounts, data.addedAt, data.offlineMode, data.downloads) {
        var l = songs.withIndex().toList()
        if (data.offlineMode) l = l.filter { store.isDownloaded(it.value.id, data) }
        if (filter.isNotBlank()) l = l.filter { it.value.title.contains(filter, true) || Music.artist(it.value).contains(filter, true) }
        when (sort) {
            SortBy.DEFAULT -> l
            SortBy.RECENT -> if (playlistId != null) l.sortedByDescending { data.addedAt["$playlistId|${it.value.id}"] ?: it.index.toLong() } else l.reversed()
            SortBy.TITLE -> l.sortedBy { it.value.title.lowercase() }
            SortBy.ARTIST -> l.sortedBy { Music.artist(it.value).lowercase() }
            SortBy.PLAYS -> l.sortedByDescending { data.playCounts[it.value.id] ?: 0 }
        }
    }
    val playable = shown.map { it.value }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.background)))) {
                Row(Modifier.statusBarsPadding().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Box(Modifier.weight(1f))
                    IconButton(onClick = { searching = !searching; if (!searching) filter = "" }) { Icon(Icons.Default.Search, "Search in list") }
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
                        androidx.compose.material3.DropdownMenu(sortMenu, { sortMenu = false }) {
                            SortBy.entries.forEach { o ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(o.label) },
                                    trailingIcon = { if (o == sort) Icon(Icons.Default.Check, null) },
                                    onClick = { sort = o; sortMenu = false },
                                )
                            }
                        }
                    }
                    headerActions()
                }
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(120.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
                        songs.firstOrNull()?.let { Artwork(it, Modifier.fillMaxSize(), corner = 12.dp) } ?: Icon(Icons.AutoMirrored.Filled.QueueMusic, null, Modifier.size(48.dp), tint = Color.White)
                    }
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (data.offlineMode && shown.size < songs.size) Text("Offline: ${shown.size} downloaded", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (searching) OutlinedTextField(
                    filter, { filter = it }, singleLine = true, shape = RoundedCornerShape(50),
                    placeholder = { Text("Search in $title") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { playFrom(playable, 0, title) }, enabled = playable.isNotEmpty()) { Icon(Icons.Default.PlayArrow, null); Text(" Play") }
                    FilledTonalButton(onClick = { playFrom(playable.shuffled(), 0, title) }, enabled = playable.isNotEmpty()) { Icon(Icons.Default.Shuffle, null); Text(" Shuffle") }
                    TextButton(onClick = { addAll = true }, enabled = songs.isNotEmpty()) { Text("Add all to…") }
                }
            }
        }
        if (shown.isEmpty()) item { EmptyMessage(if (filter.isNotBlank()) "No matches" else if (songs.isNotEmpty()) "No downloaded songs here" else "Nothing here yet") }
        itemsIndexed(shown, key = { _, e -> "${e.index}${e.value.id}" }) { pos, e ->
            // Reordering only makes sense in the playlist's own order.
            val actions = actionsFor(e.index, e.value).filter { sort == SortBy.DEFAULT && filter.isBlank() || !it.label.startsWith("Move") }
            SongRow(e.value, onClick = { playFrom(playable, pos, title) }, playing = st.current?.id == e.value.id, extra = actions)
        }
    }
    if (addAll) AddToPlaylistsDialog(songs) { addAll = false }
}
