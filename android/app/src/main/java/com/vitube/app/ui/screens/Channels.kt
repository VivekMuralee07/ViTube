package com.vitube.app.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.LocalSnackbar
import com.vitube.app.ui.components.Avatar
import com.vitube.app.ui.components.EmptyState

private val app get() = ViTubeApp.instance

@Composable
fun ChannelsScreen() {
    val nav = LocalNav.current
    val snackbar = LocalSnackbar.current
    val lib by app.library.state.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val subs = lib.subscriptions.sortedBy { it.name.ifBlank { it.id }.lowercase() }
        .filter { query.isBlank() || it.name.contains(query, true) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Subscriptions (${lib.subscriptions.size})", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            IconButton(onClick = { nav.go("import") }) { Icon(Icons.Default.Upload, "Import / export") }
        }
        OutlinedTextField(
            query, { query = it }, placeholder = { Text("Filter channels") }, singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) },
            shape = RoundedCornerShape(50), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (lib.subscriptions.isEmpty()) {
            EmptyState(Icons.Outlined.Subscriptions, "No subscriptions") { Button(onClick = { nav.go("import") }) { Text("Import subscriptions") } }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(subs, key = { it.id }) { ch ->
                Row(Modifier.fillMaxWidth().clickable { nav.channel(ch.id) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(ch.avatar, ch.name.ifBlank { "?" }, 48.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(ch.name.ifBlank { "Loading name…" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (ch.addedAt > 0) Text("Added ${com.vitube.app.ui.components.Fmt.date(ch.addedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    com.vitube.app.ui.components.BellButton(ch.id, ch.name)
                    FilledTonalButton(onClick = {
                        app.library.unsubscribe(ch.id)
                        snackbar("Unsubscribed from ${ch.name}")
                    }) { Text("Unsubscribe") }
                }
            }
        }
    }
}
