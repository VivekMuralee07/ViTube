package com.vitube.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vitube.app.data.Podcasts
import com.vitube.app.data.Video
import com.vitube.app.ui.components.Fmt

/** Podcasts as audio: full episodes of each show, Raj Shamani's Figuring Out first. */
@Composable
fun PodcastsScreen() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var episodes by remember { mutableStateOf<List<Video>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val show = Podcasts.shows[selected]
    LaunchedEffect(selected) {
        episodes = null; failed = false
        runCatching { Podcasts.episodes(show) }.onSuccess { episodes = it }.onFailure { failed = true }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.statusBarsPadding().padding(start = 20.dp, top = 12.dp, end = 20.dp)) {
                Text("Podcasts", style = MaterialTheme.typography.headlineMedium)
                Text("Full episodes as audio · no ads", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Podcasts.shows.size) { i -> FilterChip(selected == i, { selected = i }, { Text(Podcasts.shows[i].name) }, shape = RoundedCornerShape(50)) }
            }
        }
        val list = episodes
        when {
            failed -> item { Text("Couldn't load episodes. Check your connection.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error) }
            list == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp)) }
            list.isEmpty() -> item { Text("No episodes found", Modifier.padding(20.dp)) }
            else -> {
                item { LatestEpisode(show, list.first()) { playFrom(list, 0, show.name) } }
                item { SectionTitle("Episodes", "Play all" to { playFrom(list, 0, show.name) }) }
                itemsIndexed(list, key = { _, v -> v.id }) { i, v -> EpisodeRow(v) { playFrom(list, i, show.name) } }
            }
        }
    }
}

@Composable
private fun LatestEpisode(show: Podcasts.Show, ep: Video, onPlay: () -> Unit) {
    Box(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Pink, Orange))).clickable(onClick = onPlay).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(ep, Modifier.size(96.dp), corner = 16.dp)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Latest · ${show.host}", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                Text(ep.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.PlayArrow, "Play", tint = Color.Black)
            }
        }
    }
}

@Composable
private fun EpisodeRow(ep: Video, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(ep, Modifier.size(64.dp), corner = 12.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(ep.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(Fmt.duration(ep.duration).ifBlank { null }, ep.uploaded).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** Home shelf: latest Figuring Out with Raj Shamani episodes. */
@Composable
fun PodcastHomeShelf(nav: (String) -> Unit) {
    var eps by remember { mutableStateOf<List<Video>>(emptyList()) }
    LaunchedEffect(Unit) { eps = runCatching { Podcasts.episodes(Podcasts.featured).take(12) }.getOrDefault(emptyList()) }
    if (eps.isEmpty()) return
    Column {
        SectionTitle("Podcasts · ${Podcasts.featured.host}", "See all" to { nav("podcasts") })
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(eps, key = { _, v -> "pod" + v.id }) { i, v -> SongCard(v, { playFrom(eps, i, Podcasts.featured.name) }, size = 160.dp) }
        }
    }
}
