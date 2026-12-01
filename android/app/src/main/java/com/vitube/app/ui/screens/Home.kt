package com.vitube.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Feed
import com.vitube.app.data.Item
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.ErrorState
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.SectionHeader
import com.vitube.app.ui.components.VideoCard
import com.vitube.app.ui.components.VideoRow
import com.vitube.app.ui.components.VideoShelf
import com.vitube.app.ui.components.rememberFilter
import com.vitube.app.ui.theme.BrandGradient
import kotlinx.coroutines.launch

private val app get() = ViTubeApp.instance

@Composable
fun TopBar(title: String? = null, actions: @Composable () -> Unit = {}) {
    val nav = LocalNav.current
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (title == null) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Brush.linearGradient(BrandGradient)), contentAlignment = Alignment.Center) {
                Text("▶", color = Color.White, fontSize = 14.sp)
            }
            Text("ViTube", fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, modifier = Modifier.padding(start = 10.dp).weight(1f))
        } else {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        }
        actions()
        IconButton(onClick = { nav.search() }) { Icon(Icons.Default.Search, "Search") }
        IconButton(onClick = { nav.go("settings") }) { Icon(Icons.Default.Settings, "Settings") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val lib by app.library.state.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val feed by Feed.items.collectAsStateWithLifecycle()
    val progress by Feed.progress.collectAsStateWithLifecycle()
    val error by Feed.error.collectAsStateWithLifecycle()
    val filter = rememberFilter()
    val scope = rememberCoroutineScope()
    var chip by rememberSaveable { mutableStateOf("all") }

    LaunchedEffect(lib.subscriptions.size) { Feed.load(lib.subscriptions) }

    Column(Modifier.fillMaxSize()) {
        TopBar()
        if (lib.subscriptions.isEmpty()) {
            Welcome()
            return@Column
        }
        if (progress < 1f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        val continueWatching = lib.history.map { it.video }.filter { v ->
            lib.progress[v.id]?.let { p -> p.durationMs > 60_000 && p.positionMs > p.durationMs * 0.03 && p.positionMs < p.durationMs * 0.92 } == true
        }.take(16)
        PullToRefreshBox(isRefreshing = progress < 1f, onRefresh = { scope.launch { Feed.load(lib.subscriptions, force = true) } }) {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("all" to "All", "today" to "Today", "week" to "This week", "unwatched" to "Unwatched", "live" to "Live")) { (id, label) ->
                            FilterChip(selected = chip == id, onClick = { chip = id }, label = { Text(label) })
                        }
                    }
                }
                if (chip == "all" && continueWatching.isNotEmpty()) item { VideoShelf("Continue watching", continueWatching) }
                val all = filter((feed ?: emptyList()).map { Item.V(it) }).map { (it as Item.V).video }
                val shorts = all.filter { it.isShort }
                var videos = all.filterNot { it.isShort }
                videos = when (chip) {
                    "today" -> videos.filter { Feed.isRecent(it, 24) }
                    "week" -> videos.filter { Feed.isRecent(it, 24 * 7) }
                    "unwatched" -> videos.filter { app.library.progressRatio(it.id) < 0.05f }
                    "live" -> videos.filter { it.isLive }
                    else -> videos
                }
                if (feed == null && error == null) item { Loading() }
                error?.let { e -> item { ErrorState(e) { scope.launch { Feed.load(lib.subscriptions, true) } } } }
                if (feed != null && videos.isEmpty()) item { EmptyState(Icons.Outlined.Subscriptions, "Nothing here", "No videos match this filter.") }
                item { if (videos.isNotEmpty()) SectionHeader("Latest from your subscriptions") }
                items(videos.take(12), key = { "f" + it.id }) { VideoCard(it) }
                if (chip == "all" && shorts.isNotEmpty() && !settings.hideShorts) item { VideoShelf("Shorts", shorts.take(20)) }
                items(videos.drop(12).take(150), key = { "g" + it.id }) { VideoCard(it) }
            }
        }
    }
}

@Composable
private fun Welcome() {
    val nav = LocalNav.current
    var music by remember { mutableStateOf<List<Video>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val lib by app.library.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        runCatching { YouTube.kiosk("trending_music") }.onSuccess { music = it }.onFailure { error = it.message }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(BrandGradient.map { it.copy(alpha = 0.25f) }))
                    .padding(22.dp),
            ) {
                Text("Your videos.\nNo ads. No tracking.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Bring your YouTube subscriptions over and get a clean, chronological feed. Your history and playlists stay on this phone.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp),
                )
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { nav.go("import") }) { Icon(Icons.Default.Upload, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Import subscriptions") }
                    OutlinedButton(onClick = { nav.search() }) { Text("Search") }
                }
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                FlowRow(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Feature(Icons.Default.Block, "Zero ads")
                    Feature(Icons.Default.Shield, "No Google account")
                    Feature(Icons.Default.FastForward, "SponsorBlock")
                    Feature(Icons.Default.Download, "Downloads")
                    Feature(Icons.Default.Palette, "System / Light / Dark")
                }
            }
        }
        if (lib.history.isNotEmpty()) item { VideoShelf("Continue watching", lib.history.map { it.video }.take(12)) }
        item { SectionHeader("Trending in music") }
        when {
            music != null -> items(music!!.take(30), key = { it.id }) { VideoRow(it, music!!, "Trending music") }
            error != null -> item { ErrorState(error!!) }
            else -> item { Loading() }
        }
    }
}

@Composable
private fun Feature(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Text(" $label", style = MaterialTheme.typography.labelLarge)
    }
}
