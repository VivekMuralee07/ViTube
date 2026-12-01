package com.vitube.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Item
import com.vitube.app.data.MusicRecs
import com.vitube.app.data.Paged
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.player.PlayerManager
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.LocalSnackbar
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.ErrorState
import com.vitube.app.ui.components.LoadMoreEffect
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.MenuAction
import com.vitube.app.ui.components.SectionHeader
import com.vitube.app.ui.components.VideoRow
import com.vitube.app.ui.components.VideoThumbImage
import com.vitube.app.ui.theme.BrandGradient
import kotlinx.coroutines.launch

private val app get() = ViTubeApp.instance

private val GENRES = listOf(
    "Pop", "Hip hop", "Bollywood", "Tamil", "Telugu", "Malayalam", "Punjabi", "K-pop", "Rock", "Lo-fi",
    "Romance", "Party", "Workout", "Chill", "Devotional", "Classical", "EDM", "Jazz",
)

/** Music: recommendations, your playlists, recently played, trending, genres and song search — audio only. */
@Composable
fun MusicScreen() {
    val nav = LocalNav.current
    val snackbar = LocalSnackbar.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val lib by app.library.state.collectAsStateWithLifecycle()
    val recs by MusicRecs.items.collectAsStateWithLifecycle()
    val recsLoading by MusicRecs.loading.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember { mutableStateListOf<Video>() }
    var next by remember { mutableStateOf<(suspend () -> Paged<Item>)?>(null) }
    var trending by remember { mutableStateOf<List<Video>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var newPlaylist by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val musicPlaylists = lib.playlists.filter { it.music }

    fun play(list: List<Video>, v: Video, title: String) {
        PlayerManager.play(v, list, title, audioOnly = true)
        nav.watch()
    }
    fun songMenu(v: Video) = listOf(MenuAction("Start radio", Icons.Default.Radio) { PlayerManager.startRadio(v); nav.watch() })

    LaunchedEffect(reload) {
        if (trending == null) runCatching { YouTube.kiosk("trending_music") }.onSuccess { trending = it }.onFailure { error = it.message }
    }
    LaunchedEffect(lib.musicHistory.size, trending) { MusicRecs.load(lib.musicHistory, trending.orEmpty()) }
    LaunchedEffect(query, reload) {
        if (query.isBlank()) return@LaunchedEffect
        results.clear(); next = null; error = null; loading = true
        runCatching { YouTube.musicSearch(query) }
            .onSuccess { page -> results.addAll(page.items.filterIsInstance<Item.V>().map { it.video }); next = page.next }
            .onFailure { error = it.message }
        loading = false
    }
    LoadMoreEffect(listState, next != null && query.isNotBlank()) {
        val page = next?.invoke() ?: return@LoadMoreEffect
        results.addAll(page.items.filterIsInstance<Item.V>().map { it.video })
        next = page.next
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Music")
        OutlinedTextField(
            text, { text = it }, singleLine = true, shape = RoundedCornerShape(50),
            placeholder = { Text("Search songs, artists, albums") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (text.isNotEmpty()) IconButton(onClick = { text = ""; query = "" }) { Icon(Icons.Default.Close, "Clear") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { query = text.trim(); keyboard?.hide() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(GENRES) { g ->
                FilterChip(
                    selected = query.equals("$g songs", true),
                    onClick = { text = "$g songs"; query = "$g songs" },
                    label = { Text(g) }, shape = RoundedCornerShape(10.dp),
                )
            }
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (query.isNotBlank()) {
                if (loading) item { Loading() }
                error?.let { e -> item { ErrorState(e) { reload++ } } }
                if (!loading && error == null && results.isEmpty()) item { EmptyState(Icons.Outlined.MusicNote, "No songs found") }
                items(results, key = { "r" + it.id }) { v -> VideoRow(v, extraMenu = songMenu(v)) { play(results.toList(), v, "Music: $query") } }
                return@LazyColumn
            }

            // Recommended for you
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SectionHeader("Recommended for you") }
                    if (recs.isNotEmpty()) TextButton(onClick = { play(recs, recs.first(), "Recommended music") }) { Icon(Icons.Default.PlayArrow, null); Text("Play all") }
                    IconButton(onClick = { scope.launch { MusicRecs.load(lib.musicHistory, trending.orEmpty(), force = true) } }) { Icon(Icons.Default.Refresh, "Refresh") }
                }
                if (recsLoading && recs.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                if (recs.isEmpty() && !recsLoading) {
                    Text(
                        "Play a few songs and recommendations appear here — mixes based on what you listen to.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                SongShelf(recs) { v -> play(recs, v, "Recommended music") }
            }

            // Your playlists
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SectionHeader("Your playlists") }
                    IconButton(onClick = { importing = true }) { Icon(Icons.Default.Link, "Import playlist from a link") }
                    IconButton(onClick = { newPlaylist = true }) { Icon(Icons.Default.Add, "New playlist") }
                }
            }
            if (musicPlaylists.isEmpty()) item {
                Row(
                    Modifier.fillMaxWidth().clickable { newPlaylist = true }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, null)
                    Text(
                        "  Create a playlist, or import one from YouTube / YouTube Music with 🔗",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(musicPlaylists, key = { "pl" + it.id }) { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { nav.playlist(p.id) }.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(BrandGradient))) {
                        p.videos.firstOrNull()?.let { VideoThumbImage(it, Modifier.fillMaxSize()) }
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.videos.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { if (p.videos.isNotEmpty()) play(p.videos, p.videos.first(), p.title) }) { Icon(Icons.Default.PlayArrow, "Play") }
                }
            }

            // Recently played
            if (lib.musicHistory.isNotEmpty()) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SectionHeader("Recently played") }
                    TextButton(onClick = { app.library.clearMusicHistory(); snackbar("Cleared") }) { Text("Clear") }
                }
                SongShelf(lib.musicHistory.take(20)) { v -> play(lib.musicHistory, v, "Recently played") }
            }

            // Trending
            item { SectionHeader("Trending music") }
            val list = trending
            when {
                list != null -> items(list, key = { "t" + it.id }) { v -> VideoRow(v, extraMenu = songMenu(v)) { play(list, v, "Trending music") } }
                error != null -> item { ErrorState(error!!) { error = null; reload++ } }
                else -> item { Loading() }
            }
        }
    }

    if (newPlaylist) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newPlaylist = false },
            title = { Text("New music playlist") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Playlist name") })
                    Text("Add songs with ⋮ → Save to playlist on any song.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton(onClick = { app.library.createPlaylist(name.trim(), music = true); newPlaylist = false; snackbar("Playlist created") }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { newPlaylist = false }) { Text("Cancel") } },
        )
    }
    if (importing) {
        var link by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!busy) importing = false },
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
                    val id = YouTube.playlistId(link.trim())
                    if (id == null) { problem = "That doesn't look like a playlist link"; return@TextButton }
                    busy = true; problem = null
                    scope.launch {
                        runCatching {
                            val (ref, desc, first) = YouTube.playlist(id)
                            val songs = first.items.toMutableList()
                            var more = first.next
                            while (more != null && songs.size < 1000) { val p = more.invoke(); songs += p.items; more = p.next }
                            app.library.createPlaylist(ref.title, songs.distinctBy { it.id }, desc, music = true)
                            songs.size
                        }.onSuccess { n -> importing = false; snackbar("Imported $n songs") }
                            .onFailure { problem = it.message ?: "Couldn't import that playlist" }
                        busy = false
                    }
                }) { Text("Import") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { importing = false }) { Text("Cancel") } },
        )
    }
}

/** Horizontal row of square song cards. */
@Composable
private fun SongShelf(songs: List<Video>, onPlay: (Video) -> Unit) {
    if (songs.isEmpty()) return
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(songs, key = { it.id }) { v ->
            Column(Modifier.width(140.dp).clickable { onPlay(v) }) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp))) { VideoThumbImage(v, Modifier.fillMaxSize()) }
                Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text(v.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}
