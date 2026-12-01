package com.vitube.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.LocalSnackbar
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.Fmt
import com.vitube.app.ui.components.MenuAction
import com.vitube.app.ui.components.VideoRow

private val app get() = ViTubeApp.instance

@Composable
fun HistoryScreen() {
    val nav = LocalNav.current
    val snackbar = LocalSnackbar.current
    val lib by app.library.state.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val entries = lib.history.filter { query.isBlank() || it.video.title.contains(query, true) || it.video.channelName.contains(query, true) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Watch history", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = { confirm = true }) { Icon(Icons.Default.DeleteSweep, "Clear history") }
        }
        OutlinedTextField(
            query, { query = it }, placeholder = { Text("Search history") }, singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) },
            shape = RoundedCornerShape(50), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Pause watch history", modifier = Modifier.weight(1f))
            Switch(settings.pauseHistory, { on -> app.settings.update { it.copy(pauseHistory = on) } })
        }
        if (entries.isEmpty()) {
            EmptyState(Icons.Default.History, if (query.isBlank()) "No watch history" else "No matches", "Videos you watch appear here. History never leaves this phone.")
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            var lastDay = ""
            entries.take(1000).forEach { e ->
                val day = Fmt.dayLabel(e.watchedAt)
                if (day != lastDay) {
                    lastDay = day
                    item(key = "d$day") { Text(day, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp)) }
                }
                item(key = e.video.id) {
                    VideoRow(e.video, extraMenu = listOf(MenuAction("Remove from history", Icons.Default.Delete) { app.library.removeHistory(e.video.id); snackbar("Removed") }))
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Clear all watch history?") },
            text = { Text("Resume positions are cleared too. This cannot be undone.") },
            confirmButton = { TextButton(onClick = { confirm = false; app.library.clearHistory(); snackbar("History cleared") }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}
