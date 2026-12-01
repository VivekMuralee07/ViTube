package com.vitube.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Feed
import com.vitube.app.data.Item
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.components.Avatar
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.ErrorState
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.VideoCard
import com.vitube.app.ui.components.VideoRow
import com.vitube.app.ui.components.rememberFilter
import kotlinx.coroutines.launch

private val app get() = ViTubeApp.instance

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen() {
    val nav = LocalNav.current
    val lib by app.library.state.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val feed by Feed.items.collectAsStateWithLifecycle()
    val progress by Feed.progress.collectAsStateWithLifecycle()
    val error by Feed.error.collectAsStateWithLifecycle()
    val filter = rememberFilter()
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable { mutableStateOf("videos") }
    var range by rememberSaveable { mutableStateOf("all") }
    var compact by rememberSaveable { mutableStateOf(false) }
    var channelFilter by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(lib.subscriptions.size) { Feed.load(lib.subscriptions) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Subscriptions") {
            IconButton(onClick = { compact = !compact }) { Icon(if (compact) Icons.Default.ViewAgenda else Icons.Default.ViewList, "Layout") }
            IconButton(onClick = { nav.go("channels") }) { Icon(Icons.Default.ManageAccounts, "Manage") }
        }
        if (lib.subscriptions.isEmpty()) {
            EmptyState(Icons.Outlined.Subscriptions, "No subscriptions yet", "Import them from YouTube (Google Takeout), NewPipe, FreeTube, Invidious or OPML — or subscribe as you browse.") {
                Button(onClick = { nav.go("import") }) { Text("Import subscriptions") }
            }
            return@Column
        }
        if (progress < 1f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        PullToRefreshBox(isRefreshing = progress < 1f, onRefresh = { scope.launch { Feed.load(lib.subscriptions, true) } }) {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    // channel avatars strip
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(lib.subscriptions.sortedBy { it.name.lowercase() }, key = { it.id }) { ch ->
                            Column(
                                Modifier.size(width = 64.dp, height = 84.dp).clickable { channelFilter = if (channelFilter == ch.id) null else ch.id },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Avatar(ch.avatar, ch.name, 52.dp)
                                Text(
                                    ch.name.ifBlank { "…" }, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = if (channelFilter == ch.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
                item {
                    val kinds = if (settings.hideShorts) listOf("videos" to "Videos", "live" to "Live") else listOf("videos" to "Videos", "shorts" to "Shorts", "live" to "Live")
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(kinds) { (id, label) -> FilterChip(kind == id, { kind = id }, { Text(label) }) }
                        items(listOf("all" to "All", "today" to "Today", "week" to "This week", "month" to "This month", "unwatched" to "Unwatched")) { (id, label) ->
                            FilterChip(range == id, { range = id }, { Text(label) })
                        }
                    }
                }
                val all = filter((feed ?: emptyList()).map { Item.V(it) }).map { (it as Item.V).video }
                val shown = all
                    .filter { channelFilter == null || it.channelId == channelFilter }
                    .filter { when (kind) { "shorts" -> it.isShort; "live" -> it.isLive; else -> !it.isShort } }
                    .filter {
                        when (range) {
                            "today" -> Feed.isRecent(it, 24)
                            "week" -> Feed.isRecent(it, 168)
                            "month" -> Feed.isRecent(it, 720)
                            "unwatched" -> app.library.progressRatio(it.id) < 0.05f
                            else -> true
                        }
                    }
                if (feed == null && error == null) item { Loading() }
                error?.let { e -> item { ErrorState(e) { scope.launch { Feed.load(lib.subscriptions, true) } } } }
                if (feed != null && shown.isEmpty()) item { EmptyState(Icons.Outlined.Subscriptions, "No videos", "Nothing matches these filters.") }
                items(shown.take(300), key = { it.id }) { v -> if (compact || kind == "shorts") VideoRow(v, shown, "Subscriptions") else VideoCard(v) }
            }
        }
    }
}
