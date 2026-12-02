package com.vitube.music.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.vitube.app.data.Updater
import com.vitube.music.MusicApp
import com.vitube.music.data.ThemeMode
import com.vitube.music.player.MusicPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/** App-wide UI events (from intents, the player and menus). */
object UiEvents {
    val nowPlaying = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1)
    val settings = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val searches = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** Opens Search for [query] (and closes Now Playing). */
    fun search(query: String) { searches.tryEmit(query) }
    val routes = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** Opens an artist's page (and closes Now Playing). */
    fun openArtist(name: String) { if (name.isNotBlank()) routes.tryEmit("artist/${Uri.encode(name)}") }
    fun openNowPlaying() { nowPlaying.tryEmit(Unit) }
    fun openSettings() { settings.tryEmit(Unit) }
    fun message(text: String) { messages.tryEmit(text) }
}

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val selected: androidx.compose.ui.graphics.vector.ImageVector)

private val TABS = listOf(
    Tab("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab("search", "Search", Icons.Filled.Search, Icons.Filled.Search),
    Tab("library", "Library", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic),
)

@Composable
fun MusicUi() {
    val data by MusicApp.instance.store.state.collectAsStateWithLifecycle()
    MusicTheme(data.theme) {
        val nav = rememberNavController()
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        var showNow by remember { mutableStateOf(false) }
        var showSettings by remember { mutableStateOf(false) }
        val back by nav.currentBackStackEntryAsState()
        val route = back?.destination?.route.orEmpty()
        val go: (String) -> Unit = { nav.navigate(it) }

        LaunchedEffect(Unit) { UiEvents.nowPlaying.collect { showNow = true; UiEvents.nowPlaying.resetReplayCache() } }
        LaunchedEffect(Unit) { UiEvents.settings.collect { showSettings = true } }
        LaunchedEffect(Unit) { UiEvents.searches.collect { q -> showNow = false; nav.navigate("search?q=${Uri.encode(q)}") } }
        LaunchedEffect(Unit) { UiEvents.routes.collect { r -> showNow = false; nav.navigate(r) } }
        LaunchedEffect(Unit) { UiEvents.messages.collect { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it) } } }
        LaunchedEffect(Unit) { MusicPlayer.messages.collect { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it) } } }
        LaunchedEffect(Unit) {
            delay(3000)
            if (MusicApp.instance.store.data.autoUpdate) MusicApp.instance.updater.check()
        }

        Box(Modifier.fillMaxSize()) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    Column {
                        MiniPlayer(onOpen = { showNow = true })
                        NavigationBar {
                            TABS.forEach { t ->
                                val sel = route.substringBefore('?') == t.route
                                NavigationBarItem(
                                    selected = sel,
                                    onClick = {
                                        nav.navigate(t.route) {
                                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(if (sel) t.selected else t.icon, null) },
                                    label = { Text(t.label) },
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
                    composable("home") { HomeScreen(go) }
                    composable("search") { SearchScreen("", { nav.popBackStack() }, go) }
                    composable("search?q={q}") { SearchScreen(Uri.decode(it.arguments?.getString("q").orEmpty()), { nav.popBackStack() }, go) }
                    composable("artist/{name}") { ArtistScreen(Uri.decode(it.arguments?.getString("name").orEmpty()), go) { nav.popBackStack() } }
                    composable("album/{id}?title={title}") { AlbumScreen(it.arguments?.getString("id").orEmpty(), Uri.decode(it.arguments?.getString("title").orEmpty())) { nav.popBackStack() } }
                    composable("library") { LibraryScreen(go) }
                    composable("playlist/{id}") { PlaylistScreen(it.arguments?.getString("id").orEmpty()) { nav.popBackStack() } }
                    composable("list/{kind}") { SpecialList(it.arguments?.getString("kind").orEmpty()) { nav.popBackStack() } }
                }
            }
            AnimatedVisibility(showNow, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                NowPlaying(onClose = { showNow = false })
            }
        }
        if (showSettings) SettingsDialog { showSettings = false }
        UpdateDialog()
    }
}

@Composable
private fun SettingsDialog(onDismiss: () -> Unit) {
    val store = MusicApp.instance.store
    val data by store.state.collectAsStateWithLifecycle()
    val updater = MusicApp.instance.updater
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var soundOpen by remember { mutableStateOf(false) }
    if (soundOpen) SoundDialog { soundOpen = false }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(store.exportJson().toByteArray()) } }
            .onSuccess { UiEvents.message("Library backed up") }.onFailure { UiEvents.message("Backup failed: ${it.message}") }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { context.contentResolver.openInputStream(uri)!!.use { store.importJson(it.readBytes().decodeToString()) } }
            .onSuccess { UiEvents.message("Restored · $it playlists") }.onFailure { UiEvents.message("That isn't a ViMusic backup") }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Theme", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.padding(vertical = 8.dp)) {
                    ThemeMode.entries.forEachIndexed { i, m ->
                        SegmentedButton(selected = data.theme == m, onClick = { store.edit { it.copy(theme = m) } }, shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size)) { Text(m.label) }
                    }
                }
                ListItem(
                    headlineContent = { Text("Audio quality: Best") },
                    supportingContent = { Text("Always the highest bitrate YouTube offers (Opus ~160 kbps or AAC 128 kbps), for streaming and downloads") },
                )
                ListItem(
                    headlineContent = { Text("Equalizer & sound") },
                    supportingContent = { Text(listOfNotNull(if (data.eqEnabled) "Equalizer on" else "Equalizer off", if (data.normalize) "levelled volume" else null, if (data.crossfade > 0) "crossfade ${data.crossfade} s" else null).joinToString(" · ")) },
                    modifier = Modifier.clickable { soundOpen = true },
                )
                ListItem(
                    headlineContent = { Text("Skip silence") },
                    supportingContent = { Text("Cut quiet gaps at the start and end of songs") },
                    trailingContent = { Switch(data.skipSilence, { v -> MusicPlayer.setSkipSilence(v) }) },
                )
                ListItem(headlineContent = { Text("Show lyrics first") }, supportingContent = { Text("Now Playing opens on the lyrics") }, trailingContent = { Switch(data.lyricsFirst, { v -> store.edit { it.copy(lyricsFirst = v) } }) })
                ListItem(headlineContent = { Text("Pause listening history") }, trailingContent = { Switch(data.pauseHistory, { v -> store.edit { it.copy(pauseHistory = v) } }) })
                ListItem(headlineContent = { Text("Check for updates automatically") }, trailingContent = { Switch(data.autoUpdate, { v -> store.edit { it.copy(autoUpdate = v) } }) })
                ListItem(
                    headlineContent = { Text("Back up library") },
                    supportingContent = { Text("Save playlists, likes and history to a file") },
                    modifier = Modifier.clickable { backup.launch("ViMusic-backup.json") },
                )
                ListItem(
                    headlineContent = { Text("Restore from backup") },
                    supportingContent = { Text("Adds the backup's playlists, likes and history") },
                    modifier = Modifier.clickable { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                )
                ListItem(
                    headlineContent = { Text("Check for updates") },
                    supportingContent = { Text("Installed: ${updater.currentVersion}") },
                    modifier = Modifier.clickable { updater.manual = true; scope.launch { updater.check() } },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun UpdateDialog() {
    val updater = MusicApp.instance.updater
    val state by updater.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val close = { updater.manual = false; updater.dismiss() }
    when (val s = state) {
        is Updater.State.Available -> if (updater.manual || s.update.versionCode != MusicApp.instance.store.data.skippedUpdate) AlertDialog(
            onDismissRequest = close,
            title = { Text("ViMusic ${s.update.versionName} is out") },
            text = { Text("You have ${updater.currentVersion}. Download it and install it over this one; your library stays.") },
            confirmButton = {
                androidx.compose.foundation.layout.Row {
                    TextButton(onClick = { MusicApp.instance.store.edit { it.copy(skippedUpdate = s.update.versionCode) }; close() }) { Text("Skip this version") }
                    TextButton(onClick = close) { Text("Later") }
                    TextButton(onClick = { scope.launch { updater.download(s.update) } }) { Text("Update now") }
                }
            },
        )
        is Updater.State.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Downloading ${s.update.versionName}") },
            text = { LinearProgressIndicator(progress = { s.progress }) },
            confirmButton = { TextButton(onClick = close) { Text("Hide") } },
        )
        is Updater.State.ReadyToInstall -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Ready to install") },
            text = { Text("Tap Install. If Android asks, allow ViMusic to install apps, then tap Install again.") },
            confirmButton = { TextButton(onClick = { updater.install(s.file) }) { Text("Install") } },
            dismissButton = { TextButton(onClick = close) { Text("Later") } },
        )
        is Updater.State.UpToDate -> if (updater.manual) AlertDialog(
            onDismissRequest = close, title = { Text("You're up to date") },
            text = { Text("ViMusic ${updater.currentVersion} is the latest version.") },
            confirmButton = { TextButton(onClick = close) { Text("OK") } },
        )
        is Updater.State.Failed -> if (updater.manual) AlertDialog(
            onDismissRequest = close, title = { Text("Update check failed") }, text = { Text(s.message) },
            confirmButton = { TextButton(onClick = close) { Text("OK") } },
        )
        else -> {}
    }
}
