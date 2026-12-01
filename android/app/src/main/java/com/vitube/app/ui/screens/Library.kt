package com.vitube.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.data.PlaylistRef
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.components.PlaylistRow
import com.vitube.app.ui.components.SectionHeader
import com.vitube.app.ui.components.VideoShelf

private val app get() = ViTubeApp.instance

@Composable
fun LibraryScreen() {
    val nav = LocalNav.current
    val lib by app.library.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf<String?>(null) }
    val snackbar = com.vitube.app.ui.LocalSnackbar.current
    val watchHours = lib.progress.values.sumOf { it.positionMs } / 3_600_000

    Column(Modifier.fillMaxSize()) {
        TopBar("Library")
        LazyColumn(Modifier.fillMaxSize()) {
            item { ProfileBar() }
            item {
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Stat(lib.subscriptions.size.toString(), "Channels")
                        Stat(lib.history.size.toString(), "Watched")
                        Stat("${watchHours}h", "Watch time")
                        Stat((lib.playlists.size + lib.savedPlaylists.size).toString(), "Playlists")
                    }
                }
            }
            // Videos started but not finished, newest first.
            val continueWatching = lib.history.map { it.video }.filter { v ->
                lib.progress[v.id]?.let { p -> p.durationMs > 60_000 && p.positionMs > p.durationMs * 0.03 && p.positionMs < p.durationMs * 0.92 } == true
            }.take(20)
            if (continueWatching.isNotEmpty()) item {
                VideoShelf("Continue watching", continueWatching, itemWidth = 150.dp, actionLabel = "Clear", onAction = { confirmClear = "continue" })
            }
            if (lib.history.isNotEmpty()) item {
                VideoShelf("History", lib.history.map { it.video }.take(15), onMore = { nav.go("history") }, itemWidth = 150.dp, actionLabel = "Clear", onAction = { confirmClear = "history" })
            }
            item { Entry(Icons.Default.History, "History", "${lib.history.size} videos") { nav.go("history") } }
            item {
                val dls by com.vitube.app.data.Downloads.items.collectAsStateWithLifecycle()
                Entry(Icons.Default.Download, "Downloads", "${dls.count { it.status == "done" }} saved for offline") { nav.go("downloads") }
            }
            item { Entry(Icons.Default.WatchLater, "Watch later", "${lib.watchLater.size} videos") { nav.playlist("WL") } }
            item { Entry(Icons.Default.ThumbUp, "Liked videos", "${lib.liked.size} videos") { nav.playlist("LL") } }
            item { Entry(Icons.Default.ManageAccounts, "Subscriptions", "${lib.subscriptions.size} channels") { nav.go("channels") } }
            item { Entry(Icons.Default.Upload, "Import & export", "YouTube Takeout, NewPipe, FreeTube, Invidious, OPML") { nav.go("import") } }
            item { Entry(Icons.Default.Settings, "Settings", "Appearance, playback, SponsorBlock, privacy") { nav.go("settings") } }
            item {
                Row {
                    Column(Modifier.weight(1f)) { SectionHeader("Playlists") }
                    IconButton(onClick = { creating = true }, modifier = Modifier.padding(top = 8.dp, end = 8.dp)) { Icon(Icons.Default.Add, "New playlist") }
                }
            }
            items(lib.playlists, key = { it.id }) { p ->
                PlaylistRow(PlaylistRef(p.id, p.title, p.videos.firstOrNull()?.thumb, "Private", p.videos.size.toLong()))
            }
            items(lib.savedPlaylists, key = { "s" + it.id }) { PlaylistRow(it) }
            if (lib.playlists.isEmpty() && lib.savedPlaylists.isEmpty()) item {
                Entry(Icons.AutoMirrored.Filled.PlaylistPlay, "No playlists yet", "Tap + to create one, or save playlists from YouTube") { creating = true }
            }
        }
    }
    confirmClear?.let { what ->
        AlertDialog(
            onDismissRequest = { confirmClear = null },
            title = { Text(if (what == "history") "Clear watch history?" else "Clear Continue watching?") },
            text = {
                Text(
                    if (what == "history") "All watched videos and resume positions are removed. This cannot be undone."
                    else "Resume positions of unfinished videos are forgotten. Your watch history is kept.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (what == "history") app.library.clearHistory() else app.library.clearContinueWatching()
                    snackbar(if (what == "history") "Watch history cleared" else "Continue watching cleared")
                    confirmClear = null
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = null }) { Text("Cancel") } },
        )
    }
    if (creating) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("New playlist") },
            text = { OutlinedTextField(name, { name = it }, placeholder = { Text("Name") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { creating = false; val p = app.library.createPlaylist(name.trim()); nav.playlist(p.id) }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Entry(icon: ImageVector, title: String, subtitle: String? = null, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (subtitle != null) { { Text(subtitle) } } else null,
        leadingContent = { Icon(icon, null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** Taste profiles: switch, add, rename or delete. Each keeps its own history and recommendations. */
@Composable
private fun ProfileBar() {
    val lib by app.library.state.collectAsStateWithLifecycle()
    val snackbar = com.vitube.app.ui.LocalSnackbar.current
    var menu by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<String?>(null) } // "new" or a profile id to rename
    var confirmDelete by remember { mutableStateOf(false) }
    val current = lib.profiles.firstOrNull { it.id == lib.activeProfile }
    fun switched() { com.vitube.app.data.Discover.invalidate() }

    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        com.vitube.app.ui.components.Avatar(null, current?.name ?: "Me", 40.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(current?.name ?: "Me", style = MaterialTheme.typography.titleMedium)
            Text("Taste profile · own history & recommendations", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.foundation.layout.Box {
            TextButton(onClick = { menu = true }) { Text("Switch") }
            androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                lib.profiles.forEach { p ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(p.name) },
                        leadingIcon = { if (p.id == lib.activeProfile) Icon(Icons.Default.Check, null) },
                        onClick = { menu = false; app.library.switchProfile(p.id); switched(); snackbar("Switched to ${p.name}") },
                    )
                }
                androidx.compose.material3.HorizontalDivider()
                androidx.compose.material3.DropdownMenuItem(text = { Text("New profile…") }, leadingIcon = { Icon(Icons.Default.Add, null) }, onClick = { menu = false; naming = "new" })
                androidx.compose.material3.DropdownMenuItem(text = { Text("Rename “${current?.name}”") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { menu = false; naming = lib.activeProfile })
                if (lib.activeProfile != "default") {
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Delete “${current?.name}”") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
    }
    naming?.let { target ->
        var name by remember(target) { mutableStateOf(if (target == "new") "" else current?.name.orEmpty()) }
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text(if (target == "new") "New taste profile" else "Rename profile") },
            text = {
                Column {
                    if (target == "new") Text("A fresh profile starts with an empty history, so Home recommendations and Discover start over. Subscriptions and playlists are shared.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                    OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("e.g. Music, Kids, Study") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (target == "new") { app.library.createProfile(name.trim()); switched(); snackbar("Profile created") } else app.library.renameProfile(target, name.trim())
                    naming = null
                }) { Text(if (target == "new") "Create" else "Save") }
            },
            dismissButton = { TextButton(onClick = { naming = null }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete “${current?.name}”?") },
            text = { Text("Its history and resume positions are deleted. Subscriptions and playlists are kept.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; app.library.deleteProfile(lib.activeProfile); switched() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}
