package com.vitube.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.data.TvLink
import com.vitube.app.ui.components.Fmt
import kotlinx.coroutines.launch

/**
 * ViTube TV: pair once (the phone finds the TV on your Wi-Fi; you type the code it shows), then
 * use "Play on TV" on any video and keep both libraries in sync.
 */
@Composable
fun SendToTvCard() {
    val paired by TvLink.paired.collectAsStateWithLifecycle()
    var address by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<TvLink.Tv>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun run(block: suspend () -> String) {
        busy = true; result = null
        scope.launch { result = runCatching { block() }.getOrElse { it.message ?: "Something went wrong" }; busy = false }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Tv, null)
                Text("  ViTube TV", style = MaterialTheme.typography.titleMedium)
            }
            val tv = paired
            if (tv != null) {
                Text("Paired with ${tv.name} (${tv.address})", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Use ⋮ → Play on TV on any video. Your library syncs both ways when ViTube opens" +
                        (if (TvLink.lastSync > 0) " · last synced ${Fmt.ago(TvLink.lastSync, null)}" else ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !busy, onClick = { run { TvLink.sync().getOrThrow() } }) { Icon(Icons.Default.Sync, null); Text(" Sync now") }
                    TextButton(onClick = { TvLink.unpair(); result = null }) { Text("Unpair") }
                }
            } else {
                Text(
                    "Open ViTube TV on the TV and go to Settings → Phone link. Phone and TV must be on the same Wi-Fi.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(enabled = !busy, onClick = {
                    busy = true; result = null
                    scope.launch {
                        val list = TvLink.discover()
                        found = list
                        if (list.size == 1) address = list.first().address
                        if (list.isEmpty()) result = "No TV found. Is ViTube TV open? You can also type its address below."
                        busy = false
                    }
                }) { Text("Find my TV") }
                found?.takeIf { it.size > 1 }?.forEach { t -> TextButton(onClick = { address = t.address }) { Text("${t.name}  ·  ${t.address}") } }
                OutlinedTextField(address, { address = it.trim() }, singleLine = true, label = { Text("TV address (found automatically, or e.g. 192.168.1.23:8765)") }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(code, { code = it.filter(Char::isDigit).take(4) }, singleLine = true, label = { Text("Code shown on the TV") }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                Button(enabled = !busy && address.isNotBlank() && code.length == 4, onClick = {
                    run {
                        val t = TvLink.pair(address, code).getOrThrow()
                        // First sync right away, so the TV gets your library.
                        TvLink.sync().getOrNull() ?: "Paired with ${t.name}"
                    }
                }) { Text("Pair & sync") }
            }
        }
    }
}
