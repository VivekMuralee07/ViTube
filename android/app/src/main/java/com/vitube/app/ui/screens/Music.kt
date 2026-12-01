package com.vitube.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.vitube.app.data.Item
import com.vitube.app.data.Paged
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.player.PlayerManager
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.ErrorState
import com.vitube.app.ui.components.LoadMoreEffect
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.SectionHeader
import com.vitube.app.ui.components.VideoRow

/** Music: YouTube Music song search and trending music, played as audio only. */
@Composable
fun MusicScreen() {
    val nav = LocalNav.current
    val keyboard = LocalSoftwareKeyboardController.current
    var text by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember { mutableStateListOf<Video>() }
    var next by remember { mutableStateOf<(suspend () -> Paged<Item>)?>(null) }
    var trending by remember { mutableStateOf<List<Video>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    fun play(list: List<Video>, v: Video, title: String) {
        PlayerManager.play(v, list, title, audioOnly = true)
        nav.watch()
    }

    LaunchedEffect(reload) {
        if (trending == null) runCatching { YouTube.kiosk("trending_music") }.onSuccess { trending = it }.onFailure { error = it.message }
    }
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
        Text(
            "Songs play as audio only — less data, and they keep playing with the screen off.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (query.isNotBlank()) {
                if (loading) item { Loading() }
                error?.let { e -> item { ErrorState(e) { reload++ } } }
                if (!loading && error == null && results.isEmpty()) item { EmptyState(Icons.Outlined.MusicNote, "No songs found") }
                items(results, key = { "r" + it.id }) { v -> VideoRow(v) { play(results.toList(), v, "Music: $query") } }
            } else {
                item { SectionHeader("Trending music") }
                val list = trending
                when {
                    list != null -> items(list, key = { "t" + it.id }) { v -> VideoRow(v) { play(list, v, "Trending music") } }
                    error != null -> item { ErrorState(error!!) { error = null; reload++ } }
                    else -> item { Loading() }
                }
            }
        }
    }
}
