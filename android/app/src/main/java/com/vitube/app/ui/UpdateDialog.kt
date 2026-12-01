package com.vitube.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Updater
import kotlinx.coroutines.launch

/** Shows update availability, download progress and the install step. */
@Composable
fun UpdateDialog() {
    val updater = ViTubeApp.instance.updater
    val state by updater.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val close = { updater.manual = false; updater.dismiss() }
    when (val s = state) {
        is Updater.State.Available -> AlertDialog(
            onDismissRequest = close,
            icon = { Icon(Icons.Default.SystemUpdate, null) },
            title = { Text("Update available") },
            text = {
                Column {
                    Text("ViTube ${s.update.versionName} is ready (you have ${updater.currentVersion}).")
                    if (s.update.size > 0) Text("Download size: %.1f MB".format(s.update.size / 1_048_576.0), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    if (s.update.notes.isNotBlank()) {
                        Text(
                            s.update.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp).heightIn(max = 160.dp).verticalScroll(rememberScrollState()),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { scope.launch { updater.download(s.update) } }) { Text("Download & install") } },
            dismissButton = { TextButton(onClick = close) { Text("Later") } },
        )
        is Updater.State.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Downloading ${s.update.versionName}") },
            text = {
                Column {
                    LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                    Text("${(s.progress * 100).toInt()}%", modifier = Modifier.padding(top = 8.dp))
                    Text("You can keep using the app; the download continues in the background.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = close) { Text("Hide") } },
        )
        is Updater.State.ReadyToInstall -> AlertDialog(
            onDismissRequest = close,
            icon = { Icon(Icons.Default.SystemUpdate, null) },
            title = { Text("Ready to install") },
            text = { Text("Tap Install. If Android asks, allow ViTube to install apps, then come back and tap Install again. Your library is kept.") },
            confirmButton = { TextButton(onClick = { updater.install(s.file) }) { Text("Install") } },
            dismissButton = { TextButton(onClick = close) { Text("Later") } },
        )
        is Updater.State.UpToDate -> if (updater.manual) AlertDialog(
            onDismissRequest = close,
            title = { Text("You're up to date") },
            text = { Text("ViTube ${updater.currentVersion} is the latest version.") },
            confirmButton = { TextButton(onClick = close) { Text("OK") } },
        )
        is Updater.State.Failed -> if (updater.manual) AlertDialog(
            onDismissRequest = close,
            title = { Text("Update check failed") },
            text = { Text(s.message) },
            confirmButton = { TextButton(onClick = close) { Text("OK") } },
        )
        else -> {}
    }
}
