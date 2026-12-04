package com.vitube.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitube.app.data.Item
import com.vitube.app.data.SearchFilter
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.ErrorState
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.VideoCard
import com.vitube.app.ui.components.rememberFilter

/** Topics (each built from searches about that topic, see Topics) and Podcasts; the ones you watch most first. */
private val TOPICS by lazy {
    val history = com.vitube.app.ViTubeApp.instance.library.state.value.history.map { it.video }
    com.vitube.app.data.Topics.ranked(history).map { "t:" + it.id to it.title }.let { t -> t.take(2) + ("podcasts" to "Podcasts") + t.drop(2) }
}

@Composable
fun ExploreScreen() {
    var selected by rememberSaveable { mutableStateOf(TOPICS.first().first) }
    var videos by remember { mutableStateOf<List<Video>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val filter = rememberFilter()

    LaunchedEffect(selected, reload) {
        videos = null
        error = null
        runCatching {
            when {
                selected == "podcasts" -> com.vitube.app.data.Podcasts.latest(40)
                selected.startsWith("t:") -> com.vitube.app.data.Topics.all.first { "t:" + it.id == selected }.let { com.vitube.app.data.Topics.videos(it, 40) }
                else -> YouTube.search(selected.removePrefix("q:"), SearchFilter.VIDEOS).first.items.filterIsInstance<Item.V>().map { it.video }
            }
        }.onSuccess { videos = it }.onFailure { error = it.message ?: "Failed to load" }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Explore")
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(TOPICS) { (id, label) -> FilterChip(selected == id, { selected = id }, { Text(label) }) }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp)) {
            val list = videos
            when {
                error != null -> item { ErrorState(error!!) { reload++ } }
                list == null -> item { Loading() }
                list.isEmpty() -> item { EmptyState(Icons.Outlined.Explore, "Nothing here right now") }
                else -> {
                    val shown = filter(list.map { Item.V(it) }).map { (it as Item.V).video }
                    items(shown, key = { it.id }) { VideoCard(it, shown, TOPICS.firstOrNull { t -> t.first == selected }?.second) }
                }
            }
        }
    }
}
