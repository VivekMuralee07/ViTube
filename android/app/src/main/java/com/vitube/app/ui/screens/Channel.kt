package com.vitube.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vitube.app.ViTubeApp
import com.vitube.app.data.ChannelPage
import com.vitube.app.data.Item
import com.vitube.app.data.Paged
import com.vitube.app.data.YouTube
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.components.Avatar
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.ErrorState
import com.vitube.app.ui.components.Fmt
import com.vitube.app.ui.components.ItemView
import com.vitube.app.ui.components.LoadMoreEffect
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.SubscribeButton
import com.vitube.app.ui.components.rememberFilter
import com.vitube.app.ui.theme.BrandGradient

private val TAB_LABELS = mapOf("videos" to "Videos", "shorts" to "Shorts", "livestreams" to "Live", "playlists" to "Playlists", "podcasts" to "Podcasts", "albums" to "Albums")

@Composable
fun ChannelScreen(id: String) {
    val nav = LocalNav.current
    val context = LocalContext.current
    var page by remember { mutableStateOf<ChannelPage?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableStateOf("videos") }
    val items = remember { mutableStateListOf<Item>() }
    var next by remember { mutableStateOf<(suspend () -> Paged<Item>)?>(null) }
    var tabLoading by remember { mutableStateOf(false) }
    var tabError by remember { mutableStateOf<String?>(null) }
    var aboutOpen by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val filter = rememberFilter()

    LaunchedEffect(id, reload) {
        error = null
        runCatching { YouTube.channel(id) }
            .onSuccess {
                page = it
                if (ViTubeApp.instance.library.isSubscribed(it.channel.id)) ViTubeApp.instance.library.updateChannelMeta(it.channel)
            }
            .onFailure { error = it.message ?: "Could not load channel" }
    }
    val tabs = page?.tabs?.mapNotNull { YouTube.tabName(it) }?.filter { it in TAB_LABELS }.orEmpty()
    LaunchedEffect(page, tab) {
        val p = page ?: return@LaunchedEffect
        val t = if (tab in tabs) tab else tabs.firstOrNull() ?: return@LaunchedEffect
        items.clear(); next = null; tabError = null; tabLoading = true
        runCatching { YouTube.channelTab(p, t) }
            .onSuccess { items.addAll(it.items); next = it.next }
            .onFailure { tabError = it.message }
        tabLoading = false
    }
    LoadMoreEffect(listState, next != null) {
        val more = next?.invoke() ?: return@LoadMoreEffect
        items.addAll(more.items)
        next = more.next
    }

    val p = page
    if (p == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            if (error != null) ErrorState(error!!) { reload++ } else Loading()
        }
        return
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        item {
            Box {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 5f).background(Brush.linearGradient(BrandGradient))) {
                    if (p.banner != null) AsyncImage(p.banner, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Row(Modifier.statusBarsPadding()) {
                    IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Box(Modifier.weight(1f))
                    IconButton(onClick = {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, p.channel.url)
                        context.startActivity(android.content.Intent.createChooser(send, "Share channel"))
                    }) { Icon(Icons.Default.Share, "Share") }
                }
            }
        }
        item {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.channel.avatar, p.channel.name, 72.dp)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(p.channel.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (p.channel.subscribers >= 0) Text("${Fmt.count(p.channel.subscribers)} subscribers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (p.description.isNotBlank()) {
                Text(
                    p.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (aboutOpen) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().clickable { aboutOpen = !aboutOpen }.padding(bottom = 4.dp),
                )
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SubscribeButton(p.channel)
                com.vitube.app.ui.components.BellButton(p.channel.id, p.channel.name)
            }
        }
        if (tabs.isNotEmpty()) item {
            val idx = tabs.indexOf(tab).coerceAtLeast(0)
            PrimaryScrollableTabRow(selectedTabIndex = idx, edgePadding = 8.dp) {
                tabs.forEach { t -> Tab(selected = t == tabs[idx], onClick = { tab = t }, text = { Text(TAB_LABELS[t] ?: t) }) }
            }
        }
        when {
            tabLoading -> item { Loading() }
            tabError != null -> item { ErrorState(tabError!!) { reload++ } }
            items.isEmpty() -> item { EmptyState(Icons.Outlined.VideoLibrary, "Nothing here yet") }
            else -> items(filter(items)) { ItemView(it, layout = if (tab == "videos") "card" else "row") }
        }
        if (next != null && !tabLoading) item { Loading() }
    }
}
