package com.vitube.app.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Channel
import com.vitube.app.data.Feed
import com.vitube.app.data.Importer
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.LocalSnackbar
import com.vitube.app.ui.components.Avatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val app get() = ViTubeApp.instance

private fun fileName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment ?: "import"

@Composable
fun ImportScreen() {
    val nav = LocalNav.current
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<Importer.Result?>(null) }
    var parsing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var paste by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<String?>(null) }
    val selected = remember { mutableStateMapOf<String, Boolean>() }
    var withHistory by remember { mutableStateOf(true) }
    var withPlaylists by remember { mutableStateOf(true) }

    fun show(r: Importer.Result) {
        result = r
        done = null
        selected.clear()
        val have = app.library.data.subscriptions.map { it.id }.toSet()
        r.subscriptions.forEach { selected[it.id] = it.id !in have }
        if (r.isEmpty) error = "Nothing importable was found. Make sure the export contains subscriptions, history or playlists."
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        parsing = true; error = null
        scope.launch {
            try {
                val parts = withContext(Dispatchers.IO) {
                    uris.map { uri ->
                        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                        Importer.parse(fileName(context, uri), bytes)
                    }
                }
                show(if (parts.size == 1) parts[0] else Importer.merge(parts, "${parts.size} files"))
            } catch (e: Exception) {
                error = "Could not read the file: ${e.message}"
            }
            parsing = false
        }
    }

    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(app.library.export().toByteArray()) }
        snackbar("Backup saved")
    }
    val newPipeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(Importer.toNewPipeJson(app.library.data.subscriptions).toByteArray()) }
        snackbar("Exported")
    }
    val opmlLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-opml")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(Importer.toOpml(app.library.data.subscriptions).toByteArray()) }
        snackbar("Exported")
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(Importer.toTakeoutCsv(app.library.data.subscriptions).toByteArray()) }
        snackbar("Exported")
    }

    fun runImport(r: Importer.Result) {
        scope.launch {
            val subs = r.subscriptions.filter { selected[it.id] == true }.toMutableList()
            var failed = 0
            r.unresolved.forEachIndexed { i, handle ->
                progress = "Looking up channels… ${i + 1}/${r.unresolved.size}"
                runCatching { YouTube.resolveChannel(handle) }.onSuccess { subs += it }.onFailure { failed++ }
            }
            progress = "Saving…"
            r.backup?.let { app.library.merge(it) }
            val added = app.library.addSubscriptions(subs)
            val extra = mutableListOf<String>()
            if (withHistory && r.history.isNotEmpty()) extra += "${app.library.addHistoryBulk(r.history)} history entries"
            if (withPlaylists) {
                r.playlists.forEach { app.library.createPlaylist(it.title, it.videos, it.description) }
                if (r.playlists.isNotEmpty()) extra += "${r.playlists.size} playlists"
                app.library.addToLists(r.watchLater.map { Video(it) }, r.liked.map { Video(it) })
                if (r.watchLater.isNotEmpty()) extra += "${r.watchLater.size} watch later"
                if (r.liked.isNotEmpty()) extra += "${r.liked.size} liked"
            }
            Feed.invalidate()
            progress = null
            result = null
            done = buildString {
                append("Imported $added new subscription${if (added == 1) "" else "s"}")
                if (extra.isNotEmpty()) append(" · ").append(extra.joinToString(" · "))
                if (failed > 0) append(" · $failed handles not found")
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text("Import & export", style = MaterialTheme.typography.headlineSmall)
            }
        }
        item { SendToTvCard() }
        done?.let { msg ->
            item {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, null)
                            Text(" Done", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(msg, modifier = Modifier.padding(top = 6.dp))
                        Text("Channel names and pictures fill in automatically.", style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { nav.go("subscriptions") }, modifier = Modifier.padding(top = 10.dp)) { Text("Open my feed") }
                    }
                }
            }
        }
        val r = result
        if (r != null && !r.isEmpty) {
            item {
                Column(Modifier.padding(16.dp)) {
                    Text("Found in ${r.kind}", style = MaterialTheme.typography.titleLarge)
                    Text(
                        listOfNotNull(
                            "${r.subscriptions.size} channels",
                            r.unresolved.size.takeIf { it > 0 }?.let { "$it handles to look up" },
                            r.history.size.takeIf { it > 0 }?.let { "$it history entries" },
                            r.playlists.size.takeIf { it > 0 }?.let { "$it playlists" },
                            r.watchLater.size.takeIf { it > 0 }?.let { "$it watch later" },
                            r.liked.size.takeIf { it > 0 }?.let { "$it liked" },
                        ).joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (r.history.isNotEmpty()) CheckLine("Import watch history", withHistory) { withHistory = it }
                    if (r.playlists.isNotEmpty() || r.watchLater.isNotEmpty() || r.liked.isNotEmpty()) CheckLine("Import playlists, Watch later and Liked videos", withPlaylists) { withPlaylists = it }
                    if (r.subscriptions.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${selected.values.count { it }} of ${r.subscriptions.size} channels selected", modifier = Modifier.weight(1f))
                        TextButton(onClick = { r.subscriptions.forEach { selected[it.id] = true } }) { Text("All") }
                        TextButton(onClick = { r.subscriptions.forEach { selected[it.id] = false } }) { Text("None") }
                    }
                    progress?.let { p ->
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                        Text(p, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { runImport(r) }, enabled = progress == null) { Text("Import") }
                        OutlinedButton(onClick = { result = null }, enabled = progress == null) { Text("Cancel") }
                    }
                }
            }
            items(r.subscriptions, key = { "sub" + it.id }) { ch -> SubscriptionCheck(ch, selected[ch.id] == true) { selected[ch.id] = it } }
            return@LazyColumn
        }

        item {
            Column(Modifier.padding(16.dp)) {
                Text("Import your YouTube subscriptions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Step(1, "Open Google Takeout for YouTube and sign in.")
                Step(2, "Keep “subscriptions” selected (optionally history and playlists) and export.")
                Step(3, "Pick the downloaded .zip — or just subscriptions.csv — below. It is read on your phone only.")
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://takeout.google.com/takeout/custom/youtube")))
                    }) { Icon(Icons.Default.OpenInBrowser, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Open Takeout") }
                    Button(onClick = { picker.launch(arrayOf("*/*")) }) { Icon(Icons.Default.FileOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Choose file") }
                }
                if (parsing) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp)) }
                Text(
                    "Also works with NewPipe, FreeTube, Invidious, Piped, LibreTube and OPML exports, and ViTube backups.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Or paste channels", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    paste, { paste = it }, minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    placeholder = { Text("Channel links, @handles or channel IDs — one per line") },
                )
                Button(onClick = { show(Importer.parseText("paste.txt", paste)) }, enabled = paste.isNotBlank(), modifier = Modifier.padding(top = 8.dp)) { Text("Import pasted channels") }
            }
        }
        item {
            Column(Modifier.padding(16.dp)) {
                Text("Export & backup", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("A ViTube backup contains subscriptions, history, playlists, watch later and likes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                ExportButton("Full ViTube backup (.json)") { backupLauncher.launch("vitube-backup.json") }
                ExportButton("Subscriptions for NewPipe / FreeTube (.json)") { newPipeLauncher.launch("vitube-newpipe-subscriptions.json") }
                ExportButton("Subscriptions as OPML") { opmlLauncher.launch("vitube-subscriptions.opml") }
                ExportButton("Subscriptions as YouTube CSV") { csvLauncher.launch("subscriptions.csv") }
            }
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(Modifier.padding(top = 8.dp)) {
        Text("$n.", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(22.dp))
        Text(text)
    }
}

@Composable
private fun CheckLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange)
        Text(label)
    }
}

@Composable
private fun SubscriptionCheck(ch: Channel, checked: Boolean, onChange: (Boolean) -> Unit) {
    val already = app.library.isSubscribed(ch.id)
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked && !already, onChange, enabled = !already)
        Avatar(ch.avatar, ch.name.ifBlank { "?" }, 32.dp)
        Text(ch.name.ifBlank { ch.id }, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
        if (already) Text("subscribed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp))
    }
}

@Composable
private fun ExportButton(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Icon(Icons.Default.Download, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, modifier = Modifier.weight(1f))
    }
}
