package com.vitube.tv.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vitube.app.data.Podcasts
import com.vitube.app.data.Video

/** Podcasts: latest full episodes of each show, Raj Shamani's Figuring Out first. */
@Composable
fun PodcastsScreen() {
    val nav = LocalTvNav.current
    var shows by remember { mutableStateOf<List<Pair<Podcasts.Show, List<Video>>>?>(null) }
    LaunchedEffect(Unit) { shows = runCatching { Podcasts.all() }.getOrDefault(emptyList()) }
    val list = shows
    val focus = rememberInitialFocus(list?.firstOrNull()?.second?.firstOrNull()?.id)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item {
            Column(Modifier.padding(start = 48.dp, top = 32.dp, end = 48.dp)) {
                Text("Podcasts", style = MaterialTheme.typography.headlineMedium)
                Text("Full episodes · no ads", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            list == null -> item { CircularProgressIndicator(Modifier.padding(48.dp)) }
            list.isEmpty() -> item { Text("Couldn't load podcasts. Check the internet connection.", Modifier.padding(48.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else -> list.forEachIndexed { i, (show, eps) ->
                item(key = show.handle) {
                    VideoRowSection("${show.name} · ${show.host}", eps.take(30), firstFocus = if (i == 0) focus else null) { j, _ -> nav.play(eps[j], eps) }
                }
            }
        }
    }
}
