package com.vitube.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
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
        is Updater.State.Available -> {
            val skipped = ViTubeApp.instance.settings.value.skippedUpdate
            if (updater.manual || s.update.versionCode != skipped) AlertDialog(
                onDismissRequest = close,
                title = { Text("ViTube ${s.update.versionName} is out", style = MaterialTheme.typography.headlineSmall) },
                text = {
                    Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                        Text("You have ${updater.currentVersion}. Download it and install it over this one; your library stays.")
                        if (s.update.notes.isNotBlank()) {
                            Text("What's new", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
                            ReleaseNotes(s.update.notes)
                        }
                        if (s.update.size > 0) {
                            Text(
                                "Download size: %.1f MB".format(s.update.size / 1_048_576.0),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                    }
                },
                confirmButton = {
                    Row {
                        TextButton(onClick = {
                            ViTubeApp.instance.settings.update { it.copy(skippedUpdate = s.update.versionCode) }
                            close()
                        }) { Text("Skip this version") }
                        TextButton(onClick = close) { Text("Later") }
                        TextButton(onClick = { scope.launch { updater.download(s.update) } }) { Text("Update now") }
                    }
                },
            )
        }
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

/** Renders the release notes: "- " / "• " lines become bullets, **text** becomes bold. */
@Composable
private fun ReleaseNotes(notes: String) {
    // Join wrapped continuation lines ("  more text") onto the line they belong to.
    val lines = mutableListOf<String>()
    notes.lines().forEach { raw ->
        if (raw.isBlank()) return@forEach
        if (raw.startsWith("  ") && lines.isNotEmpty() && !raw.trimStart().startsWith("- ")) lines[lines.lastIndex] = lines.last() + " " + raw.trim()
        else lines += raw.trim()
    }
    Column {
        lines.forEach { line ->
            val bullet = line.startsWith("- ") || line.startsWith("• ") || line.startsWith("* ")
            val body = if (bullet) line.drop(2) else line
            val text = buildAnnotatedString {
                if (bullet) append("•  ")
                var bold = false
                body.split("**").forEachIndexed { i, part ->
                    if (i > 0) bold = !bold
                    if (bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
                }
            }
            Text(
                text, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = if (bullet) 8.dp else 0.dp, top = 4.dp),
            )
        }
    }
}
