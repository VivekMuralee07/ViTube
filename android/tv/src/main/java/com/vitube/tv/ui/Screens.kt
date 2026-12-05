@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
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
    // Featured backdrop: the selected video, big at the top (changes as you move along the rows).
    val fallback = cw.firstOrNull()?.first ?: recs.firstOrNull() ?: subs?.firstOrNull() ?: charts.firstOrNull()?.second?.firstOrNull()
    val spot = Spotlight.video ?: fallback
    var shown by remember { mutableStateOf(spot) }
    LaunchedEffect(spot?.id) { if (shown == null) shown = spot else { delay(220); shown = spot } }
    val glow = accent()
    val bg = MaterialTheme.colorScheme.background

    Box(Modifier.fillMaxSize().accentGlow(glow)) {
        shown?.let { v ->
            Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.6f).fillMaxHeight(0.62f)) {
                androidx.compose.animation.Crossfade(v, animationSpec = androidx.compose.animation.core.tween(500), label = "backdrop") { b -> Thumb(b, Modifier.fillMaxSize()) }
                Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(bg, bg.copy(alpha = 0.8f), bg.copy(alpha = 0.35f), Color.Transparent), endX = 1100f)))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, bg.copy(alpha = 0.85f), bg))))
            }
        }
        Column(Modifier.fillMaxSize()) {
            HomeHero(shown, loading && recs.isEmpty() && charts.isEmpty())
            HomeRows(Modifier.weight(1f), firstRow, focus, cw, recs, because, subs.orEmpty(), charts, loading)
        }
    }
}

/** Big title area for the selected video. */
@Composable
private fun HomeHero(v: Video?, loading: Boolean) {
    val glow = accent()
    val nav = LocalTvNav.current
    Row(Modifier.fillMaxWidth().height(200.dp).padding(start = 48.dp, top = 28.dp, end = 48.dp)) {
        Column(Modifier.fillMaxWidth(0.5f)) {
            Text("${greeting()}  ·  No ads", style = MaterialTheme.typography.titleSmall, color = glow)
            if (v != null) {
                Text(v.title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                Text(
                    listOfNotNull(v.channelName.ifBlank { null }, Fmt.views(v.views).ifBlank { null }, v.uploaded, Fmt.duration(v.duration).ifBlank { null }).joinToString("  •  "),
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
                )
                // Resume: press ▲ from the row to reach it. Opening the card itself starts from the beginning.
                val p = store.progressRatio(v.id)
                if (p > 0.02f && p < 0.995f) Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton("Resume · ${(p * 100).toInt()}% watched", Icons.Default.PlayArrow, selected = true) { nav.resume(v) }
                    TvButton("Play from start", Icons.Default.Replay) { nav.play(v) }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (loading) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp, color = glow)
    }
}

@Composable
private fun HomeRows(
    modifier: Modifier, firstRow: String?, focus: FocusRequester, cw: List<Pair<Video, Float>>, recs: List<Video>,
    because: List<Pair<String, List<Video>>>, s: List<Video>, charts: List<Pair<String, List<Video>>>, loading: Boolean,
) {
    val nav = LocalTvNav.current
    // The selected row moves to the top of the list, so the row above it is scrolled fully out of
    // sight (instead of its titles peeking out under the title area); the top edge also fades.
    val lead = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }
    val rowSpec = androidx.compose.foundation.gestures.LocalBringIntoViewSpec.current
    val snapToTop = remember(lead) {
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - lead
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalRowScroll provides rowSpec, androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides snapToTop) {
    LazyColumn(
        modifier.fillMaxWidth().clipToBounds()
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 12.dp.toPx() / size.height to Color.Black), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            },
        // Room below the last row so it can move to the top too.
        contentPadding = PaddingValues(bottom = 220.dp),
    ) {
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
        if (s.isNotEmpty()) item {
            VideoRowSection("From your subscriptions", s.take(30), firstFocus = if (firstRow == "subs") focus else null) { i, _ -> nav.play(s[i], s) }
        }
        // More "because you watched" rows further down, between the others.
        because.drop(1).forEachIndexed { bi, (title, videos) ->
            item(key = "because${bi + 1}") { VideoRowSection("Because you watched “${title.take(45)}”", videos) { i, _ -> nav.play(videos[i], videos) } }
        }
        charts.forEachIndexed { ci, (title, videos) ->
            item(key = "chart$title") {
                VideoRowSection(title, videos.take(25), firstFocus = if (firstRow == "charts" && ci == 0) focus else null) { i, _ -> nav.play(videos[i], videos) }
            }
        }
        if (recs.size > 30) item { VideoRowSection("More for you", recs.drop(30)) { i, _ -> nav.play(recs[30 + i], recs) } }
        // Shimmering placeholders while the rows are still loading.
        if (loading && charts.isEmpty()) items(2) { SkeletonRow() }
    }
}
}

private fun greeting() = when (java.time.LocalTime.now().hour) {
    in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Late-night viewing"
}

// ───────── Search ─────────
/** Search requests from outside (Google Assistant, the remote's search key). */
object SearchRequests {
    val query = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    val voice = kotlinx.coroutines.flow.MutableStateFlow(false)
}

private val KEYS = listOf(
    "a", "b", "c", "d", "e", "f", "g",
    "h", "i", "j", "k", "l", "m", "n",
    "o", "p", "q", "r", "s", "t", "u",
    "v", "w", "x", "y", "z", "1", "2",
    "3", "4", "5", "6", "7", "8", "9",
    "0", "-", "'", "␣", "⌫", "✕", "🎤",
)

/**
 * Search for the remote: a big A–Z keyboard on the left, suggestions on the right, results
 * below that update as you type. Voice search with the 🎤 key (or the remote's search key /
 * Google Assistant). [music] searches songs and plays them in music mode.
 */
@Composable
fun SearchScreen(music: Boolean = false) {
    val nav = LocalTvNav.current
    val data by store.state.collectAsState()
    var text by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val results = remember { mutableStateListOf<Video>() }
    var next by remember { mutableStateOf<(suspend () -> Paged<Item>)?>(null) }
    var loading by remember { mutableStateOf(false) }
    var systemKeyboard by remember { mutableStateOf(false) }
    var searchId by remember { mutableStateOf(0) }
    var jumpToResults by remember { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val firstResult = remember { FocusRequester() }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val keyFocus = rememberInitialFocus(Unit)
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && !said.isNullOrBlank()) { text = said; query = said; store.addSearch(said) }
    }
    fun startVoice() {
        runCatching {
            voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, if (music) "Search songs" else "Search YouTube"))
        }.onFailure { nav.message("Voice search isn't available on this TV") }
    }
    // Pressing Search / Enter always searches (even the same words again) and jumps to the results.
    fun submit(q: String) {
        val t = q.trim()
        if (t.isBlank()) { nav.message("Type something to search"); return }
        text = t; query = t; searchId++; jumpToResults = true; store.addSearch(t)
        keyboardController?.hide()
    }
    // Requests from Google Assistant / the remote's search key
    val pending by SearchRequests.query.collectAsState()
    val voiceNow by SearchRequests.voice.collectAsState()
    LaunchedEffect(pending) { pending?.let { submit(it); SearchRequests.query.value = null } }
    LaunchedEffect(voiceNow) { if (voiceNow) { SearchRequests.voice.value = false; startVoice() } }
    LaunchedEffect(text) {
        if (text.isBlank()) { suggestions = emptyList(); return@LaunchedEffect }
        delay(250); suggestions = YouTube.suggestions(text).take(7)
        // Results follow your typing after a short pause.
        delay(900); if (text.length >= 3 && text != query) query = text
    }
    LaunchedEffect(query, searchId) {
        if (query.isBlank()) return@LaunchedEffect
        results.clear(); next = null; loading = true
        runCatching { if (music) YouTube.musicSearch(query) else YouTube.search(query, SearchFilter.VIDEOS).first }
            .onSuccess { p -> results.addAll(p.items.filterIsInstance<Item.V>().map { it.video }.filterNot { it.isShort }); next = p.next }
            .onFailure { nav.message("Search didn't work: ${it.message ?: "check the internet connection"}") }
        loading = false
        if (jumpToResults) {
            jumpToResults = false
            if (results.isEmpty()) { if (!loading) nav.message("No results for “$query”") }
            else { systemKeyboard = false; listState.animateScrollToItem(1); delay(80); runCatching { firstResult.requestFocus() } }
        }
    }
    fun key(k: String) = when (k) {
        "␣" -> text += " "
        "⌫" -> text = text.dropLast(1)
        "✕" -> { text = ""; query = ""; results.clear() }
        "🎤" -> startVoice()
        else -> text += k
    }

    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 48.dp, end = 48.dp, bottom = 48.dp)) {
        item {
            Column(Modifier.padding(top = 28.dp)) {
                Text(if (music) "Search songs" else "Search", style = MaterialTheme.typography.headlineMedium)
                // what you've typed
                Box(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 22.dp, vertical = 14.dp)) {
                    Text(text.ifEmpty { if (music) "Songs, artists, albums" else "Type with the keys below or press 🎤" } + if (text.isNotEmpty()) "▏" else "",
                        style = MaterialTheme.typography.headlineSmall, color = if (text.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, maxLines = 1)
                }
                Row(Modifier.padding(top = 16.dp)) {
                    // A–Z keyboard
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        KEYS.chunked(7).forEachIndexed { r, row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEachIndexed { c, k -> KeyButton(k, if (r == 0 && c == 0) keyFocus else null) { key(k) } }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvButton("Search") { submit(text) }
                            TvButton(if (systemKeyboard) "Hide TV keyboard" else "TV keyboard") { systemKeyboard = !systemKeyboard }
                        }
                        if (systemKeyboard) OutlinedTextField(
                            text, { text = it }, singleLine = true, placeholder = { Text("Type here") }, shape = RoundedCornerShape(50),
                            // TV keyboards send different "enter" actions (Search, Go, Done or a plain Enter key): all of them search.
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submit(text) }, onGo = { submit(text) }, onDone = { submit(text) }, onSend = { submit(text) }),
                            modifier = Modifier.width(470.dp).onPreviewKeyEvent { e ->
                                val enter = e.key == Key.Enter || e.key == Key.NumPadEnter
                                if (enter && e.type == KeyEventType.KeyUp) submit(text)
                                enter
                            },
                        )
                    }
                    // suggestions / recent searches
                    Column(Modifier.padding(start = 32.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val list = suggestions.ifEmpty { data.searchHistory.take(7) }
                        if (list.isNotEmpty()) Text(if (suggestions.isEmpty()) "Recent" else "Suggestions", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        list.forEach { sug -> TvButton(sug, Icons.Default.Search, modifier = Modifier.fillMaxWidth()) { submit(sug) } }
                    }
                }
                if (query.isNotBlank()) Text("Results for “$query”", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
            }
        }
        // results, four per row
        items(results.chunked(4).size) { r ->
            val row = results.chunked(4)[r]
            Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                row.forEachIndexed { c, v -> VideoCard(v, width = 360.dp, progress = store.progressRatio(v.id), focusRequester = if (r == 0 && c == 0) firstResult else null) { nav.play(v, results.toList(), music = music) } }
            }
        }
        if (loading) item { CircularProgressIndicator(Modifier.padding(24.dp)) }
        if (next != null && !loading && results.isNotEmpty()) item {
            TvButton("Load more") {
                val n = next ?: return@TvButton
                loading = true
                scope.launch { runCatching { n() }.onSuccess { p -> results.addAll(p.items.filterIsInstance<Item.V>().map { it.video }.filterNot { it.isShort }); next = p.next }; loading = false }
            }
        }
    }
}

/** One key of the on-screen keyboard. */
@Composable
private fun KeyButton(k: String, focusRequester: FocusRequester?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.size(58.dp).optionalFocus(focusRequester).onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(12.dp)).background(if (focused) Color.White else MaterialTheme.colorScheme.surfaceContainerHigh)
            .remoteClick(onClick),
        contentAlignment = Alignment.Center,
    ) { Text(k.uppercase(), color = if (focused) Color(0xFF111111) else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge) }
}

// ───────── Music ─────────
/** Music mode: songs play audio-only with artwork and lyrics; quick picks, recently played and charts. */
@Composable
fun MusicScreen() {
    val nav = LocalTvNav.current
    val data by store.state.collectAsState()
    var searching by remember { mutableStateOf(false) }
    var trending by remember { mutableStateOf<List<Video>>(emptyList()) }
    var picks by remember { mutableStateOf<List<Video>>(emptyList()) }
    androidx.activity.compose.BackHandler(enabled = searching) { searching = false }
    if (searching) { SearchScreen(music = true); return }
    val seed = data.musicHistory.firstOrNull()
    LaunchedEffect(Unit) { trending = runCatching { YouTube.kiosk("trending_music") }.getOrDefault(emptyList()) }
    LaunchedEffect(seed?.id) { picks = seed?.let { s -> runCatching { YouTube.radio(s.id, 30).filterNot { it.id == s.id } }.getOrDefault(emptyList()) }.orEmpty() }
    val focus = rememberInitialFocus(Unit)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item {
            Row(Modifier.padding(start = 48.dp, top = 32.dp, end = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Music", style = MaterialTheme.typography.headlineMedium)
                    Text("Songs play as audio with lyrics on the big screen", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TvButton("Search songs", Icons.Default.Search, focusRequester = focus) { searching = true }
            }
        }
        if (picks.isNotEmpty()) item { VideoRowSection("Quick picks", picks) { i, _ -> nav.play(picks[i], picks, music = true) } }
        if (data.musicHistory.isNotEmpty()) item { VideoRowSection("Recently played", data.musicHistory.take(30)) { i, _ -> nav.play(data.musicHistory[i], data.musicHistory, music = true) } }
        if (trending.isNotEmpty()) item { VideoRowSection("Trending music", trending.take(40)) { i, _ -> nav.play(trending[i], trending, music = true) } }
        if (trending.isEmpty() && picks.isEmpty()) item { CircularProgressIndicator(Modifier.padding(48.dp)) }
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
private val QUALITIES = listOf(0, 2160, 1440, com.vitube.app.player.DashBuilder.ENHANCED_1080, 1080, 720, 480)
private fun qualitySetting(q: Int) = when {
    q <= 0 -> "Auto"
    q == com.vitube.app.player.DashBuilder.ENHANCED_1080 -> "1080p Enhanced (highest bitrate, never drops)"
    else -> "Up to ${q}p" + if (q >= 2160) " (4K)" else ""
}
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
        item { SettingRow("Phone link", "Play on TV from your phone, and keep your library in sync (code ${PhoneLink.code})", focus) { nav.phoneImport() } }
        item {
            SettingRow("Video quality on Wi-Fi / Ethernet", qualitySetting(data.maxQuality)) {
                val i = QUALITIES.indexOf(data.maxQuality).coerceAtLeast(0)
                store.edit { it.copy(maxQuality = QUALITIES[(i + 1) % QUALITIES.size]) }
            }
        }
        item {
            SettingRow("Video quality on a mobile hotspot", qualitySetting(data.maxQualityMetered) + " · saves data") {
                val i = QUALITIES.indexOf(data.maxQualityMetered).coerceAtLeast(0)
                store.edit { it.copy(maxQualityMetered = QUALITIES[(i + 1) % QUALITIES.size]) }
            }
        }
        item {
            val c = com.vitube.tv.player.TvPlayer.bestCodec
            SettingRow("Video codec", "${c.label} — the best one this TV decodes in hardware" + if (c == com.vitube.app.data.Codec.H264) " (1440p/4K/HDR need VP9 or AV1)" else " · 4K and HDR supported") {}
        }
        item {
            SettingRow("Back button on Home", listOf("Exits the app", "Asks before exiting", "Stays on Home")[data.backOnHome.coerceIn(0, 2)]) {
                store.edit { it.copy(backOnHome = (it.backOnHome + 1) % 3) }
            }
        }
        item { SettingRow("Captions (English)", if (data.captions) "On" else "Off") { com.vitube.tv.player.TvPlayer.setCaptions(!data.captions) } }
        item { SettingRow("SponsorBlock", if (data.sponsorBlock) "Skips sponsor reads and self-promotion" else "Off") { store.edit { it.copy(sponsorBlock = !it.sponsorBlock) } } }
        item { SettingRow("Autoplay next video", if (data.autoplay) "On" else "Off") { store.edit { it.copy(autoplay = !it.autoplay) } } }
        item { SettingRow("Video previews", if (data.previews) "On · selected cards play a muted clip" else "Off") { store.edit { it.copy(previews = !it.previews) } } }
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
            val signals by com.vitube.app.data.Signals.state.collectAsState()
            SettingRow("Reset recommendation feedback", "${signals.blockedChannels.size} blocked channels · ${signals.hiddenVideos.size} not interested") {
                com.vitube.app.data.Signals.reset(); nav.message("Recommendation feedback cleared")
                scope.launch { TvFeed.load(force = true) }
            }
        }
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
    LaunchedEffect(Unit) { PhoneLink.events.collect { last = it } }
    val focus = rememberInitialFocus(Unit)
    Column(Modifier.fillMaxSize().padding(64.dp), verticalArrangement = Arrangement.Center) {
        Text("Phone link", style = MaterialTheme.typography.headlineLarge)
        Text(
            "On your phone open ViTube → Library → Import & export → ViTube TV. It usually finds this TV by itself; if asked, type in:",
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
            "Then use “Play on TV” on any video, and your library stays in sync whenever both apps are open. The phone and the TV must be on the same Wi-Fi.",
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 28.dp),
        )
        last?.let { Text(it, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 20.dp)) }
        TvButton("Done", focusRequester = focus, modifier = Modifier.padding(top = 28.dp)) { nav.back() }
    }
}
