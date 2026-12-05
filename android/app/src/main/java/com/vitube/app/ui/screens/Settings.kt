package com.vitube.app.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.ListItemDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.BuildConfig
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Accent
import com.vitube.app.data.AppSettings
import com.vitube.app.data.Codec
import com.vitube.app.data.Feed
import com.vitube.app.data.SB_CATEGORIES
import com.vitube.app.data.ThemeMode
import com.vitube.app.player.PlayerManager
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.LocalSnackbar
import kotlinx.coroutines.launch

private val app get() = ViTubeApp.instance

private val REGIONS = listOf("US", "GB", "IN", "CA", "AU", "DE", "FR", "ES", "IT", "NL", "SE", "BR", "MX", "JP", "KR", "ID", "PH", "TR", "PL", "AE", "SA", "NG", "ZA", "SG", "AR", "RU")
private val LANGS = listOf("en" to "English", "hi" to "हिन्दी", "ta" to "தமிழ்", "te" to "తెలుగు", "ml" to "മലയാളം", "kn" to "ಕನ್ನಡ", "bn" to "বাংলা", "mr" to "मराठी", "es" to "Español", "fr" to "Français", "de" to "Deutsch", "it" to "Italiano", "pt" to "Português", "nl" to "Nederlands", "ru" to "Русский", "ja" to "日本語", "ko" to "한국어", "zh" to "中文", "ar" to "العربية", "tr" to "Türkçe", "pl" to "Polski", "id" to "Bahasa Indonesia")

@Composable
fun SettingsScreen() {
    val nav = LocalNav.current
    val snackbar = LocalSnackbar.current
    val s by app.settings.state.collectAsStateWithLifecycle()
    val set: ((AppSettings) -> AppSettings) -> Unit = { app.settings.update(it) }
    var confirmReset by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            item { Header("Appearance") }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Theme", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        val modes = ThemeMode.entries
                        modes.forEachIndexed { i, m ->
                            SegmentedButton(
                                selected = s.theme == m,
                                onClick = { set { it.copy(theme = m) } },
                                shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                                icon = { Icon(when (m) { ThemeMode.SYSTEM -> Icons.Default.SettingsBrightness; ThemeMode.LIGHT -> Icons.Default.LightMode; ThemeMode.DARK -> Icons.Default.DarkMode }, null, Modifier.size(18.dp)) },
                            ) { Text(m.label) }
                        }
                    }
                    Text("System follows your phone’s light/dark setting automatically.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) item { Toggle("Material You colours", "Use colours from your wallpaper", s.dynamicColor) { v -> set { it.copy(dynamicColor = v) } } }
            if (!s.dynamicColor || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Accent colour", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(Accent.entries) { a ->
                            Box(
                                Modifier.size(40.dp).background(Color(a.argb), CircleShape)
                                    .border(if (s.accent == a) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    .clickable { set { it.copy(accent = a) } },
                                contentAlignment = Alignment.Center,
                            ) { if (s.accent == a) Icon(Icons.Default.Check, a.label, tint = Color.White) }
                        }
                    }
                }
            }
            item { Toggle("Pure black dark theme", "Saves battery on OLED screens", s.pureBlack) { v -> set { it.copy(pureBlack = v) } } }

            item { Header("Playback") }
            item { Toggle("Autoplay next video", null, s.autoplay) { v -> set { it.copy(autoplay = v) } } }
            item { Choice("Previews while scrolling", listOf(1 to "On Wi-Fi only", 2 to "Always", 0 to "Off"), s.previews) { v -> set { it.copy(previews = v) } } }
            item { Choice("Default video quality", listOf(0 to "Auto (adapts to connection)") + listOf(2160, 1440).map { it to "${it}p" } + listOf(1081 to "1080p Enhanced (highest bitrate)") + listOf(1080, 720, 480, 360).map { it to "${it}p" }, s.maxQuality) { q -> set { it.copy(maxQuality = q) } } }
            item { Toggle("High-resolution thumbnails", "Up to 1280×720, YouTube's largest. Turn off to save data.", s.hqThumbnails) { v -> set { it.copy(hqThumbnails = v) } } }
            item { Choice("Preferred codec", Codec.entries.map { it to it.label }, s.codec) { c -> set { it.copy(codec = c) } } }
            item { Choice("Default speed", listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).map { it to "${it}×" }, s.speed) { v -> set { it.copy(speed = v) } } }
            item { Toggle("Resume where you left off", null, s.resume) { v -> set { it.copy(resume = v) } } }
            item { Toggle("Background play", "Keep playing with the screen off or in another app", s.backgroundPlay) { v -> set { it.copy(backgroundPlay = v) } } }
            item { Toggle("Captions by default", null, s.captions) { v -> PlayerManager.setCaptions(v) } }
            item { Toggle("Sleep timer fades out", "Lowers the volume gently before pausing", s.sleepFade) { v -> set { it.copy(sleepFade = v) } } }
            item {
                val times = listOf(-1 to "Off") + listOf(20 * 60, 21 * 60, 21 * 60 + 30, 22 * 60, 22 * 60 + 30, 23 * 60, 23 * 60 + 30, 0, 30, 60).map { m -> m to "%02d:%02d".format(m / 60, m % 60) }
                Choice("Bedtime reminder", times, s.bedtime) { v -> set { it.copy(bedtime = v) } }
            }

            item { Header("SponsorBlock & dislikes") }
            item { Toggle("SponsorBlock", "Skip sponsor reads and other segments (community data)", s.sponsorBlock) { v -> set { it.copy(sponsorBlock = v) } } }
            if (s.sponsorBlock) SB_CATEGORIES.forEach { (key, label) ->
                item(key = key) { Toggle("Skip: $label", null, key in s.sbSkip, indent = true) { v -> set { it.copy(sbSkip = if (v) it.sbSkip + key else it.sbSkip - key) } } }
            }
            item { Toggle("Show dislike counts", "Estimated by Return YouTube Dislike", s.dislikes) { v -> set { it.copy(dislikes = v) } } }

            item { Header("Content") }
            item { Toggle("Hide Shorts", null, s.hideShorts) { v -> set { it.copy(hideShorts = v) } } }
            item { Toggle("Hide watched videos in feeds", null, s.hideWatched) { v -> set { it.copy(hideWatched = v) } } }
            item { Toggle("Show comments", null, s.showComments) { v -> set { it.copy(showComments = v) } } }
            if (s.blockedChannels.isNotEmpty()) item {
                ListItem(
                    headlineContent = { Text("Blocked channels") },
                    supportingContent = { Text("${s.blockedChannels.size} blocked") },
                    trailingContent = { TextButton(onClick = { set { it.copy(blockedChannels = emptySet()) } }) { Text("Unblock all") } },
                )
            }
            item {
                Choice("Content language", LANGS, s.language) { l -> set { it.copy(language = l) }; com.vitube.app.data.YouTube.setLocale(l, s.region); Feed.invalidate() }
            }
            item {
                Choice("Content region", REGIONS.map { it to java.util.Locale("", it).displayCountry }, s.region) { r -> set { it.copy(region = r) }; com.vitube.app.data.YouTube.setLocale(s.language, r) }
            }

            item { Header("Privacy") }
            item { Toggle("Pause watch history", null, s.pauseHistory) { v -> set { it.copy(pauseHistory = v) } } }
            item { Toggle("Pause search history", null, s.pauseSearchHistory) { v -> set { it.copy(pauseSearchHistory = v) } } }
            item { Entry(Icons.Default.Check, "Clear search history") { app.library.clearSearchHistory(); snackbar("Search history cleared") } }
            item {
                Entry(Icons.Default.Check, "Reset recommendation feedback") {
                    com.vitube.app.data.Signals.reset(); com.vitube.app.data.Discover.invalidate()
                    snackbar("Blocked channels and \"Not interested\" choices cleared")
                }
            }
            item { Entry(Icons.Default.Check, "Import, export & backup") { nav.go("import") } }
            item { Entry(Icons.Default.Check, "Reset all settings") { confirmReset = true } }

            item { Header("Updates") }
            item {
                val updater = app.updater
                val st by updater.state.collectAsStateWithLifecycle()
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                ListItem(
                    headlineContent = { Text("Check for updates") },
                    supportingContent = {
                        Text(
                            when (st) {
                                is com.vitube.app.data.Updater.State.Checking -> "Checking…"
                                is com.vitube.app.data.Updater.State.Downloading -> "Downloading update…"
                                else -> "Installed: ${updater.currentVersion}"
                            },
                        )
                    },
                    modifier = Modifier.clickable { updater.manual = true; scope.launch { updater.check() } },
                )
            }
            item { Toggle("Check for updates automatically", "When the app starts", s.autoUpdateCheck) { v -> set { it.copy(autoUpdateCheck = v) } } }

            item { Header("About") }
            item {
                ListItem(
                    headlineContent = { Text("ViTube ${BuildConfig.VERSION_NAME}") },
                    supportingContent = { Text("Private, ad-free YouTube client. Video is fetched directly from YouTube on your phone using NewPipe Extractor — no Google account, no ads, no tracking. Licensed under GPL-3.0.") },
                )
            }
        }
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset all settings?") },
            text = { Text("Your subscriptions, history and playlists are not affected.") },
            confirmButton = { TextButton(onClick = { confirmReset = false; set { AppSettings() } }) { Text("Reset") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Header(text: String) {
    val icon = when (text) {
        "Appearance" -> Icons.Default.Palette
        "Playback" -> Icons.Default.PlayCircle
        "SponsorBlock & dislikes" -> Icons.Default.FastForward
        "Content" -> Icons.Default.VideoLibrary
        "Privacy" -> Icons.Default.Shield
        "Updates" -> Icons.Default.SystemUpdate
        else -> Icons.Default.Info
    }
    Row(Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp))
    }
}

/** Settings rows sit on soft rounded cards. */
private val RowCard: Modifier
    @Composable get() = Modifier.padding(horizontal = 12.dp, vertical = 1.dp).clip(RoundedCornerShape(14.dp))

@Composable
private fun Toggle(title: String, subtitle: String?, checked: Boolean, indent: Boolean = false, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (subtitle != null) { { Text(subtitle) } } else null,
        trailingContent = { Switch(checked, onChange) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = RowCard.clickable { onChange(!checked) }.padding(start = if (indent) 16.dp else 0.dp),
    )
}

@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(options.firstOrNull { it.first == selected }?.second ?: selected.toString()) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            modifier = RowCard.clickable { open = true },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (v, label) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    leadingIcon = { if (v == selected) Icon(Icons.Default.Check, null) },
                    onClick = { open = false; onSelect(v) },
                )
            }
        }
    }
}
