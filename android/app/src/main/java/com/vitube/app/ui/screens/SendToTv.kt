package com.vitube.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.vitube.app.ViTubeApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Sends your library (subscriptions, history, playlists, Watch later, likes) to ViTube TV over
 * your home Wi-Fi. The TV shows its address and a code on its "Import from your phone" screen.
 */
@Composable
fun SendToTvCard() {
    val prefs = remember { ViTubeApp.instance.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE) }
    var address by rememberSaveable { mutableStateOf(prefs.getString("tvAddress", "") ?: "") }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Tv, null)
                Text("  Send to ViTube TV", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "On the TV open Settings → Import from your phone. Type the address and code it shows. Phone and TV must be on the same Wi-Fi.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(address, { address = it.trim() }, singleLine = true, label = { Text("TV address (e.g. 192.168.1.23:8765)") }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(code, { code = it.filter(Char::isDigit).take(4) }, singleLine = true, label = { Text("Code") }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (it.startsWith("Sent")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
            Button(enabled = !busy && address.isNotBlank() && code.length == 4, onClick = {
                busy = true; result = null
                prefs.edit().putString("tvAddress", address).apply()
                scope.launch {
                    result = runCatching { sendToTv(address, code) }.getOrElse { "Couldn't reach the TV: ${it.message}. Check the address and that both are on the same Wi-Fi." }
                    busy = false
                }
            }) { Text("Send my library") }
        }
    }
}

/** A plain TCP connection on the home network: "VITUBE <code>" then the backup JSON. */
private suspend fun sendToTv(address: String, code: String): String = withContext(Dispatchers.IO) {
    val host = address.substringBefore(':')
    val port = address.substringAfter(':', "8765").toIntOrNull() ?: 8765
    Socket().use { s ->
        s.connect(InetSocketAddress(host, port), 6000)
        s.soTimeout = 20_000
        val out = s.getOutputStream()
        out.write("VITUBE $code\n".toByteArray())
        out.write(ViTubeApp.instance.library.export().toByteArray())
        out.flush()
        s.shutdownOutput()
        val reply = s.getInputStream().bufferedReader().readLine().orEmpty()
        when (reply.trim()) {
            "OK" -> "Sent! Your library is now on the TV."
            "WRONG_CODE" -> "The code doesn't match. Check the code on the TV screen."
            else -> "The TV didn't confirm. Try again."
        }
    }
}
