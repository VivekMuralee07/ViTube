package com.vitube.music.ui

import android.os.Build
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.data.Item
import com.vitube.app.data.Video
import com.vitube.music.MusicApp
import com.vitube.music.data.Music
import com.vitube.music.player.MusicPlayer
import kotlinx.coroutines.launch

private val store get() = MusicApp.instance.store

private data class Mood(val name: String, val query: String, val colors: List<Color>)

private val MOODS = listOf(
    Mood("Chill", "chill songs", listOf(Color(0xFF4FACFE), Color(0xFF00F2FE))),
    Mood("Workout", "workout songs", listOf(Color(0xFFFF512F), Color(0xFFDD2476))),
    Mood("Focus", "focus music instrumental", listOf(Color(0xFF43E97B), Color(0xFF38F9D7))),
    Mood("Party", "party songs", listOf(Color(0xFFF7971E), Color(0xFFFFD200))),
    Mood("Romance", "romantic songs", listOf(Color(0xFFFF758C), Color(0xFFFF7EB3))),
    Mood("Sad", "sad songs", listOf(Color(0xFF536976), Color(0xFF292E49))),
    Mood("Lo-fi", "lofi songs", listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0))),
    Mood("Devotional", "devotional songs", listOf(Color(0xFFF2994A), Color(0xFFF2C94C))),
    Mood("Sleep", "sleep music calm", listOf(Color(0xFF141E30), Color(0xFF243B55))),
    Mood("Road trip", "road trip songs", listOf(Color(0xFF11998E), Color(0xFF38EF7D))),
)

private val GENRES = listOf(
    "Pop", "Hip hop", "Bollywood", "Tamil", "Telugu", "Malayalam", "Punjabi", "K-pop", "Rock", "Classical", "EDM", "Jazz",
)

/** Plays a mood / genre mix straight away (from YouTube Music search). */
private fun playMix(title: String, query: String, scope: kotlinx.coroutines.CoroutineScope) {
    UiEvents.message("Starting $title…")
    scope.launch {
        val songs = runCatching { Music.search(query).items.filterIsInstance<Item.V>().map { it.video } }.getOrDefault(emptyList())
        if (songs.isEmpty()) UiEvents.message("Couldn't load $title") else playFrom(songs.shuffled(), 0, title)
    }
}

/** Home: greeting, daily mix, moods, quick picks, artists, shelves and charts. */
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

    val mix = recs.ifEmpty { trending.orEmpty() }
    val artists = remember(data.history) {
        data.history.take(200).groupBy { Music.artist(it) }.filterKeys { it.isNotBlank() }
            .entries.sortedByDescending { it.value.size }.take(12).map { it.key to it.value.first() }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        // greeting
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.vitube.music.R.drawable.logo_mark), null, Modifier.size(18.dp))
                        Text("  ViMusic", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    Text(greeting(), style = MaterialTheme.typography.headlineMedium)
                }
                IconButton(onClick = { nav("search") }) { Icon(Icons.Default.Search, "Search") }
                IconButton(onClick = { nav("settings") }) { Icon(Icons.Default.Settings, "Settings") }
            }
        }
        // hero: daily mix
        item {
            if (mix.isNotEmpty()) HeroMix(mix, if (recs.isNotEmpty()) "Your daily mix" else "Today's hits") { playFrom(mix, 0, if (recs.isNotEmpty()) "Daily mix" else "Today's hits") }
            else if (loading || trending == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp))
        }
        // moods
        item {
            SectionTitle("Moods & moments")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(MOODS) { m ->
                    Box(
                        Modifier.width(132.dp).height(76.dp).clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(m.colors))
                            .clickable { playMix("${m.name} mix", m.query, scope) }
                            .padding(12.dp),
                        contentAlignment = Alignment.BottomStart,
                    ) { Text(m.name, style = MaterialTheme.typography.titleMedium, color = Color.White) }
                }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(GENRES) { g -> FilterChip(selected = false, onClick = { playMix("$g mix", "$g songs", scope) }, label = { Text(g) }, shape = RoundedCornerShape(50)) }
            }
        }
        // quick picks grid
        if (recs.isNotEmpty()) item {
            SectionTitle("Quick picks", "Refresh" to { scope.launch { Music.loadRecommendations(data.history, force = true) } })
            LazyHorizontalGrid(
                rows = GridCells.Fixed(3), modifier = Modifier.fillMaxWidth().height(216.dp),
                contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(recs.take(18).size) { i -> QuickCard(recs[i]) { playFrom(recs, i, "Quick picks") } }
            }
        }
        // artists
        if (artists.isNotEmpty()) item {
            SectionTitle("Your artists")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(artists, key = { it.first }) { (name, song) ->
                    Column(Modifier.width(96.dp).clickable { nav("artist/${android.net.Uri.encode(name)}") }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Artwork(song, Modifier.size(96.dp), corner = 48.dp)
                        Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
        item { Shelf("Listen again", data.history.take(20)) { i -> playFrom(data.history, i, "Listen again") } }
        item { PodcastHomeShelf(nav) }
        val top = store.topSongs(data)
        if (top.size >= 3) item { Shelf("Your top songs", top, "Play all" to { playFrom(top, 0, "Your top songs") }) { i -> playFrom(top, i, "Your top songs") } }
        if (data.playlists.isNotEmpty()) item {
            SectionTitle("Your playlists", "See all" to { nav("library") })
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(data.playlists, key = { it.id }) { p -> PlaylistTile(p.name, "${p.songs.size} songs", p.songs) { nav("playlist/${p.id}") } }
            }
        }
        // charts as wide cards, then a numbered list
        val t = trending
        item { SectionTitle("Trending now", t?.let { "Play all" to { playFrom(it, 0, "Trending now") } }) }
        if (t == null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) }
        else {
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(t.take(5), key = { _, s -> "w" + s.id }) { i, s -> WideCard(s, i + 1) { playFrom(t, i, "Trending now") } }
                }
            }
            itemsIndexed(t.drop(5).take(25), key = { _, s -> "t" + s.id }) { i, s -> SongRow(s, onClick = { playFrom(t, i + 5, "Trending now") }, number = i + 6) }
        }
    }
}

/** Big daily-mix card: artwork, colour from the artwork, artists and a play button. */
@Composable
private fun HeroMix(songs: List<Video>, title: String, onPlay: () -> Unit) {
    val first = songs.first()
    val art by rememberArtColor(first)
    val names = songs.map { Music.artist(it) }.filter { it.isNotBlank() }.distinct().take(3)
    Box(
        Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth().height(200.dp).clip(RoundedCornerShape(28.dp))
            .background(lerp(art, Color.Black, 0.3f)).clickable(onClick = onPlay),
    ) {
        if (Build.VERSION.SDK_INT >= 31) Artwork(first, Modifier.fillMaxSize().blur(30.dp), corner = 0.dp)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(lerp(art, Color.Black, 0.35f), lerp(art, Color.Black, 0.35f).copy(alpha = 0.6f), Color.Transparent))))
        Row(Modifier.fillMaxSize().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("MADE FOR YOU", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                Text(title, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                Text(names.joinToString(", ").ifBlank { "${songs.size} songs" }, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Box(Modifier.padding(top = 14.dp).size(52.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, "Play", Modifier.size(30.dp), tint = lerp(art, Color.Black, 0.3f))
                }
            }
            Box {
                // fanned covers
                songs.drop(1).take(2).forEachIndexed { i, s ->
                    Artwork(s, Modifier.padding(start = (i * 18).dp, top = ((1 - i) * 10).dp).size(110.dp).rotate(if (i == 0) -8f else 6f), corner = 14.dp)
                }
                Artwork(first, Modifier.padding(start = 26.dp, top = 6.dp).size(120.dp), corner = 16.dp)
            }
        }
    }
}

@Composable
private fun QuickCard(song: Video, onClick: () -> Unit) {
    val st by MusicPlayer.state.collectAsStateWithLifecycle()
    Row(
        Modifier.width(280.dp).height(64.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkWithBars(song, st.current?.id == song.id, Modifier.size(64.dp), corner = 14.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(song.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Music.artist(song), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WideCard(song: Video, rank: Int, onClick: () -> Unit) {
    val art by rememberArtColor(song)
    Box(Modifier.width(280.dp).aspectRatio(16f / 10f).clip(RoundedCornerShape(22.dp)).background(lerp(art, Color.Black, 0.2f)).clickable(onClick = onClick)) {
        Artwork(song, Modifier.fillMaxSize(), corner = 0.dp, hq = true)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, lerp(art, Color.Black, 0.5f).copy(alpha = 0.95f)))))
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text("#$rank", style = MaterialTheme.typography.headlineSmall, color = Color.White)
            Text(song.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Music.artist(song), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
        }
    }
}

/** Playlist tile with a 2×2 collage cover. */
@Composable
fun PlaylistTile(name: String, subtitle: String, songs: List<Video>, onClick: () -> Unit) {
    val style = LocalStyle.current
    Column(Modifier.width(150.dp).clickable(onClick = onClick)) {
        when (style) {
            // Vinyl: the record peeks out of its sleeve.
            com.vitube.music.data.Style.VINYL -> Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                Box(Modifier.align(Alignment.CenterEnd).fillMaxSize(0.86f).clip(CircleShape).background(Color(0xFF0E0E0E)), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize(0.36f).clip(CircleShape).background(Brush.linearGradient(Brand)))
                }
                Collage(songs, Modifier.fillMaxWidth(0.82f).aspectRatio(1f).align(Alignment.CenterStart), corner = 6.dp)
            }
            // Cassette: a handwritten mixtape label across the cover.
            com.vitube.music.data.Style.CASSETTE -> Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                Collage(songs, Modifier.fillMaxSize(), corner = 18.dp)
                Text(
                    name, fontFamily = androidx.compose.ui.text.font.FontFamily.Cursive, fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp),
                    color = Color(0xFF2B1A0E), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp).background(Color(0xFFF3E7CF)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            else -> Collage(songs, Modifier.fillMaxWidth().aspectRatio(1f), corner = 18.dp)
        }
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
