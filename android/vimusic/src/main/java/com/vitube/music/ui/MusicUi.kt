package com.vitube.music.ui

import androidx.compose.ui.graphics.Color
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.Alignment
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
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Mic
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
    /** Opens any screen by route (and closes Now Playing). */
    fun route(r: String) { routes.tryEmit(r) }
    fun openNowPlaying() { nowPlaying.tryEmit(Unit) }
    fun openSettings() { settings.tryEmit(Unit) }
    fun message(text: String) { messages.tryEmit(text) }
}

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val selected: androidx.compose.ui.graphics.vector.ImageVector)

private val TABS = listOf(
    Tab("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab("search", "Search", Icons.Filled.Search, Icons.Filled.Search),
    Tab("podcasts", "Podcasts", Icons.Outlined.Mic, Icons.Filled.Mic),
    Tab("library", "Library", Icons.Outlined.LibraryMusic, Icons.Filled.LibraryMusic),
)

@kotlin.OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun MusicUi() {
    val data by MusicApp.instance.store.state.collectAsStateWithLifecycle()
    MusicTheme(data.theme, data.pureBlack, data.style) {
        val nav = rememberNavController()
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        var showNow by remember { mutableStateOf(false) }
        val back by nav.currentBackStackEntryAsState()
        val route = back?.destination?.route.orEmpty()
        val go: (String) -> Unit = { nav.navigate(it) }
        val st by MusicPlayer.state.collectAsStateWithLifecycle()
        val hasSong = st.current != null

        LaunchedEffect(Unit) { UiEvents.nowPlaying.collect { showNow = true; UiEvents.nowPlaying.resetReplayCache() } }
        LaunchedEffect(Unit) { UiEvents.settings.collect { showNow = false; nav.navigate("settings") } }
        LaunchedEffect(Unit) { UiEvents.searches.collect { q -> showNow = false; nav.navigate("search?q=${Uri.encode(q)}") } }
        LaunchedEffect(Unit) { UiEvents.routes.collect { r -> showNow = false; nav.navigate(r) } }
        LaunchedEffect(Unit) { UiEvents.messages.collect { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it) } } }
        LaunchedEffect(Unit) { MusicPlayer.messages.collect { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it) } } }
        LaunchedEffect(Unit) {
            delay(3000)
            if (MusicApp.instance.store.data.autoUpdate) MusicApp.instance.updater.check()
        }

        // The mini player and Now Playing share their artwork: it grows from the mini player when opened.
        SharedTransitionLayout(Modifier.fillMaxSize()) {
            val shared = this
            Box(Modifier.fillMaxSize()) {
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = if (hasSong) 76.dp else 0.dp)) },
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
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
                    },
                ) { padding ->
                    NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding).padding(bottom = if (hasSong) 76.dp else 0.dp)) {
                        composable("home") { HomeScreen(go) }
                        composable("search") { SearchScreen("", { nav.popBackStack() }, go) }
                        composable("search?q={q}") { SearchScreen(Uri.decode(it.arguments?.getString("q").orEmpty()), { nav.popBackStack() }, go) }
                        composable("artist/{name}") { ArtistScreen(Uri.decode(it.arguments?.getString("name").orEmpty()), go) { nav.popBackStack() } }
                        composable("album/{id}?title={title}") { AlbumScreen(it.arguments?.getString("id").orEmpty(), Uri.decode(it.arguments?.getString("title").orEmpty())) { nav.popBackStack() } }
                        composable("library") { LibraryScreen(go) }
                        composable("podcasts") { PodcastsScreen() }
                        composable("playlist/{id}") { PlaylistScreen(it.arguments?.getString("id").orEmpty()) { nav.popBackStack() } }
                        composable("list/{kind}") { SpecialList(it.arguments?.getString("kind").orEmpty()) { nav.popBackStack() } }
                        composable("settings") { SettingsScreen(go) { nav.popBackStack() } }
                        composable("equalizer") { EqualizerScreen { nav.popBackStack() } }
                    }
                }
                val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 80.dp
                AnimatedContent(
                    targetState = showNow && hasSong,
                    transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) },
                    label = "nowPlaying",
                ) { open ->
                    val artModifier = with(shared) { Modifier.sharedElement(rememberSharedContentState("artwork"), this@AnimatedContent) }
                    if (open) NowPlaying(onClose = { showNow = false }, artModifier = artModifier)
                    else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        MiniPlayer(onOpen = { showNow = true }, modifier = Modifier.padding(bottom = navBar), artModifier = artModifier)
                    }
                }
                var intro by remember { mutableStateOf(!Intro.shown) }
                if (intro) AppIntro(
                    com.vitube.music.R.drawable.logo_mark, listOf("Vi" to Color.White, "Music" to Color(0xFFFF6A8A)),
                    Outfit, Brand,
                ) { Intro.shown = true; intro = false }
            }
        }
        UpdateDialog()
    }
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
