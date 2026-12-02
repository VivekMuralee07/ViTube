package com.vitube.music.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.music.MusicApp
import com.vitube.music.player.SoundFx

/** Equalizer (presets or your own bands), bass boost, volume levelling and crossfade. */
@Composable
fun SoundDialog(onDismiss: () -> Unit) {
    val store = MusicApp.instance.store
    val data by store.state.collectAsStateWithLifecycle()
    val info = SoundFx.info
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Equalizer & sound") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ListItem(
                    headlineContent = { Text("Equalizer") },
                    supportingContent = { Text(if (info == null) "Not supported on this phone" else "Shape the sound with presets or your own levels") },
                    trailingContent = { Switch(data.eqEnabled, { v -> store.edit { it.copy(eqEnabled = v) } }, enabled = info != null) },
                )
                if (info != null && data.eqEnabled) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterChip(data.eqPreset < 0, { store.edit { it.copy(eqPreset = -1, eqBands = it.eqBands.ifEmpty { List(info.bandFreqs.size) { 0 } }) } }, { Text("Custom") }) }
                        items(info.presets.size) { i -> FilterChip(data.eqPreset == i, { store.edit { it.copy(eqPreset = i) } }, { Text(info.presets[i]) }) }
                    }
                    if (data.eqPreset < 0) {
                        val bands = data.eqBands.takeIf { it.size == info.bandFreqs.size } ?: List(info.bandFreqs.size) { 0 }
                        info.bandFreqs.forEachIndexed { i, hz ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
                                Slider(
                                    value = bands[i].toFloat(),
                                    onValueChange = { v -> store.edit { d -> d.copy(eqBands = bands.toMutableList().also { it[i] = v.toInt() }) } },
                                    valueRange = info.minLevel.toFloat()..info.maxLevel.toFloat(),
                                    modifier = Modifier.weight(1f),
                                )
                                Text("%+d dB".format(bands[i] / 100), style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(44.dp))
                            }
                        }
                        TextButton(onClick = { store.edit { it.copy(eqBands = List(info.bandFreqs.size) { 0 }) } }) { Text("Reset to flat") }
                    }
                    Text("Bass boost", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                    Slider(data.bassBoost.toFloat(), { v -> store.edit { it.copy(bassBoost = v.toInt()) } }, valueRange = 0f..1000f)
                }
                ListItem(
                    headlineContent = { Text("Level out volume") },
                    supportingContent = { Text("Quiet and loud songs play at a similar loudness (Android 9+)") },
                    trailingContent = { Switch(data.normalize, { v -> store.edit { it.copy(normalize = v) } }, enabled = android.os.Build.VERSION.SDK_INT >= 28) },
                )
                Text("Crossfade: " + if (data.crossfade == 0) "off" else "${data.crossfade} s", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Text("Blend the end of each song into the next one", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(data.crossfade.toFloat(), { v -> store.edit { it.copy(crossfade = v.toInt()) } }, valueRange = 0f..12f, steps = 11, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
