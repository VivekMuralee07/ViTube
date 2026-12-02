package com.vitube.app.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Feed
import com.vitube.app.data.Video
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.VideoRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** New uploads from your subscriptions (last 7 days), with an unread count on the bell. */
object Inbox {
    private val prefs by lazy { ViTubeApp.instance.getSharedPreferences("inbox", Context.MODE_PRIVATE) }
    private val _seenAt by lazy {
        // First run: start counting from now, so the whole week isn't flagged as new.
        val saved = prefs.getLong("seenAt", 0L)
        MutableStateFlow(if (saved > 0) saved else System.currentTimeMillis().also { prefs.edit().putLong("seenAt", it).apply() })
    }
    val seenAt: StateFlow<Long> get() = _seenAt

    fun markSeen() {
        val now = System.currentTimeMillis()
        prefs.edit().putLong("seenAt", now).apply()
        _seenAt.value = now
    }

    fun recent(feed: List<Video>?): List<Video> {
        val blocked = ViTubeApp.instance.settings.value.blockedChannels
        return feed.orEmpty()
            .filter { !it.isShort && Feed.isRecent(it, 24 * 7) && it.channelId !in blocked }
            .sortedByDescending { it.uploadedAt ?: 0 }
    }
}

/** Bell for the top bar: opens Notifications and shows how many uploads are new. */
@Composable
fun InboxBell() {
    val nav = LocalNav.current
    val feed by Feed.items.collectAsStateWithLifecycle()
    val seen by Inbox.seenAt.collectAsStateWithLifecycle()
    val lib by ViTubeApp.instance.library.state.collectAsStateWithLifecycle()
    LaunchedEffect(lib.subscriptions.size) { if (lib.subscriptions.isNotEmpty()) Feed.load(lib.subscriptions) }
    // First run: don't flag the whole week as unread.
    val unread = if (seen == 0L) 0 else Inbox.recent(feed).count { (it.uploadedAt ?: 0) > seen }
    IconButton(onClick = { nav.go("notifications") }) {
        BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 99) "99+" else "$unread") } }) {
            Icon(if (unread > 0) Icons.Outlined.Notifications else Icons.Outlined.NotificationsNone, "Notifications")
        }
    }
}

@Composable
fun NotificationsScreen() {
    val nav = LocalNav.current
    val feed by Feed.items.collectAsStateWithLifecycle()
    val progress by Feed.progress.collectAsStateWithLifecycle()
    val lib by ViTubeApp.instance.library.state.collectAsStateWithLifecycle()
    val seenBefore = remember { Inbox.seenAt.value }
    LaunchedEffect(lib.subscriptions.size) { if (lib.subscriptions.isNotEmpty()) Feed.load(lib.subscriptions) }
    DisposableEffect(Unit) { onDispose { Inbox.markSeen() } }
    val list = Inbox.recent(feed)

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Notifications", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = { nav.go("channels") }) { Text("Manage bells") }
        }
        if (progress < 1f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        when {
            lib.subscriptions.isEmpty() -> EmptyState(Icons.Outlined.NotificationsNone, "No subscriptions yet", "Subscribe to channels, or import your YouTube subscriptions, to see their new videos here.")
            feed == null -> {}
            list.isEmpty() -> EmptyState(Icons.Outlined.NotificationsNone, "Nothing new this week", "New uploads from your subscriptions appear here.")
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                val fresh = list.filter { seenBefore != 0L && (it.uploadedAt ?: 0) > seenBefore }
                val older = list - fresh.toSet()
                if (fresh.isNotEmpty()) {
                    item { Text("New", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp, 8.dp)) }
                    items(fresh, key = { "n" + it.id }) { v -> VideoRow(v, fresh, "Notifications", highlighted = true) }
                }
                item { Text(if (fresh.isEmpty()) "This week" else "Earlier", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp, 8.dp)) }
                items(older, key = { "o" + it.id }) { v -> VideoRow(v, older, "Notifications") }
            }
        }
    }
}
