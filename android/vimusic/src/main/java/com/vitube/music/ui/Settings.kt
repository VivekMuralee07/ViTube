package com.vitube.music.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.music.MusicApp
import com.vitube.music.data.ThemeMode
import com.vitube.music.player.MusicPlayer
import com.vitube.music.player.SoundFx
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@Composable
private fun ScreenTop(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 6.dp))
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Column { content() }
    }
}

@Composable
private fun Item(title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = trailing ?: onClick?.let { { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

/** All settings on one page, grouped. */
@Composable
fun SettingsScreen(nav: (String) -> Unit, back: () -> Unit) {
    val store = MusicApp.instance.store
    val data by store.state.collectAsStateWithLifecycle()
    val updater = MusicApp.instance.updater
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(store.exportJson().toByteArray()) } }
            .onSuccess { UiEvents.message("Library backed up") }.onFailure { UiEvents.message("Backup failed: ${it.message}") }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { context.contentResolver.openInputStream(uri)!!.use { store.importJson(it.readBytes().decodeToString()) } }
            .onSuccess { UiEvents.message("Restored · $it playlists") }.onFailure { UiEvents.message("That isn't a ViMusic backup") }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { ScreenTop("Settings", back) }
        item {
            Group("Style") {
                Text(
                    "A different look for Now Playing, the mini player, colours, fonts and cards. Your library isn't affected.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                )
                LazyRow(contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(com.vitube.music.data.Style.entries.size) { i ->
                        val st = com.vitube.music.data.Style.entries[i]
                        val sel = data.style == st
                        Column(Modifier.width(120.dp).clip(RoundedCornerShape(16.dp)).clickable { store.edit { it.copy(style = st) }; UiEvents.message("Style: ${st.label}") }) {
                            Box(
                                Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(16.dp))
                                    .then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier),
                            ) { StylePreview(st, Modifier.fillMaxSize()) }
                            Text(st.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
                            Text(st.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
                if (data.style == com.vitube.music.data.Style.VISUALIZER || data.style == com.vitube.music.data.Style.CASSETTE) {
                    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                        if (granted) store.edit { it.copy(realVisualizer = true) } else UiEvents.message("Without the permission the visualizer stays simulated")
                    }
                    Item(
                        "Follow the real audio",
                        "Bars and meters react to the music itself. Android asks for the microphone permission to read the sound; nothing is recorded or sent anywhere. Off: a simulated animation.",
                        trailing = {
                            Switch(data.realVisualizer, { on ->
                                if (!on) store.edit { it.copy(realVisualizer = false) }
                                else if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) store.edit { it.copy(realVisualizer = true) }
                                else mic.launch(android.Manifest.permission.RECORD_AUDIO)
                            })
                        },
                    )
                }
            }
        }
        item {
            Group("Appearance") {
                Column(Modifier.padding(16.dp)) {
                    Text("Theme", style = MaterialTheme.typography.titleSmall)
                    SingleChoiceSegmentedButtonRow(Modifier.padding(top = 8.dp)) {
                        ThemeMode.entries.forEachIndexed { i, m ->
                            SegmentedButton(selected = data.theme == m, onClick = { store.edit { it.copy(theme = m) } }, shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size)) { Text(m.label) }
                        }
                    }
                }
                Item("AMOLED black", "Pure black dark theme: easier on the eyes at night and on battery", trailing = { Switch(data.pureBlack, { v -> store.edit { it.copy(pureBlack = v) } }) })
                Item("Show lyrics first", "Now Playing opens on the lyrics", trailing = { Switch(data.lyricsFirst, { v -> store.edit { it.copy(lyricsFirst = v) } }) })
            }
        }
        item {
            Group("Playback") {
                Item("Audio quality: Best", "Always the highest bitrate YouTube offers (Opus ~160 kbps or AAC 128 kbps)")
                Item("Skip silence", "Cut quiet gaps at the start and end of songs", trailing = { Switch(data.skipSilence, { v -> MusicPlayer.setSkipSilence(v) }) })
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Crossfade: " + if (data.crossfade == 0) "off" else "${data.crossfade} s", style = MaterialTheme.typography.titleSmall)
                    Slider(data.crossfade.toFloat(), { v -> store.edit { it.copy(crossfade = v.toInt()) } }, valueRange = 0f..12f, steps = 11)
                }
            }
        }
        item {
            Group("Sound") {
                Item(
                    "Equalizer & bass",
                    listOfNotNull(if (data.eqEnabled) "On" else "Off", if (data.normalize) "levelled volume" else null).joinToString(" · "),
                    onClick = { nav("equalizer") },
                )
                Item("Level out volume", "Quiet and loud songs play at a similar loudness (Android 9+)", trailing = {
                    Switch(data.normalize, { v -> store.edit { it.copy(normalize = v) } }, enabled = android.os.Build.VERSION.SDK_INT >= 28)
                })
            }
        }
        item {
            Group("Library & backup") {
                Item("Offline mode", "Only downloaded songs are shown and played", trailing = { Switch(data.offlineMode, { v -> store.edit { it.copy(offlineMode = v) } }) })
                Item("Pause listening history", trailing = { Switch(data.pauseHistory, { v -> store.edit { it.copy(pauseHistory = v) } }) })
                Item("Back up library", "Save playlists, likes and history to a file", onClick = { backup.launch("ViMusic-backup.json") })
                Item("Restore from backup", "Adds the backup's playlists, likes and history", onClick = { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
                Item("Clear listening history", onClick = { store.clearHistory(); UiEvents.message("History cleared") })
            }
        }
        item {
            Group("Updates") {
                Item("Check for updates automatically", trailing = { Switch(data.autoUpdate, { v -> store.edit { it.copy(autoUpdate = v) } }) })
                Item("Check for updates", "Installed: ${updater.currentVersion}", onClick = { updater.manual = true; scope.launch { updater.check() } })
            }
        }
        item {
            Group("About") {
                Item("ViMusic ${updater.currentVersion}", "Music from YouTube, no ads. Your library stays on this phone.")
                Item("Lyrics", "From LRCLIB (lrclib.net), a free and open lyrics database")
                Item("Font", "Outfit, licensed under the SIL Open Font License 1.1")
            }
        }
    }
}

/** Equalizer: drag the points of the curve, pick a preset card, turn the bass knob. */
@Composable
fun EqualizerScreen(back: () -> Unit) {
    val store = MusicApp.instance.store
    val data by store.state.collectAsStateWithLifecycle()
    val info = SoundFx.info
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { ScreenTop("Equalizer", back) }
        if (info == null) { item { EmptyMessage("Equalizer not available", "This phone doesn't offer an equalizer to apps.") }; return@LazyColumn }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (data.eqEnabled) "On" else "Off", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Switch(data.eqEnabled, { v -> store.edit { it.copy(eqEnabled = v) } })
            }
        }
        item {
            val bands = data.eqBands.takeIf { it.size == info.bandFreqs.size } ?: List(info.bandFreqs.size) { 0 }
            EqCurve(
                bands = bands, min = info.minLevel, max = info.maxLevel, freqs = info.bandFreqs, enabled = data.eqEnabled,
                modifier = Modifier.fillMaxWidth().height(240.dp).padding(horizontal = 16.dp),
            ) { i, level -> store.edit { d -> d.copy(eqPreset = -1, eqBands = bands.toMutableList().also { it[i] = level }) } }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { store.edit { it.copy(eqPreset = -1, eqBands = List(info.bandFreqs.size) { 0 }) } }) { Text("Reset to flat") }
            }
        }
        item {
            Text("PRESETS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 8.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item { PresetCard("Custom", data.eqPreset < 0) { store.edit { it.copy(eqPreset = -1, eqEnabled = true) } } }
                items(info.presets.size) { i -> PresetCard(info.presets[i], data.eqPreset == i) { store.edit { it.copy(eqPreset = i, eqEnabled = true) } } }
            }
        }
        item {
            Text("BASS BOOST", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Knob(data.bassBoost / 1000f, enabled = data.eqEnabled, modifier = Modifier.size(170.dp)) { v -> store.edit { it.copy(bassBoost = (v * 1000).toInt()) } }
            }
            Text("${data.bassBoost / 10}%", style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        item {
            Group("More") {
                Item("Level out volume", "Quiet and loud songs play at a similar loudness (Android 9+)", trailing = {
                    Switch(data.normalize, { v -> store.edit { it.copy(normalize = v) } }, enabled = android.os.Build.VERSION.SDK_INT >= 28)
                })
            }
        }
    }
}

@Composable
private fun PresetCard(name: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.width(110.dp).height(64.dp).clip(RoundedCornerShape(16.dp))
            .background(if (selected) Brush.linearGradient(Brand) else Brush.linearGradient(listOf(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.surfaceContainerHigh)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(name, style = MaterialTheme.typography.titleSmall, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface) }
}

/** Frequency curve with a draggable point per band. */
@Composable
private fun EqCurve(bands: List<Int>, min: Int, max: Int, freqs: List<Int>, enabled: Boolean, modifier: Modifier, onChange: (Int, Int) -> Unit) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = label)
    var dragging by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    Canvas(
        modifier.pointerInput(bands.size, min, max, enabled) {
            if (!enabled) return@pointerInput
            val n = bands.size
            fun xOf(i: Int) = size.width * (i + 0.5f) / n
            fun levelAt(y: Float): Int {
                val top = 12.dp.toPx(); val bottom = size.height - 24.dp.toPx()
                val f = 1f - ((y - top) / (bottom - top)).coerceIn(0f, 1f)
                return (min + f * (max - min)).toInt()
            }
            detectDragGestures(
                onDragStart = { o -> dragging = (0 until n).minByOrNull { kotlin.math.abs(xOf(it) - o.x) } ?: -1; if (dragging >= 0) onChange(dragging, levelAt(o.y)) },
                onDragEnd = { dragging = -1 },
                onDragCancel = { dragging = -1 },
            ) { change, _ -> change.consume(); if (dragging >= 0) onChange(dragging, levelAt(change.position.y)) }
        },
    ) {
        val n = bands.size
        val top = 12.dp.toPx(); val bottom = size.height - 24.dp.toPx()
        fun xOf(i: Int) = size.width * (i + 0.5f) / n
        fun yOf(level: Int) = bottom - (level - min).toFloat() / (max - min).coerceAtLeast(1) * (bottom - top)
        // grid: 0 dB line and band columns
        drawLine(grid, Offset(0f, yOf(0)), Offset(size.width, yOf(0)), 1.dp.toPx())
        for (i in 0 until n) drawLine(grid, Offset(xOf(i), top), Offset(xOf(i), bottom), 1.dp.toPx())
        // smooth curve through the points
        val pts = (0 until n).map { Offset(xOf(it), yOf(bands[it])) }
        val path = Path().apply {
            moveTo(0f, pts.first().y); lineTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                val a = pts[i - 1]; val b = pts[i]; val mx = (a.x + b.x) / 2
                cubicTo(mx, a.y, mx, b.y, b.x, b.y)
            }
            lineTo(size.width, pts.last().y)
        }
        val fill = Path().apply { addPath(path); lineTo(size.width, bottom); lineTo(0f, bottom); close() }
        val alpha = if (enabled) 1f else 0.35f
        drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.35f * alpha), Color.Transparent), startY = top, endY = bottom))
        drawPath(path, line.copy(alpha = alpha), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        pts.forEachIndexed { i, p ->
            drawCircle(Color.White.copy(alpha = alpha), if (i == dragging) 10.dp.toPx() else 7.dp.toPx(), p)
            drawCircle(line.copy(alpha = alpha), if (i == dragging) 6.dp.toPx() else 4.dp.toPx(), p)
            val text = if (freqs[i] >= 1000) "${freqs[i] / 1000}k" else "${freqs[i]}"
            val m = measurer.measure(text, labelStyle)
            drawText(m, topLeft = Offset(p.x - m.size.width / 2f, bottom + 6.dp.toPx()))
        }
    }
}

/** Round knob: drag around it to turn it (0..1). */
@Composable
private fun Knob(value: Float, enabled: Boolean, modifier: Modifier, onChange: (Float) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val face = MaterialTheme.colorScheme.surfaceContainerHigh
    Canvas(
        modifier.pointerInput(enabled) {
            if (!enabled) return@pointerInput
            detectDragGestures { change, _ ->
                change.consume()
                val c = Offset(size.width / 2f, size.height / 2f)
                // Angle from the bottom, clockwise; the knob covers 270°.
                var deg = Math.toDegrees(atan2((change.position.x - c.x).toDouble(), (c.y - change.position.y).toDouble())).toFloat()
                if (deg < 0) deg += 360f
                val fromStart = (deg - 225f + 360f) % 360f
                if (fromStart <= 270f) onChange((fromStart / 270f).coerceIn(0f, 1f))
            }
        },
    ) {
        val stroke = 12.dp.toPx()
        val r = size.minDimension / 2 - stroke
        val tl = Offset(center.x - r, center.y - r)
        val sz = androidx.compose.ui.geometry.Size(r * 2, r * 2)
        drawArc(track, 135f, 270f, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round))
        drawArc(Brush.sweepGradient(listOf(Brand[0], Brand[1], Brand[0])), 135f, 270f * value, false, tl, sz, style = Stroke(stroke, cap = StrokeCap.Round), alpha = if (enabled) 1f else 0.35f)
        drawCircle(face, r - stroke)
        val angle = Math.toRadians((135f + 270f * value).toDouble())
        val inner = r - stroke * 2.2f
        drawCircle(accent.copy(alpha = if (enabled) 1f else 0.35f), 6.dp.toPx(), Offset(center.x + (inner * cos(angle)).toFloat(), center.y + (inner * sin(angle)).toFloat()))
    }
}
