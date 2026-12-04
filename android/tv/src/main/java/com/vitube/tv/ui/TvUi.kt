package com.vitube.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.vitube.app.data.Updater
import com.vitube.app.data.Video
import com.vitube.tv.TvApp
import com.vitube.tv.player.TvPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/** Screens shown over the tabs. */
sealed interface Overlay {
    data object Player : Overlay
    data class Channel(val id: String) : Overlay
    data object PhoneImport : Overlay
}

/** Navigation for every screen. */
class TvNav(private val stack: MutableList<Overlay>, val message: (String) -> Unit) {
    fun play(v: Video, queue: List<Video> = emptyList(), startMs: Long? = null, music: Boolean = false) {
        TvPlayer.play(v, queue, startMs, music)
        if (stack.lastOrNull() != Overlay.Player) stack.add(Overlay.Player)
    }
    /** Plays [v] from where you stopped watching it. */
    fun resume(v: Video) {
        val p = TvApp.instance.store.data.progress[v.id]
        play(v, startMs = p?.positionMs?.takeIf { it > 5_000 && (p.durationMs <= 0 || it < p.durationMs - 3_000) } ?: 0L)
    }
    fun channel(id: String) { if (id.isNotBlank()) stack.add(Overlay.Channel(id)) }
    fun phoneImport() = stack.add(Overlay.PhoneImport)
    fun back() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
}

val LocalTvNav = staticCompositionLocalOf<TvNav> { error("no nav") }

/** Open screens, kept outside the activity so a TV display-mode change can't lose them. */
private object NavState { val stack = mutableStateListOf<Overlay>() }

/** Videos opened from other apps (YouTube links). */
val openVideo = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 2)

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home), SEARCH("Search", Icons.Default.Search), SUBS("Subscriptions", Icons.Default.Subscriptions),
    MUSIC("Music", Icons.Default.MusicNote), PODCASTS("Podcasts", Icons.Default.Mic), LIBRARY("Library", Icons.Default.VideoLibrary), SETTINGS("Settings", Icons.Default.Settings),
}

@Composable
fun TvUi() {
    TvTheme {
        val stack = NavState.stack
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val show: (String) -> Unit = { m -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(m) } }
        val nav = remember { TvNav(stack, show) }
        var tab by remember { mutableStateOf(Tab.HOME) }

        LaunchedEffect(Unit) { TvPlayer.messages.collect { show(it) } }
        LaunchedEffect(Unit) {
            openVideo.collect { id -> openVideo.resetReplayCache(); nav.play(Video(id)) }
        }
        // Play on TV from the phone: open the video at the same spot.
        LaunchedEffect(Unit) {
            com.vitube.tv.data.PhoneLink.playRequests.collect { r -> stack.clear(); nav.play(Video(r.id), startMs = r.positionMs); show("Playing from your phone") }
        }
        LaunchedEffect(Unit) { com.vitube.tv.data.PhoneLink.events.collect { show(it) } }
        LaunchedEffect(Unit) { delay(4000); if (TvApp.instance.store.data.autoUpdate) TvApp.instance.updater.check() }
        BackHandler(enabled = stack.isNotEmpty()) { nav.back() }
        BackHandler(enabled = stack.isEmpty() && tab != Tab.HOME) { tab = Tab.HOME }
        // Back on Home: exit (default system behaviour), ask first, or stay.
        val backOnHome = TvApp.instance.store.state.collectAsState().value.backOnHome
        var askExit by remember { mutableStateOf(false) }
        val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
        BackHandler(enabled = stack.isEmpty() && tab == Tab.HOME && backOnHome != 0) { if (backOnHome == 1) askExit = true else show("Back stays on Home (change it in Settings)") }
        if (askExit) AlertDialog(
            onDismissRequest = { askExit = false },
            title = { Text("Exit ViTube TV?") },
            confirmButton = { TextButton(onClick = { afterKey { askExit = false; activity?.finish() } }) { Text("Exit") } },
            dismissButton = { TextButton(onClick = { afterKey { askExit = false } }) { Text("Stay") } },
        )
        // Search from Google Assistant or the remote's search key
        val searchReq by SearchRequests.query.collectAsState()
        val voiceReq by SearchRequests.voice.collectAsState()
        LaunchedEffect(searchReq, voiceReq) { if (searchReq != null || voiceReq) { if (stack.lastOrNull() == Overlay.Player) TvPlayer.stop(); stack.clear(); tab = Tab.SEARCH } }

        CompositionLocalProvider(LocalTvNav provides nav) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                val top = stack.lastOrNull()
                if (top == null) {
                    // The side menu slides out over the screen (content doesn't move) when you press left.
                    var railOpen by remember { mutableStateOf(false) }
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().padding(start = RAIL_COLLAPSED)) {
                            when (tab) {
                                Tab.HOME -> HomeScreen()
                                Tab.SEARCH -> SearchScreen()
                                Tab.SUBS -> SubscriptionsScreen()
                                Tab.MUSIC -> MusicScreen()
                                Tab.PODCASTS -> PodcastsScreen()
                                Tab.LIBRARY -> LibraryScreen()
                                Tab.SETTINGS -> SettingsScreen()
                            }
                        }
                        androidx.compose.animation.AnimatedVisibility(railOpen, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
                            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.5f), Color.Transparent), endX = 1400f)))
                        }
                        Rail(tab, railOpen, { railOpen = it }) { tab = it }
                    }
                } else when (top) {
                    Overlay.Player -> PlayerScreen(onExit = { nav.back() })
                    is Overlay.Channel -> ChannelScreen(top.id)
                    Overlay.PhoneImport -> PhoneImportScreen()
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp))
                UpdateDialog()
                CrashReport()
                AccentUpdater()
                var intro by remember { mutableStateOf(!Intro.shown) }
                if (intro) AppIntro(
                    com.vitube.tv.R.drawable.logo_mark, listOf("Vi" to Color.White, "Tube" to Color(0xFFFF3B47), " TV" to Color.White.copy(alpha = 0.6f)),
                    Outfit, listOf(Color(0xFF6D3AE0), Color(0xFFD7357F), Color(0xFFFF4A3D)), scale = 1.4f,
                ) { Intro.shown = true; intro = false }
            }
        }
    }
}

private val RAIL_COLLAPSED = 68.dp

/** Side menu: slim icons; it slides out with labels over the screen while you're on it. */
@Composable
private fun Rail(current: Tab, open: Boolean, onOpen: (Boolean) -> Unit, onSelect: (Tab) -> Unit) {
    val width by animateDpAsState(if (open) 210.dp else RAIL_COLLAPSED, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 420f), label = "rail")
    val glow = accent()
    Column(
        Modifier.width(width).fillMaxHeight()
            .background(Brush.horizontalGradient(listOf(Color(0xFF14141A).copy(alpha = if (open) 0.98f else 0.9f), Color(0xFF14141A).copy(alpha = if (open) 0.92f else 0.55f))))
            .onFocusChanged { onOpen(it.hasFocus) }
            .padding(vertical = 22.dp, horizontal = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.vitube.tv.R.drawable.logo_mark), "ViTube", Modifier.padding(start = 6.dp).size(36.dp))
            androidx.compose.animation.AnimatedVisibility(open, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
                Text(
                    androidx.compose.ui.text.buildAnnotatedString { append("  Vi"); pushStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFFFF3B47))); append("Tube"); pop() },
                    style = MaterialTheme.typography.headlineSmall, maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Tab.entries.forEach { t -> RailItem(t, t == current, open, glow) { onSelect(t) } }
    }
}

@Composable
private fun RailItem(t: Tab, selected: Boolean, expanded: Boolean, glow: Color, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.padding(vertical = 3.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (focused) Color.White else if (selected) glow.copy(alpha = 0.35f) else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .remoteClick(onClick).padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (focused) Color(0xFF111111) else if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
        Icon(t.icon, t.label, tint = c, modifier = Modifier.size(22.dp))
        androidx.compose.animation.AnimatedVisibility(expanded, enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandHorizontally(), exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkHorizontally()) {
            Text("   " + t.label, color = c, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

/** Shows what went wrong if the app closed unexpectedly last time (take a photo and send it). */
@Composable
private fun CrashReport() {
    val file = remember { java.io.File(TvApp.instance.filesDir, "last_crash.txt") }
    var text by remember { mutableStateOf(runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()) }
    val t = text ?: return
    val close = { runCatching { file.delete() }; text = null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("ViTube TV closed unexpectedly last time") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text("Please take a photo of this and send it, so it can be fixed:", style = MaterialTheme.typography.bodyMedium)
                Text(t.lines().take(18).joinToString("\n"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = { afterKey(close) }) { Text("OK") } },
    )
}

@Composable
private fun UpdateDialog() {
    val updater = TvApp.instance.updater
    val state by updater.state.collectAsState()
    val scope = rememberCoroutineScope()
    val close = { updater.manual = false; updater.dismiss() }
    when (val s = state) {
        is Updater.State.Available -> if (updater.manual || s.update.versionCode != TvApp.instance.store.data.skippedUpdate) AlertDialog(
            onDismissRequest = close,
            title = { Text("ViTube TV ${s.update.versionName} is out") },
            text = { Text("You have ${updater.currentVersion}. Your library stays.") },
            confirmButton = {
                Row {
                    TextButton(onClick = { afterKey { TvApp.instance.store.edit { it.copy(skippedUpdate = s.update.versionCode) }; close() } }) { Text("Skip this version") }
                    TextButton(onClick = { afterKey(close) }) { Text("Later") }
                    TextButton(onClick = { afterKey { scope.launch { updater.download(s.update) } } }) { Text("Update now") }
                }
            },
        )
        is Updater.State.Downloading -> AlertDialog(
            onDismissRequest = {}, title = { Text("Downloading ${s.update.versionName}") },
            text = { LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { afterKey(close) }) { Text("Hide") } },
        )
        is Updater.State.ReadyToInstall -> AlertDialog(
            onDismissRequest = close, title = { Text("Ready to install") },
            text = { Text("Choose Install. If the TV asks, allow ViTube TV to install apps, then choose Install again.") },
            confirmButton = { TextButton(onClick = { afterKey { updater.install(s.file) } }) { Text("Install") } },
            dismissButton = { TextButton(onClick = { afterKey(close) }) { Text("Later") } },
        )
        is Updater.State.UpToDate -> if (updater.manual) AlertDialog(
            onDismissRequest = close, title = { Text("You're up to date") }, text = { Text("ViTube TV ${updater.currentVersion} is the latest version.") },
            confirmButton = { TextButton(onClick = { afterKey(close) }) { Text("OK") } },
        )
        is Updater.State.Failed -> if (updater.manual) AlertDialog(
            onDismissRequest = close, title = { Text("Update check failed") }, text = { Text(s.message) },
            confirmButton = { TextButton(onClick = { afterKey(close) }) { Text("OK") } },
        )
        else -> {}
    }
}
