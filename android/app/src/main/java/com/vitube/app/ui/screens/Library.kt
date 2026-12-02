package com.vitube.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ChildCare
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

@kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen() {
    val nav = LocalNav.current
    val lib by app.library.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf<String?>(null) }
    val snackbar = com.vitube.app.ui.LocalSnackbar.current
    val watchHours = lib.progress.values.sumOf { it.positionMs } / 3_600_000

    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    var grid by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE) }
    var pinned by remember { mutableStateOf(prefs.getStringSet("pinnedPlaylists", emptySet()).orEmpty()) }
    fun togglePin(id: String) {
        pinned = if (id in pinned) pinned - id else pinned + id
        prefs.edit().putStringSet("pinnedPlaylists", pinned).apply()
        snackbar(if (id in pinned) "Pinned to the top" else "Unpinned")
    }
    val dls by com.vitube.app.data.Downloads.items.collectAsStateWithLifecycle()
    val done = dls.filter { it.status == "done" }
    val tabs = listOf("History", "Playlists", "Watch later", "Liked", "Downloads")

    Column(Modifier.fillMaxSize()) {
        TopBar("Library")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
            item { ProfileBar() }
            item {
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(Modifier.padding(18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Stat(lib.subscriptions.size.toString(), "Channels")
                        Stat(lib.history.size.toString(), "Watched")
                        Stat("${watchHours}h", "Watch time")
                        Stat((lib.playlists.size + lib.savedPlaylists.size).toString(), "Playlists")
                    }
                }
            }
            // Continue watching: wide cards with progress.
            val cw = continueWatching()
            if (cw.isNotEmpty()) item {
                ShelfSection("Continue watching", "Clear" to { confirmClear = "continue" }) {
                    items(cw, key = { "cw" + it.first.id }) { (v, p) -> ShelfVideoCard(v, emptyList(), null, p, 240.dp) }
                }
            }
            // shortcuts
            item {
                androidx.compose.foundation.lazy.LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { com.vitube.app.ui.components.PillButton(Icons.Default.ManageAccounts, "Subscriptions · ${lib.subscriptions.size}") { nav.go("channels") } }
                    item { com.vitube.app.ui.components.PillButton(Icons.Default.Upload, "Import & export") { nav.go("import") } }
                    item { com.vitube.app.ui.components.PillButton(Icons.Default.Settings, "Settings") { nav.go("settings") } }
                }
            }
            // tabs
            item {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.foundation.lazy.LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(tabs.size) { i -> androidx.compose.material3.FilterChip(tab == i, { tab = i }, { Text(tabs[i]) }, shape = RoundedCornerShape(50)) }
                    }
                    if (tab == 1) IconButton(onClick = { grid = !grid }) {
                        Icon(if (grid) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView, if (grid) "List view" else "Grid view")
                    }
                }
            }
            when (tab) {
                0 -> {
                    if (lib.history.isEmpty()) item { com.vitube.app.ui.components.EmptyState(Icons.Default.History, "No watch history", "Videos you watch appear here.") }
                    items(lib.history.take(30), key = { "h" + it.video.id }) { com.vitube.app.ui.components.VideoRow(it.video) }
                    if (lib.history.isNotEmpty()) item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { nav.go("history") }) { Text("Full history & filters") }
                            TextButton(onClick = { confirmClear = "history" }) { Text("Clear") }
                        }
                    }
                }
                1 -> {
                    item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("Long-press a playlist to pin it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            TextButton(onClick = { creating = true }) { Icon(Icons.Default.Add, null); Text(" New") }
                        }
                    }
                    val mine = lib.playlists.sortedByDescending { it.id in pinned }
                    if (mine.isEmpty() && lib.savedPlaylists.isEmpty()) item {
                        com.vitube.app.ui.components.EmptyState(Icons.AutoMirrored.Filled.PlaylistPlay, "No playlists yet", "Create one, or save playlists from YouTube.") {
                            androidx.compose.material3.Button(onClick = { creating = true }) { Text("New playlist") }
                        }
                    }
                    if (grid) {
                        items(mine.chunked(2), key = { row -> "pg" + row.joinToString { it.id } }) { row ->
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { p ->
                                    val id = p.id
                                    val title = p.title
                                    Column(Modifier.weight(1f).combinedClickable(onClick = { nav.playlist(id) }, onLongClick = { togglePin(id) })) {
                                        androidx.compose.foundation.layout.Box {
                                            com.vitube.app.ui.components.Collage(p.videos, Modifier.fillMaxWidth().aspectRatio(16f / 9f), corner = 16.dp)
                                            if (id in pinned) Icon(Icons.Default.PushPin, "Pinned", Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(6.dp).size(18.dp), tint = androidx.compose.ui.graphics.Color.White)
                                        }
                                        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                                        Text("${p.videos.size} videos${if (p.music) " · music" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (row.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(mine, key = { "pl" + it.id }) { p ->
                            Row(
                                Modifier.fillMaxWidth().combinedClickable(onClick = { nav.playlist(p.id) }, onLongClick = { togglePin(p.id) }).padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            ) {
                                com.vitube.app.ui.components.Collage(p.videos, Modifier.size(width = 112.dp, height = 63.dp), corner = 12.dp)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                    Text("Private · ${p.videos.size} videos", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (p.id in pinned) Icon(Icons.Default.PushPin, "Pinned", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    if (lib.savedPlaylists.isNotEmpty()) item { SectionHeader("Saved from YouTube") }
                    items(lib.savedPlaylists, key = { "s" + it.id }) { PlaylistRow(it) }
                }
                2 -> {
                    item { TabHeader("${lib.watchLater.size} videos", "Play all") { nav.playlist("WL") } }
                    if (lib.watchLater.isEmpty()) item { com.vitube.app.ui.components.EmptyState(Icons.Default.WatchLater, "Nothing saved for later", "Use ⋮ → Save to Watch later on any video.") }
                    items(lib.watchLater, key = { "wl" + it.id }) { com.vitube.app.ui.components.VideoRow(it, lib.watchLater, "Watch later") }
                }
                3 -> {
                    item { TabHeader("${lib.liked.size} videos", "Play all") { nav.playlist("LL") } }
                    if (lib.liked.isEmpty()) item { com.vitube.app.ui.components.EmptyState(Icons.Default.ThumbUp, "No liked videos", "Videos you like appear here.") }
                    items(lib.liked, key = { "lk" + it.id }) { com.vitube.app.ui.components.VideoRow(it, lib.liked, "Liked videos") }
                }
                else -> {
                    item { TabHeader("${done.size} saved for offline", "Manage") { nav.go("downloads") } }
                    if (done.isEmpty()) item { com.vitube.app.ui.components.EmptyState(Icons.Default.Download, "No downloads", "Download videos from the watch screen to play them offline.") }
                    items(done, key = { "dl" + it.key }) { d ->
                        com.vitube.app.ui.components.VideoRow(d.video, onClick = { com.vitube.app.player.PlayerManager.playOffline(d); nav.watch() })
                    }
                }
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
private fun TabHeader(text: String, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(action) }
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
    fun switched() { com.vitube.app.data.Discover.invalidate(); com.vitube.app.data.KidsGuard.check() }
    // Leaving or changing a kids profile needs its PIN.
    var pinFor by remember { mutableStateOf<(() -> Unit)?>(null) }
    var kidsCreate by remember { mutableStateOf(false) }
    var kidsSettings by remember { mutableStateOf(false) }
    fun guarded(action: () -> Unit) { if (current?.kids == true) pinFor = action else action() }

    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        com.vitube.app.ui.components.Avatar(null, current?.name ?: "Me", 40.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(current?.name ?: "Me", style = MaterialTheme.typography.titleMedium)
            Text(
                if (current?.kids == true) "Kids profile · " + (if (current.dailyLimitMin > 0) "${com.vitube.app.data.KidsGuard.usedSeconds(current.id) / 60} of ${current.dailyLimitMin} min today" else "no time limit")
                else "Taste profile · own history & recommendations",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        androidx.compose.foundation.layout.Box {
            TextButton(onClick = { menu = true }) { Text("Switch") }
            androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                lib.profiles.forEach { p ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(p.name) },
                        leadingIcon = { if (p.id == lib.activeProfile) Icon(Icons.Default.Check, null) },
                        onClick = { menu = false; if (p.id != lib.activeProfile) guarded { app.library.switchProfile(p.id); switched(); snackbar("Switched to ${p.name}") } },
                    )
                }
                androidx.compose.material3.HorizontalDivider()
                androidx.compose.material3.DropdownMenuItem(text = { Text("New profile…") }, leadingIcon = { Icon(Icons.Default.Add, null) }, onClick = { menu = false; guarded { naming = "new" } })
                androidx.compose.material3.DropdownMenuItem(text = { Text("New kids profile…") }, leadingIcon = { Icon(Icons.Default.ChildCare, null) }, onClick = { menu = false; guarded { kidsCreate = true } })
                if (current?.kids == true) androidx.compose.material3.DropdownMenuItem(text = { Text("Kids settings") }, leadingIcon = { Icon(Icons.Default.Lock, null) }, onClick = { menu = false; guarded { kidsSettings = true } })
                androidx.compose.material3.DropdownMenuItem(text = { Text("Rename “${current?.name}”") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { menu = false; guarded { naming = lib.activeProfile } })
                if (lib.activeProfile != "default") {
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Delete “${current?.name}”") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = { menu = false; guarded { confirmDelete = true } })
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
    pinFor?.let { action -> PinDialog("Enter the kids profile PIN", onDismiss = { pinFor = null }) { pin -> if (com.vitube.app.data.KidsGuard.pinOk(pin)) { pinFor = null; action() } else snackbar("Wrong PIN") } }
    if (kidsCreate) KidsCreateDialog(onDismiss = { kidsCreate = false }) { name, pin, limit ->
        kidsCreate = false
        app.library.createKidsProfile(name, pin, limit); switched(); snackbar("Kids profile ready")
    }
    if (kidsSettings && current != null) KidsSettingsDialog(current) { kidsSettings = false }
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


/** Asks for a 4-digit PIN. */
@Composable
fun PinDialog(title: String, onDismiss: () -> Unit, onPin: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                pin, { pin = it.filter(Char::isDigit).take(6) }, singleLine = true, placeholder = { Text("PIN") },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            )
        },
        confirmButton = { TextButton(onClick = { onPin(pin) }, enabled = pin.length >= 4) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private val LIMITS = listOf(0 to "No limit", 30 to "30 min", 60 to "1 hour", 90 to "1½ hours", 120 to "2 hours")

@Composable
private fun KidsCreateDialog(onDismiss: () -> Unit, onCreate: (String, String, Int) -> Unit) {
    var name by remember { mutableStateOf("Kids") }
    var pin by remember { mutableStateOf("") }
    var limit by remember { mutableStateOf(60) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New kids profile") },
        text = {
            Column {
                Text(
                    "A separate profile with its own history, a daily time limit, channels you block for it, and no comments or Shorts. Leaving it or changing it needs the PIN.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 10.dp),
                )
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") })
                OutlinedTextField(
                    pin, { pin = it.filter(Char::isDigit).take(6) }, singleLine = true, label = { Text("Parent PIN (4–6 digits)") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text("Daily limit", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(LIMITS) { (m, label) -> androidx.compose.material3.FilterChip(limit == m, { limit = m }, { Text(label) }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name.trim(), pin, limit) }, enabled = pin.length >= 4) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun KidsSettingsDialog(p: com.vitube.app.data.Profile, onDismiss: () -> Unit) {
    val lib by app.library.state.collectAsStateWithLifecycle()
    val cur = lib.profiles.firstOrNull { it.id == p.id } ?: p
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kids settings · ${cur.name}") },
        text = {
            Column {
                Text("Daily limit", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 4.dp))
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(LIMITS) { (m, label) -> androidx.compose.material3.FilterChip(cur.dailyLimitMin == m, { app.library.updateProfile(cur.id) { it.copy(dailyLimitMin = m) }; com.vitube.app.data.KidsGuard.check() }, { Text(label) }) }
                }
                Text(
                    "Watched today: ${com.vitube.app.data.KidsGuard.usedSeconds(cur.id) / 60} min", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Hide Shorts", modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(cur.hideShorts, { v -> app.library.updateProfile(cur.id) { it.copy(hideShorts = v) } })
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Blocked channels: ${cur.blocked.size}", modifier = Modifier.weight(1f))
                    if (cur.blocked.isNotEmpty()) TextButton(onClick = { app.library.updateProfile(cur.id) { it.copy(blocked = emptySet()) } }) { Text("Unblock all") }
                }
                Text("Block a channel with ⋮ → Block on any of its videos.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { com.vitube.app.data.KidsGuard.unlockToday(cur.id) }, modifier = Modifier.padding(top = 4.dp)) { Text("No limit for the rest of today") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
