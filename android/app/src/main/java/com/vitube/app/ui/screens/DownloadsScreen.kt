package com.vitube.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.data.DownloadChoice
import com.vitube.app.data.DownloadItem
import com.vitube.app.data.Downloads
import com.vitube.app.player.PlayerManager
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.LocalSnackbar
import com.vitube.app.ui.components.EmptyState
import com.vitube.app.ui.components.Thumbnail

private val app get() = ViTubeApp.instance

@Composable
fun DownloadsScreen() {
    val nav = LocalNav.current
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val items by Downloads.items.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()

    // Pick any folder, including one on an SD card (Storage Access Framework).
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            app.settings.update { it.copy(downloadFolder = uri.toString()) }
            snackbar("New downloads go to the chosen folder")
        }
    }
    val folderName = settings.downloadFolder.takeIf { it.isNotBlank() }?.let { f ->
        runCatching { DocumentFile.fromTreeUri(context, Uri.parse(f))?.name }.getOrNull() ?: "Chosen folder"
    } ?: "Download/ViTube (phone storage)"

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Downloads", style = MaterialTheme.typography.headlineSmall)
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Folder, null)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Saving to", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(folderName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (settings.downloadFolder.isNotBlank()) TextButton(onClick = { app.settings.update { it.copy(downloadFolder = "") } }) { Text("Default") }
                TextButton(onClick = { pickFolder.launch(null) }) { Text("Change") }
            }
        }
        if (items.isEmpty()) {
            EmptyState(Icons.Outlined.DownloadForOffline, "No downloads yet", "Use Download under any video to save it for offline viewing. Videos are saved up to 1080p, or as audio only.")
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(items, key = { it.key }) { d -> DownloadRow(d) }
        }
    }
}

@Composable
private fun DownloadRow(d: DownloadItem) {
    val nav = LocalNav.current
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable(enabled = d.status == "done") { PlayerManager.playOffline(d); nav.watch() }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(d.video, Modifier.width(140.dp), corner = 10.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(d.video.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val status = when (d.status) {
                "done" -> "${d.label} · %.1f MB".format(d.size / 1_048_576.0)
                "downloading" -> "${d.label} · ${(d.progress * 100).toInt()}%"
                "merging" -> "${d.label} · finishing…"
                "failed" -> "Failed: ${d.error ?: "unknown error"}"
                else -> "${d.label} · waiting…"
            }
            Text(status, style = MaterialTheme.typography.bodySmall, color = if (d.status == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            if (d.status == "downloading" || d.status == "merging" || d.status == "queued") {
                LinearProgressIndicator(progress = { d.progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            }
        }
        if (d.status == "failed") IconButton(onClick = {
            Downloads.enqueue(context, d.video, DownloadChoice(d.key.substringAfterLast('-'), d.label, d.audioOnly, d.label.removeSuffix("p").toIntOrNull() ?: 1080, !d.label.contains("standard")))
        }) { Icon(Icons.Default.Refresh, "Retry") }
        IconButton(onClick = { Downloads.delete(context, d) }) { Icon(Icons.Default.Delete, "Delete") }
    }
}
