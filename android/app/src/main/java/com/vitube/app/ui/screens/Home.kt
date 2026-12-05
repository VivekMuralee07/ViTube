package com.vitube.app.ui.screens

import androidx.compose.ui.text.withStyle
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
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.outlined.Explore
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
    // Slides away while scrolling (full-screen browsing) and comes back when scrolling stops.
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
    androidx.compose.animation.AnimatedVisibility(
        com.vitube.app.ui.LocalBarsVisible.current,
        enter = androidx.compose.animation.expandVertically(),
        exit = androidx.compose.animation.shrinkVertically(),
    ) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (title == null) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.vitube.app.R.drawable.logo_mark), null, Modifier.size(30.dp))
            Text(androidx.compose.ui.text.buildAnnotatedString { append("Vi"); withStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFFFF3B47))) { append("Tube") } }, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, modifier = Modifier.padding(start = 10.dp).weight(1f))
        } else {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        }
        actions()
        InboxBell()
        IconButton(onClick = { nav.search() }) { Icon(Icons.Default.Search, "Search") }
        IconButton(onClick = { nav.go("settings") }) { Icon(Icons.Default.Settings, "Settings") }
    }
    }
    }
}

/**
 * A shuffled mix of videos from subscribed channels: channels take turns so one prolific
 * channel can't fill the page, watched videos are left out, and every shuffle is different.
 */
/** Vertical uploads that aren't marked as Shorts usually say so in the title. */
fun isVertical(v: Video) = Regex("""(?i)#shorts?\b|#vertical""").containsMatchIn(v.title)

/**
 * YouTube-style Home: mostly recommendations from outside your subscriptions, with your
 * subscriptions' videos woven in (pattern: new, sub, new, new, sub, …).
 */
fun withDiscovery(mix: List<Video>, extra: List<Video>, seed: Int): List<Video> {
    if (extra.isEmpty()) return mix
    val others = extra.shuffled(kotlin.random.Random(seed)).toMutableList()
    val subs = mix.toMutableList()
    val seen = mutableSetOf<String>()
    val out = mutableListOf<Video>()
    fun take(list: MutableList<Video>) {
        while (list.isNotEmpty()) {
            val v = list.removeAt(0)
            if (seen.add(v.id)) { out += v; return }
        }
    }
    var step = 0
    while (others.isNotEmpty() || subs.isNotEmpty()) {
        val source = when {
            others.isEmpty() -> subs
            subs.isEmpty() -> others
            step % 3 == 1 -> subs
            else -> others
        }
        take(source)
        step++
    }
    return out.take(200)
}

fun forYouMix(videos: List<Video>, seed: Int, watched: (String) -> Boolean): List<Video> {
    val rnd = kotlin.random.Random(seed)
    val byChannel = videos.filter { !it.isShort && !watched(it.id) }
        .groupBy { it.channelId.ifBlank { it.channelName } }
        .values.map { it.shuffled(rnd).toMutableList() }
        .shuffled(rnd)
    val out = mutableListOf<Video>()
    var round = 0
    while (out.size < 120 && byChannel.any { it.size > round }) {
        byChannel.shuffled(rnd).forEach { list -> list.getOrNull(round)?.let { out += it } }
        round++
    }
    return out
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val nav = LocalNav.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val lib by app.library.state.collectAsStateWithLifecycle()
    val feed by Feed.items.collectAsStateWithLifecycle()
    val progress by Feed.progress.collectAsStateWithLifecycle()
    val error by Feed.error.collectAsStateWithLifecycle()
    val filter = rememberFilter()
    val scope = rememberCoroutineScope()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var chip by rememberSaveable { mutableStateOf("foryou") }
    var seed by rememberSaveable { mutableStateOf(kotlin.random.Random.nextInt()) }
    val reshuffle = {
        seed = kotlin.random.Random.nextInt()
        scope.launch { listState.animateScrollToItem(0) }
    }

    val discover by com.vitube.app.data.Discover.items.collectAsStateWithLifecycle()
    val discoverLoading by com.vitube.app.data.Discover.loading.collectAsStateWithLifecycle()
    LaunchedEffect(lib.subscriptions.size) { Feed.load(lib.subscriptions) }
    // Recommendations from what you watched most recently (reloads when your history changes).
    val watchedRecs by com.vitube.app.data.WatchedRecs.items.collectAsStateWithLifecycle()
    val watchedLoading by com.vitube.app.data.WatchedRecs.loading.collectAsStateWithLifecycle()
    val recentKey = lib.history.take(6).joinToString { it.video.id }
    LaunchedEffect(recentKey) { com.vitube.app.data.WatchedRecs.load(lib.history.map { it.video }) }
    LaunchedEffect(feed != null) {
        if (feed != null) com.vitube.app.data.Discover.load(lib.history.map { it.video }, feed.orEmpty(), lib.subscriptions)
    }
    // Tapping the Home tab while already on Home: back to the top with a fresh mix.
    LaunchedEffect(Unit) { com.vitube.app.ui.homeReselect.collect { chip = "foryou"; reshuffle() } }
    // Muted previews of the centred card play only while Home is showing and the app is in front.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> com.vitube.app.player.CardPreview.onHome = true
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> { com.vitube.app.player.CardPreview.onHome = false; com.vitube.app.player.CardPreview.reset() }
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); com.vitube.app.player.CardPreview.onHome = false; com.vitube.app.player.CardPreview.reset() }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar()
        if (lib.subscriptions.isEmpty()) {
            Welcome()
            return@Column
        }
        if (progress < 1f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        PullToRefreshBox(isRefreshing = progress < 1f, onRefresh = {
            reshuffle()
            scope.launch {
                Feed.load(lib.subscriptions, force = true)
                com.vitube.app.data.Discover.load(lib.history.map { it.video }, Feed.items.value.orEmpty(), lib.subscriptions, force = true)
                com.vitube.app.data.WatchedRecs.load(lib.history.map { it.video }, force = true)
            }
        }) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("foryou" to "All", "discover" to "Discover", "latest" to "Subscriptions", "live" to "Live", "today" to "Today", "unwatched" to "Unwatched")) { (id, label) ->
                            FilterChip(
                                selected = chip == id,
                                onClick = { if (chip == id && id == "foryou") { reshuffle() } else { chip = id } },
                                label = { Text(label) },
                                leadingIcon = if (id == "discover") { { Icon(Icons.Outlined.Explore, null, Modifier.size(18.dp)) } } else null,
                                shape = RoundedCornerShape(10.dp),
                            )
                        }
                        item { FilterChip(selected = false, onClick = { nav.go("podcasts") }, label = { Text("Podcasts") }, shape = RoundedCornerShape(10.dp)) }
                        item { FilterChip(selected = false, onClick = { nav.go("explore") }, label = { Text("More") }, shape = RoundedCornerShape(10.dp)) }
                        // Topics picked on first launch
                        items(com.vitube.app.ui.Onboarding.topics(context).toList()) { t ->
                            FilterChip(selected = false, onClick = { nav.search(t) }, label = { Text(t) }, shape = RoundedCornerShape(10.dp))
                        }
                        item { RegionChip() }
                    }
                }
                val all = filter((feed ?: emptyList()).map { Item.V(it) }).map { (it as Item.V).video }
                // Home shows landscape videos only: no Shorts or other vertical videos.
                val regular = all.filterNot { it.isShort || isVertical(it) }
                val videos = when (chip) {
                    "foryou" -> {
                        val subscribed = lib.subscriptions.map { it.id }.toSet()
                        val extra = filter(discover.map { Item.V(it) }).map { (it as Item.V).video }
                            .filter { (it.channelId.isBlank() || it.channelId !in subscribed) && !isVertical(it) && app.library.progressRatio(it.id) < 0.9f }
                        withDiscovery(forYouMix(regular, seed) { id -> app.library.progressRatio(id) > 0.9f }.ifEmpty { regular }, extra, seed)
                    }
                    "discover" -> {
                        val subscribed = lib.subscriptions.map { it.id }.toSet()
                        filter(discover.map { Item.V(it) }).map { (it as Item.V).video }
                            .filter { it.channelId !in subscribed && !isVertical(it) }
                            .shuffled(kotlin.random.Random(seed))
                    }
                    "today" -> regular.filter { Feed.isRecent(it, 24) }
                    "unwatched" -> regular.filter { app.library.progressRatio(it.id) < 0.05f }
                    "live" -> regular.filter { it.isLive }
                    else -> regular
                }
                if (feed == null && error == null) item { Loading() }
                if ((chip == "foryou" || chip == "discover") && discoverLoading && discover.isEmpty()) item {
                    Text(
                        "Finding videos for you…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                error?.let { e -> item { ErrorState(e) { scope.launch { Feed.load(lib.subscriptions, true) } } } }
                if (feed != null && videos.isEmpty()) item { EmptyState(Icons.Outlined.Subscriptions, "Nothing here", "No videos match this filter.") }
                val showingRecs = chip == "foryou" && watchedRecs.isNotEmpty()
                if (videos.isNotEmpty() && !showingRecs) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { SectionHeader(when (chip) { "foryou" -> "For you"; "discover" -> "Discover new channels"; else -> "Latest from your subscriptions" }) }
                        if (chip == "foryou") IconButton(onClick = { reshuffle() }, modifier = Modifier.padding(top = 6.dp, end = 8.dp)) {
                            Icon(Icons.Default.Shuffle, "Shuffle")
                        }
                    }
                }
                // Based on your recent watching: related videos of what you watched last, shown first.
                val recs = if (chip == "foryou") filter(watchedRecs.map { Item.V(it) }).map { (it as Item.V).video }
                    .filter { !isVertical(it) && app.library.progressRatio(it.id) < 0.9f } else emptyList()
                if (chip == "foryou" && recs.isNotEmpty()) {
                    val recIds = recs.map { it.id }.toSet()
                    val more = videos.filterNot { it.id in recIds }
                    item(key = "featured") { FeaturedCard(recs.first(), recs, "Based on your recent watching") }
                    item(key = "recsHeader") {
                        val last = lib.history.firstOrNull()?.video?.title
                        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)) {
                            Text("Based on your recent watching", style = MaterialTheme.typography.titleLarge)
                            if (last != null) Text("Starting with videos like “${last.take(50)}”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                    items(recs.drop(1).take(14), key = { "r" + it.id }) { VideoCard(it, recs, "Based on your recent watching") }
                    val cw = continueWatching()
                    if (cw.isNotEmpty()) item(key = "cw") {
                        ShelfSection("Continue watching", "History" to { nav.go("history") }) {
                            items(cw, key = { "cw" + it.first.id }) { (v, p) -> ShelfVideoCard(v, emptyList(), null, p, 260.dp) }
                        }
                    }
                    items(recs.drop(15).take(10), key = { "r" + it.id }) { VideoCard(it, recs, "Based on your recent watching") }
                    // Then random videos (subscriptions + discovery) below.
                    item(key = "moreHeader") {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                            Text("More to explore", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp).weight(1f))
                            IconButton(onClick = { reshuffle() }, modifier = Modifier.padding(end = 8.dp)) { Icon(Icons.Default.Shuffle, "Shuffle") }
                        }
                    }
                    items(more.take(4), key = { "f" + it.id }) { VideoCard(it, more, "For you") }
                    val latest = regular.sortedByDescending { it.uploadedAt ?: 0 }.filterNot { it.id in recIds }.take(15)
                    if (latest.isNotEmpty()) item(key = "subs") {
                        ShelfSection("From your subscriptions", "See all" to { chip = "latest" }) {
                            items(latest, key = { "s" + it.id }) { ShelfVideoCard(it, latest, "Subscriptions") }
                        }
                    }
                    val shorts = all.filter { it.isShort }.take(15)
                    if (shorts.isNotEmpty()) item(key = "shorts") {
                        ShelfSection("Shorts", "Open Shorts" to { nav.go("shorts") }) {
                            items(shorts, key = { "sh" + it.id }) { v -> ShortCard(v) { nav.play(v) } }
                        }
                    }
                    items(more.drop(4).take(150), key = { "g" + it.id }) { VideoCard(it, more, "For you") }
                } else if (chip == "foryou" && videos.isNotEmpty()) {
                    if (watchedLoading && lib.history.isNotEmpty()) item(key = "recsLoading") {
                        Column {
                            Text("Finding videos based on your recent watching…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                            com.vitube.app.ui.components.SkeletonCard()
                        }
                    }
                    // Magazine layout: a featured video, then cards mixed with shelves of different shapes.
                    item(key = "featured") { FeaturedCard(videos.first(), videos, "For you") }
                    items(videos.drop(1).take(4), key = { "f" + it.id }) { VideoCard(it, videos, "For you") }
                    val cw = continueWatching()
                    if (cw.isNotEmpty()) item(key = "cw") {
                        ShelfSection("Continue watching", "History" to { nav.go("history") }) {
                            items(cw, key = { "cw" + it.first.id }) { (v, p) -> ShelfVideoCard(v, emptyList(), null, p, 260.dp) }
                        }
                    }
                    items(videos.drop(5).take(4), key = { "f" + it.id }) { VideoCard(it, videos, "For you") }
                    val latest = regular.sortedByDescending { it.uploadedAt ?: 0 }.take(15)
                    if (latest.isNotEmpty()) item(key = "subs") {
                        ShelfSection("From your subscriptions", "See all" to { chip = "latest" }) {
                            items(latest, key = { "s" + it.id }) { ShelfVideoCard(it, latest, "Subscriptions") }
                        }
                    }
                    val shorts = all.filter { it.isShort }.take(15)
                    if (shorts.isNotEmpty()) item(key = "shorts") {
                        ShelfSection("Shorts", "Open Shorts" to { nav.go("shorts") }) {
                            items(shorts, key = { "sh" + it.id }) { v -> ShortCard(v) { nav.play(v) } }
                        }
                    }
                    items(videos.drop(9).take(4), key = { "f" + it.id }) { VideoCard(it, videos, "For you") }
                    item(key = "because") { BecauseYouWatched(lib.history.firstOrNull()?.video) { app.library.progressRatio(it.id) > 0.9f } }
                    item(key = "podcasts") { PodcastShelf() }
                    items(videos.drop(13).take(150), key = { "g" + it.id }) { VideoCard(it, videos, "For you") }
                } else {
                    items(videos.take(160), key = { "f" + it.id }) { VideoCard(it) }
                }
            }
        }
    }
}

private val REGION_CODES = listOf("IN", "US", "GB", "CA", "AU", "AE", "SG", "DE", "FR", "JP", "KR", "BR", "MX", "ID", "PH", "NG", "ZA")

/** Shows the content region (e.g. "IN") and lets you switch it. */
@Composable
private fun RegionChip() {
    val settings by app.settings.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = false, onClick = { open = true }, shape = RoundedCornerShape(10.dp),
            leadingIcon = { Icon(Icons.Default.Public, null, Modifier.size(18.dp)) },
            label = { Text(settings.region) },
        )
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            REGION_CODES.forEach { code ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("$code  ·  ${java.util.Locale("", code).displayCountry}") },
                    onClick = {
                        open = false
                        app.settings.update { it.copy(region = code) }
                        YouTube.setLocale(settings.language, code)
                    },
                )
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
