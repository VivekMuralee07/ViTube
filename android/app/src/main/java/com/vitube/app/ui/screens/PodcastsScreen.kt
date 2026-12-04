package com.vitube.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitube.app.data.Podcasts
import com.vitube.app.data.Video
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.ErrorState
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.SectionHeader
import com.vitube.app.ui.components.VideoCard

/** Podcasts: full episodes of each show (no clips or Shorts), Raj Shamani's Figuring Out first. */
@Composable
fun PodcastsScreen() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var episodes by remember { mutableStateOf<List<Video>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val show = Podcasts.shows[selected]
    LaunchedEffect(selected, reload) {
        episodes = null; error = null
        runCatching { Podcasts.episodes(show) }.onSuccess { episodes = it }.onFailure { error = it.message ?: "Couldn't load episodes" }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Podcasts")
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Podcasts.shows.size) { i -> FilterChip(selected == i, { selected = i }, { Text(Podcasts.shows[i].name) }) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp)) {
            item { SectionHeader("${show.name} · ${show.host}") }
            val list = episodes
            when {
                error != null -> item { ErrorState(error!!) { reload++ } }
                list == null -> item { Loading() }
                list.isEmpty() -> item { EmptyState(Icons.Outlined.Mic, "No episodes found") }
                else -> lazyItems(list, key = { it.id }) { VideoCard(it, list, show.name) }
            }
        }
    }
}

private val podcastCache = mutableListOf<Video>()

/** Home shelf: latest episodes of Raj Shamani's Figuring Out and the other shows. */
@Composable
fun PodcastShelf() {
    val nav = com.vitube.app.ui.LocalNav.current
    var eps by remember { mutableStateOf(podcastCache.toList()) }
    LaunchedEffect(Unit) {
        if (eps.isEmpty()) {
            val featured = runCatching { Podcasts.episodes(Podcasts.featured).take(8) }.getOrDefault(emptyList())
            val others = runCatching { Podcasts.latest(12) }.getOrDefault(emptyList())
            eps = (featured + others).distinctBy { it.id }.take(16)
            podcastCache.clear(); podcastCache.addAll(eps)
        }
    }
    if (eps.isEmpty()) return
    ShelfSection("Podcasts", "See all" to { nav.go("podcasts") }) {
        lazyItems(eps, key = { "p" + it.id }) { ShelfVideoCard(it, eps, "Podcasts") }
    }
}
