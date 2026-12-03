package com.vitube.tv.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.vitube.app.data.ChannelPage
import com.vitube.app.data.Item
import com.vitube.app.data.Paged
import com.vitube.app.data.SearchFilter
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.ui.components.Fmt
import com.vitube.tv.TvApp
import com.vitube.tv.data.PhoneLink
import com.vitube.tv.data.TvFeed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val store get() = TvApp.instance.store

/** Moves the remote's focus to [FocusRequester] once [key] (e.g. the first item) is on screen. */
@Composable
fun rememberInitialFocus(key: Any?): FocusRequester {
    val fr = remember { FocusRequester() }
    LaunchedEffect(key) {
        if (key == null) return@LaunchedEffect
        repeat(5) { delay(200); if (runCatching { fr.requestFocus() }.isSuccess) return@LaunchedEffect }
    }
    return fr
}

@Composable
private fun ScreenTitle(text: String, sub: String? = null) {
    Column(Modifier.padding(start = 48.dp, top = 32.dp, bottom = 4.dp)) {
        Text(text, style = MaterialTheme.typography.headlineMedium)
        if (sub != null) Text(sub, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ───────── Home ─────────
@Composable
fun HomeScreen() {
    val nav = LocalTvNav.current
    val data by store.state.collectAsState()
    val recs by TvFeed.recommended.collectAsState()
    val subs by TvFeed.subscriptions.collectAsState()
    val charts by TvFeed.charts.collectAsState()
    val loading by TvFeed.loading.collectAsState()
    val because by TvFeed.becauseRows.collectAsState()
    val recentKey = data.history.take(6).joinToString { it.video.id } + "|" + data.subscriptions.size
    // Every time Home opens (and after watching something new) the picks are re-mixed.
    LaunchedEffect(recentKey) { TvFeed.load() }
    val cw = remember(data.history, data.progress) { store.continueWatching(data) }
    val firstRow = when {
        cw.isNotEmpty() -> "cw"
        recs.isNotEmpty() -> "recs"
        !subs.isNullOrEmpty() -> "subs"
        charts.isNotEmpty() -> "charts"
        data.subscriptions.isEmpty() && data.history.isEmpty() -> "welcome"
        else -> null
    }
    val focus = rememberInitialFocus(firstRow)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item {
            Row(Modifier.padding(start = 48.dp, top = 32.dp, end = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting(), style = MaterialTheme.typography.headlineMedium)
                    Text("No ads · no tracking", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (loading) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            }
        }
        if (firstRow == "welcome") item {
            TvMessage(
                "Bring your library to the TV",
                "Send your subscriptions, history and playlists from ViTube on your phone. Until then, here's what's trending.",
                "Import from your phone" to { nav.phoneImport() }, focus,
            )
        }
        if (cw.isNotEmpty()) item {
            VideoRowSection("Continue watching", cw.map { it.first }, progress = { v -> store.progressRatio(v.id) }, firstFocus = if (firstRow == "cw") focus else null) { _, v -> nav.play(v) }
        }
        if (recs.isNotEmpty()) item {
            VideoRowSection("Mix for you", recs.take(30), firstFocus = if (firstRow == "recs") focus else null) { i, _ -> nav.play(recs[i], recs) }
        }
        because.firstOrNull()?.let { (title, videos) ->
            item(key = "because0") { VideoRowSection("Because you watched “${title.take(45)}”", videos) { i, _ -> nav.play(videos[i], videos) } }
        }
        val s = subs.orEmpty()
        if (s.isNotEmpty()) item {
            VideoRowSection("From your subscriptions", s.take(30), firstFocus = if (firstRow == "subs") focus else null) { i, _ -> nav.play(s[i], s) }
        }
        // More "because you watched" rows further down, between the others.
        because.drop(1).forEachIndexed { bi, (title, videos) ->
            item(key = "because${bi + 1}") { VideoRowSection("Because you watched “${title.take(45)}”", videos) { i, _ -> nav.play(videos[i], videos) } }
        }
        charts.forEachIndexed { ci, (title, videos) ->
            item(key = "chart$title") {
                VideoRowSection("Trending · $title", videos.take(25), firstFocus = if (firstRow == "charts" && ci == 0) focus else null) { i, _ -> nav.play(videos[i], videos) }
            }
        }
        if (recs.size > 30) item { VideoRowSection("More for you", recs.drop(30)) { i, _ -> nav.play(recs[30 + i], recs) } }
    }
}

private fun greeting() = when (java.time.LocalTime.now().hour) {
    in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Late-night viewing"
}

// ───────── Search ─────────
@Composable
fun SearchScreen() {
    val nav = LocalTvNav.current
    val data by store.state.collectAsState()
    var text by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val results = remember { mutableStateListOf<Video>() }
    var next by remember { mutableStateOf<(suspend () -> Paged<Item>)?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val fieldFocus = rememberInitialFocus(Unit)
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && !said.isNullOrBlank()) { text = said; query = said }
    }
    fun submit(q: String) { if (q.isNotBlank()) { text = q; query = q; store.addSearch(q) } }
    LaunchedEffect(text) {
        if (text.isBlank() || text == query) { suggestions = emptyList(); return@LaunchedEffect }
        delay(250); suggestions = YouTube.suggestions(text).take(8)
    }
    LaunchedEffect(query) {
        if (query.isBlank()) return@LaunchedEffect
        results.clear(); next = null; loading = true
        runCatching { YouTube.search(query, SearchFilter.VIDEOS).first }
            .onSuccess { p -> results.addAll(p.items.filterIsInstance<Item.V>().map { it.video }.filterNot { it.isShort }); next = p.next }
        loading = false
    }
    LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 48.dp, end = 48.dp, bottom = 48.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        item(span = { GridItemSpan(4) }) {
            Column(Modifier.padding(top = 32.dp)) {
                Text("Search", style = MaterialTheme.typography.headlineMedium)
                Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        text, { text = it }, singleLine = true, placeholder = { Text("Search YouTube") }, shape = RoundedCornerShape(50),
                        leadingIcon = { androidx.compose.material3.Icon(Icons.Default.Search, null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { submit(text) }),
                        modifier = Modifier.weight(1f).focusRequester(fieldFocus),
                    )
                    TvButton("Voice", Icons.Default.Mic, modifier = Modifier.padding(start = 16.dp)) {
                        runCatching {
                            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "Search YouTube"))
                        }.onFailure { nav.message("Voice search isn't available here. Use the remote's mic button on the keyboard.") }
                    }
                }
                val chips = suggestions.ifEmpty { if (query.isBlank()) data.searchHistory.take(8) else emptyList() }
                if (chips.isNotEmpty()) LazyRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(chips) { c -> TvButton(c) { submit(c) } }
                }
            }
        }
        itemsIndexed(results, key = { i, v -> "$i${v.id}" }) { i, v -> VideoCard(v, width = 400.dp) { nav.play(v, results.toList()) } }
        if (loading) item(span = { GridItemSpan(4) }) { CircularProgressIndicator(Modifier.padding(24.dp)) }
        if (next != null && !loading && results.isNotEmpty()) item(span = { GridItemSpan(4) }) {
            TvButton("Load more") {
                val n = next ?: return@TvButton
                loading = true
                scope.launch { runCatching { n() }.onSuccess { p -> results.addAll(p.items.filterIsInstance<Item.V>().map { it.video }.filterNot { it.isShort }); next = p.next }; loading = false }
            }
        }
    }
}

// ───────── Subscriptions ─────────
@Composable
fun SubscriptionsScreen() {
    val nav = LocalTvNav.current
    val data by store.state.collectAsState()
    val feed by TvFeed.subscriptions.collectAsState()
    LaunchedEffect(data.subscriptions.size) { TvFeed.load() }
    val focus = rememberInitialFocus(if (data.subscriptions.isEmpty()) "empty" else data.subscriptions.first().id)
    if (data.subscriptions.isEmpty()) {
        Column { ScreenTitle("Subscriptions"); TvMessage("No subscriptions yet", "Send them from ViTube on your phone, or subscribe from any channel page.", "Import from your phone" to { nav.phoneImport() }, focus) }
        return
    }
    val videos = feed.orEmpty()
    LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 48.dp, end = 48.dp, bottom = 48.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        item(span = { GridItemSpan(4) }) {
            Column {
                Column(Modifier.padding(top = 32.dp)) {
                    Text("Subscriptions", style = MaterialTheme.typography.headlineMedium)
                    Text("${data.subscriptions.size} channels", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyRow(Modifier.padding(top = 16.dp), contentPadding = PaddingValues(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    items(data.subscriptions.size) { i -> val c = data.subscriptions[i]; ChannelBubble(c, if (i == 0) focus else null) { nav.channel(c.id) } }
                }
                Text("Latest", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
            }
        }
        if (feed == null) item(span = { GridItemSpan(4) }) { CircularProgressIndicator() }
        itemsIndexed(videos, key = { i, v -> "$i${v.id}" }) { i, v -> VideoCard(v, width = 400.dp, progress = store.progressRatio(v.id)) { nav.play(v, videos) } }
    }
}

// ───────── Library ─────────
@Composable
fun LibraryScreen() {
    val nav = LocalTvNav.current
    val data by store.state.collectAsState()
    val cw = remember(data.history, data.progress) { store.continueWatching(data) }
    val history = data.history.map { it.video }.take(40)
    val empty = cw.isEmpty() && history.isEmpty() && data.watchLater.isEmpty() && data.liked.isEmpty() && data.playlists.isEmpty()
    val focus = rememberInitialFocus(if (empty) "empty" else "lib")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item { ScreenTitle("Library") }
        if (empty) item { TvMessage("Nothing here yet", "Videos you watch, save or like appear here. You can also bring your library from your phone.", "Import from your phone" to { nav.phoneImport() }, focus) }
        var first = true
        fun takeFocus(): FocusRequester? = if (first) { first = false; focus } else null
        if (cw.isNotEmpty()) { val f = takeFocus(); item { VideoRowSection("Continue watching", cw.map { it.first }, progress = { store.progressRatio(it.id) }, firstFocus = f) { _, v -> nav.play(v) } } }
        if (history.isNotEmpty()) { val f = takeFocus(); item { VideoRowSection("History", history, progress = { store.progressRatio(it.id) }, firstFocus = f) { _, v -> nav.play(v) } } }
        if (data.watchLater.isNotEmpty()) { val f = takeFocus(); item { VideoRowSection("Watch later", data.watchLater, firstFocus = f) { i, _ -> nav.play(data.watchLater[i], data.watchLater) } } }
        if (data.liked.isNotEmpty()) { val f = takeFocus(); item { VideoRowSection("Liked videos", data.liked, firstFocus = f) { i, _ -> nav.play(data.liked[i], data.liked) } } }
        data.playlists.filter { it.videos.isNotEmpty() }.forEach { p ->
            val f = takeFocus()
            item(key = "pl" + p.id) { VideoRowSection(p.title, p.videos, firstFocus = f) { i, _ -> nav.play(p.videos[i], p.videos) } }
        }
    }
}

// ───────── Channel ─────────
@Composable
fun ChannelScreen(id: String) {
    val nav = LocalTvNav.current
    val data by store.state.collectAsState()
    var page by remember { mutableStateOf<ChannelPage?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val videos = remember { mutableStateListOf<Video>() }
    var next by remember { mutableStateOf<(suspend () -> Paged<Item>)?>(null) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(id) {
        runCatching { YouTube.channel(id) }.onSuccess { p ->
            page = p
            runCatching { YouTube.channelTab(p, "videos") }.onSuccess { t -> videos.addAll(t.items.filterIsInstance<Item.V>().map { it.video }); next = t.next }
        }.onFailure { error = it.message ?: "Couldn't open this channel" }
        loading = false
    }
    val p = page
    val focus = rememberInitialFocus(if (p != null || error != null) "ready" else null)
    if (p == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (error != null) TvMessage("Couldn't open this channel", error!!, "Back" to { nav.back() }, focus) else CircularProgressIndicator()
        }
        return
    }
    val subscribed = data.subscriptions.any { it.id == p.channel.id }
    LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 48.dp, end = 48.dp, bottom = 48.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
        item(span = { GridItemSpan(4) }) {
            Box(Modifier.fillMaxWidth().padding(top = 24.dp).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(Brand.map { it.copy(alpha = 0.35f) }))) {
                if (p.banner != null) AsyncImage(p.banner, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(), alpha = 0.35f)
                Row(Modifier.padding(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(110.dp).clip(CircleShape).background(Brush.linearGradient(Brand)), contentAlignment = Alignment.Center) {
                        Text(p.channel.name.take(1).uppercase(), color = Color.White, fontSize = 40.sp)
                        if (p.channel.avatar != null) AsyncImage(p.channel.avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 24.dp)) {
                        Text(p.channel.name, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                        if (p.channel.subscribers >= 0) Text("${Fmt.count(p.channel.subscribers)} subscribers", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TvButton(if (subscribed) "Subscribed" else "Subscribe", if (subscribed) Icons.Default.Check else Icons.Default.NotificationsNone, selected = subscribed, focusRequester = focus) {
                        nav.message(if (store.toggleSubscription(p.channel)) "Subscribed to ${p.channel.name}" else "Unsubscribed")
                    }
                }
            }
        }
        item(span = { GridItemSpan(4) }) { Text("Videos", style = MaterialTheme.typography.titleLarge) }
        itemsIndexed(videos, key = { i, v -> "$i${v.id}" }) { _, v -> VideoCard(v, width = 400.dp, progress = store.progressRatio(v.id)) { nav.play(v, videos.toList()) } }
        if (loading) item(span = { GridItemSpan(4) }) { CircularProgressIndicator() }
        if (next != null && !loading) item(span = { GridItemSpan(4) }) {
            TvButton("Load more") {
                val n = next ?: return@TvButton
                loading = true
                scope.launch { runCatching { n() }.onSuccess { t -> videos.addAll(t.items.filterIsInstance<Item.V>().map { it.video }); next = t.next }; loading = false }
            }
        }
    }
}

// ───────── Settings ─────────
private val QUALITIES = listOf(0, 2160, 1440, 1080, 720, 480)
private val REGIONS = listOf("" to "Automatic", "IN" to "India", "US" to "United States", "GB" to "United Kingdom", "CA" to "Canada", "AU" to "Australia", "AE" to "UAE", "SG" to "Singapore")

@Composable
fun SettingsScreen() {
    val nav = LocalTvNav.current
    val data by store.state.collectAsState()
    val updater = TvApp.instance.updater
    val scope = rememberCoroutineScope()
    val focus = rememberInitialFocus(Unit)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 48.dp, end = 48.dp, bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("Settings", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 32.dp, bottom = 8.dp)) }
        item { SettingRow("Import from your phone", "Subscriptions, history and playlists from ViTube on your phone", focus) { nav.phoneImport() } }
        item {
            SettingRow("Video quality", if (data.maxQuality <= 0) "Auto" else "Up to ${data.maxQuality}p" + if (data.maxQuality >= 2160) " (4K)" else "") {
                val i = QUALITIES.indexOf(data.maxQuality).coerceAtLeast(0)
                store.edit { it.copy(maxQuality = QUALITIES[(i + 1) % QUALITIES.size]) }
            }
        }
        item { SettingRow("Captions (English)", if (data.captions) "On" else "Off") { com.vitube.tv.player.TvPlayer.setCaptions(!data.captions) } }
        item { SettingRow("SponsorBlock", if (data.sponsorBlock) "Skips sponsor reads and self-promotion" else "Off") { store.edit { it.copy(sponsorBlock = !it.sponsorBlock) } } }
        item { SettingRow("Autoplay next video", if (data.autoplay) "On" else "Off") { store.edit { it.copy(autoplay = !it.autoplay) } } }
        item {
            SettingRow("Content region", REGIONS.firstOrNull { it.first == data.region }?.second ?: data.region) {
                val i = REGIONS.indexOfFirst { it.first == data.region }.coerceAtLeast(0)
                val r = REGIONS[(i + 1) % REGIONS.size].first
                store.edit { it.copy(region = r) }
                YouTube.setLocale(java.util.Locale.getDefault().language.ifBlank { "en" }, r.ifBlank { java.util.Locale.getDefault().country.ifBlank { "US" } })
                scope.launch { TvFeed.load(force = true) }
            }
        }
        item { SettingRow("Check for updates", "Installed: ${updater.currentVersion}") { updater.manual = true; scope.launch { updater.check() } } }
        item { SettingRow("Check for updates automatically", if (data.autoUpdate) "On" else "Off") { store.edit { it.copy(autoUpdate = !it.autoUpdate) } } }
        item { SettingRow("Clear watch history", "${data.history.size} videos") { store.clearHistory(); nav.message("History cleared") } }
        item {
            Text(
                "ViTube TV · private, ad-free YouTube on your TV. Videos come straight from YouTube using NewPipe Extractor; your library stays on this TV.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun SettingRow(title: String, value: String, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().optionalFocus(focusRequester).onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(18.dp)).background(if (focused) Color.White else MaterialTheme.colorScheme.surfaceContainer)
            .remoteClick(onClick).padding(horizontal = 24.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (focused) Color(0xFF111111) else MaterialTheme.colorScheme.onSurface)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = if (focused) Color(0xFF444444) else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}


// ───────── Import from your phone ─────────
@Composable
fun PhoneImportScreen() {
    val nav = LocalTvNav.current
    val info by PhoneLink.info.collectAsState()
    var last by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { PhoneLink.start(); onDispose { PhoneLink.stop() } }
    LaunchedEffect(Unit) { PhoneLink.events.collect { last = it; nav.message(it) } }
    val focus = rememberInitialFocus(Unit)
    Column(Modifier.fillMaxSize().padding(64.dp), verticalArrangement = Arrangement.Center) {
        Text("Import from your phone", style = MaterialTheme.typography.headlineLarge)
        Text(
            "On your phone open ViTube → Library → Import & export → Send to ViTube TV, and type in:",
            style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp),
        )
        val i = info
        if (i == null) CircularProgressIndicator(Modifier.padding(top = 32.dp)) else Row(Modifier.padding(top = 32.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Column(Modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(28.dp)) {
                Text("TV address", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${i.address}:${i.port}", style = MaterialTheme.typography.displaySmall)
            }
            Column(Modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(28.dp)) {
                Text("Code", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(i.code.toCharArray().joinToString(" "), style = MaterialTheme.typography.displaySmall, color = Color.White)
            }
        }
        Text(
            "The phone and the TV must be on the same Wi-Fi. This screen only accepts your library while it's open.",
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 28.dp),
        )
        last?.let { Text(it, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 20.dp)) }
        TvButton("Done", focusRequester = focus, modifier = Modifier.padding(top = 28.dp)) { nav.back() }
    }
}
