package com.vitube.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.vitube.app.data.Video
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Item
import com.vitube.app.data.Paged
import com.vitube.app.data.SearchFilter
import com.vitube.app.data.YouTube
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.components.ErrorState
import com.vitube.app.ui.components.ItemView
import com.vitube.app.ui.components.LoadMoreEffect
import com.vitube.app.ui.components.Loading
import com.vitube.app.ui.components.rememberFilter
import com.vitube.app.ui.openLink
import kotlinx.coroutines.delay

private val app get() = ViTubeApp.instance

@Composable
fun SearchScreen(initial: String) {
    val nav = LocalNav.current
    val lib by app.library.state.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf(initial) }
    var query by rememberSaveable { mutableStateOf(initial) }
    var typing by remember { mutableStateOf(initial.isBlank()) }
    var filterType by rememberSaveable { mutableStateOf(SearchFilter.ALL) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val results = remember { mutableStateListOf<Item>() }
    var next by remember { mutableStateOf<(suspend () -> Paged<Item>)?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var correction by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val filter = rememberFilter()
    // Extra filters applied to the results: Shorts, upload date and length.
    var shortsOnly by rememberSaveable { mutableStateOf(false) }
    var dateFilter by rememberSaveable { mutableStateOf(0) } // any, today, week, month, year
    var lengthFilter by rememberSaveable { mutableStateOf(0) } // any, under 4 min, 4–20 min, over 20 min
    var trending by remember { mutableStateOf<List<Video>>(emptyList()) }
    LaunchedEffect(Unit) { trending = runCatching { YouTube.kiosk(YouTube.kiosks.first().first) }.getOrDefault(emptyList()).take(8) }

    fun submit(q: String) {
        val t = q.trim()
        if (t.isEmpty()) return
        if (t.contains("youtube.com/") || t.contains("youtu.be/")) { openLink(t, nav); return }
        text = t
        query = t
        typing = false
        keyboard?.hide()
        app.library.addSearch(t, settings.pauseSearchHistory)
    }

    LaunchedEffect(Unit) { if (initial.isBlank()) focus.requestFocus() }
    LaunchedEffect(text, typing) {
        if (!typing || text.isBlank()) { suggestions = emptyList(); return@LaunchedEffect }
        delay(150)
        suggestions = YouTube.suggestions(text)
    }
    LaunchedEffect(query, filterType, reload) {
        if (query.isBlank()) return@LaunchedEffect
        results.clear(); next = null; error = null; correction = null; loading = true
        try {
            val (page, corr) = YouTube.search(query, filterType)
            results.addAll(page.items)
            next = page.next
            correction = corr
        } catch (e: Exception) {
            error = e.message ?: "Search failed"
        }
        loading = false
    }
    LoadMoreEffect(listState, next != null && !typing) {
        val page = next?.invoke() ?: return@LoadMoreEffect
        results.addAll(page.items)
        next = page.next
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            TextField(
                value = text,
                onValueChange = { text = it; typing = true },
                placeholder = { Text("Search or paste a YouTube link") },
                singleLine = true,
                shape = RoundedCornerShape(50),
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                trailingIcon = { if (text.isNotEmpty()) IconButton(onClick = { text = ""; typing = true; focus.requestFocus() }) { Icon(Icons.Default.Close, "Clear") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(text) }),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
        }
        if (typing && text.isBlank()) {
            // Empty search box: recent searches as chips, topics and what's trending.
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (lib.searchHistory.isNotEmpty()) {
                    item { Text("Recent", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 6.dp)) }
                    item {
                        @kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                        androidx.compose.foundation.layout.FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            lib.searchHistory.take(12).forEach { q ->
                                androidx.compose.material3.InputChip(
                                    selected = false, onClick = { submit(q) }, label = { Text(q, maxLines = 1) },
                                    trailingIcon = { Icon(Icons.Default.Close, "Remove", Modifier.size(16.dp).clickable { app.library.removeSearch(q) }) },
                                    shape = RoundedCornerShape(50),
                                )
                            }
                        }
                    }
                }
                item { Text("Explore", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp)) }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("Music", "Gaming", "News", "Sports", "Movies", "Learning", "Tech", "Comedy", "Cooking", "Travel")) { t ->
                            androidx.compose.material3.AssistChip(onClick = { submit(t) }, label = { Text(t) }, shape = RoundedCornerShape(50))
                        }
                    }
                }
                if (trending.isNotEmpty()) {
                    item { Text("Trending now", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp)) }
                    items(trending, key = { "t" + it.id }) { com.vitube.app.ui.components.VideoRow(it, trending, "Trending") }
                }
            }
            return@Column
        }
        if (typing) {
            val hist = lib.searchHistory.filter { text.isBlank() || it.startsWith(text, true) }.take(if (text.isBlank()) 15 else 4)
            LazyColumn(Modifier.fillMaxSize()) {
                items(hist, key = { "h$it" }) { s -> SuggestionRow(s, true, { submit(s) }, { text = s }, onRemove = { app.library.removeSearch(s) }) }
                items(suggestions.filterNot { it in hist }, key = { "s$it" }) { s -> SuggestionRow(s, false, { submit(s) }, { text = s }) }
            }
            return@Column
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SearchFilter.entries) { f -> FilterChip(filterType == f && !shortsOnly, { filterType = f; shortsOnly = false }, { Text(f.label) }, shape = RoundedCornerShape(50)) }
            item { FilterChip(shortsOnly, { shortsOnly = !shortsOnly; if (shortsOnly) filterType = SearchFilter.VIDEOS }, { Text("Shorts") }, shape = RoundedCornerShape(50)) }
            item { DropChip("Upload date", listOf("Any time", "Today", "This week", "This month", "This year"), dateFilter) { dateFilter = it } }
            item { DropChip("Length", listOf("Any length", "Under 4 min", "4–20 min", "Over 20 min"), lengthFilter) { lengthFilter = it } }
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
            correction?.let { c -> item { Text("Did you mean: $c", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp).clickable { submit(c) }) } }
            if (loading) item { Loading() }
            error?.let { e -> item { ErrorState(e) { reload++ } } }
            val now = System.currentTimeMillis()
            val since = when (dateFilter) { 1 -> now - 86_400_000L; 2 -> now - 7 * 86_400_000L; 3 -> now - 31 * 86_400_000L; 4 -> now - 366 * 86_400_000L; else -> 0L }
            val shown = filter(results).filter { item ->
                val v = (item as? Item.V)?.video ?: return@filter !shortsOnly && dateFilter == 0 && lengthFilter == 0
                (!shortsOnly || v.isShort) &&
                    (dateFilter == 0 || (v.uploadedAt ?: 0L) >= since) &&
                    when (lengthFilter) { 1 -> v.duration in 1..239; 2 -> v.duration in 240..1200; 3 -> v.duration > 1200; else -> true }
            }
            if (!loading && results.isNotEmpty() && shown.isEmpty()) item { com.vitube.app.ui.components.EmptyState(Icons.Default.Search, "No results match these filters") }
            items(shown) { item ->
                if (item is Item.C) ChannelCard(item.channel) else ItemView(item, layout = "row")
            }
            if (next != null && !loading) item { Loading() }
        }
    }
}

/** Filter chip that opens a small menu of options. */
@Composable
private fun DropChip(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected != 0, { open = true }, { Text(if (selected == 0) label else options[selected]) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp)) }, shape = RoundedCornerShape(50),
        )
        androidx.compose.material3.DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, o -> androidx.compose.material3.DropdownMenuItem(text = { Text(o) }, onClick = { onSelect(i); open = false }) }
        }
    }
}

/** Channel result as a large card with a Subscribe button. */
@Composable
private fun ChannelCard(c: com.vitube.app.data.Channel) {
    val nav = LocalNav.current
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clickable { nav.channel(c.id) },
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            com.vitube.app.ui.components.Avatar(c.avatar, c.name, 64.dp)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(c.handle, if (c.subscribers >= 0) "${com.vitube.app.ui.components.Fmt.count(c.subscribers)} subscribers" else null).joinToString(" · ").ifBlank { "Channel" },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
            com.vitube.app.ui.components.SubscribeButton(c, small = true)
        }
    }
}

@Composable
private fun SuggestionRow(s: String, history: Boolean, onClick: () -> Unit, onFill: () -> Unit, onRemove: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 4.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (history) Icons.Default.History else Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(s, modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Default.Close, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        IconButton(onClick = onFill) { Icon(Icons.Default.NorthWest, "Use", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
