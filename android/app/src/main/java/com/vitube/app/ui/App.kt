package com.vitube.app.ui

import androidx.compose.ui.graphics.Color
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.navigation.NavHostController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil3.compose.AsyncImage
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.player.PlayerManager
import com.vitube.app.ui.screens.ChannelScreen
import com.vitube.app.ui.screens.ChannelsScreen
import com.vitube.app.ui.screens.ExploreScreen
import com.vitube.app.ui.screens.HistoryScreen
import com.vitube.app.ui.screens.HomeScreen
import com.vitube.app.ui.screens.ImportScreen
import com.vitube.app.ui.screens.LibraryScreen
import com.vitube.app.ui.screens.LocalPlaylistScreen
import com.vitube.app.ui.screens.PlaylistScreen
import com.vitube.app.ui.screens.SearchScreen
import com.vitube.app.ui.screens.SettingsScreen
import com.vitube.app.ui.screens.SubscriptionsScreen
import com.vitube.app.ui.screens.WatchScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/** Navigation actions available to every screen. */
class Nav(private val nav: NavHostController) {
    fun play(video: Video, queue: List<Video> = emptyList(), queueTitle: String? = null) {
        com.vitube.app.player.CardPreview.reset()
        PlayerManager.play(video, queue, queueTitle)
        watch()
    }
    fun watch() {
        if (nav.currentDestination?.route != "watch") nav.navigate("watch") { launchSingleTop = true }
    }
    fun channel(id: String) = nav.navigate("channel/${Uri.encode(id)}")
    fun playlist(id: String) = nav.navigate(if (id.startsWith("local-") || id == "WL" || id == "LL") "local/$id" else "playlist/$id")
    fun search(q: String = "") = nav.navigate("search?q=${Uri.encode(q)}")
    fun go(route: String) = nav.navigate(route)
    fun back() = nav.popBackStack()
}

val LocalNav = staticCompositionLocalOf<Nav> { error("no nav") }
val LocalSnackbar = staticCompositionLocalOf<(String) -> Unit> { {} }
val LocalPip = androidx.compose.runtime.compositionLocalOf { false }
/** False while the user is scrolling: the top and bottom bars slide away for a full-screen view. */
val LocalBarsVisible = androidx.compose.runtime.compositionLocalOf { true }

/** Emitted when the Home tab is tapped while Home is already showing. */
val homeReselect = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

/** Links opened from other apps (VIEW / SEND intents). */
val deepLinks = MutableSharedFlow<String>(extraBufferCapacity = 4)

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selected: ImageVector)

private val TABS = listOf(
    Tab("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Tab("shorts", "Shorts", Icons.Outlined.Bolt, Icons.Filled.Bolt),
    Tab("subscriptions", "Subscription", Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions),
    Tab("music", "Music", Icons.Outlined.MusicNote, Icons.Filled.MusicNote),
    Tab("library", "Library", Icons.Outlined.VideoLibrary, Icons.Filled.VideoLibrary),
)

@Composable
fun ViTubeAppUi(inPip: Boolean) {
    val navController = rememberNavController()
    val nav = remember(navController) { Nav(navController) }
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showSnack: (String) -> Unit = { msg -> scope.launch { snackbarHost.currentSnackbarData?.dismiss(); snackbarHost.showSnackbar(msg) } }
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val onWatch = route == "watch"

    // Full screen while scrolling: scrolling down hides the bars, and they stay hidden (even after
    // scrolling stops) until you scroll back up.
    var barsVisible by remember { mutableStateOf(true) }
    val hideEnabled by androidx.compose.runtime.rememberUpdatedState(route != "shorts" && !onWatch)
    val scrollHider = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (hideEnabled && kotlin.math.abs(available.y) > 1f && kotlin.math.abs(available.y) > kotlin.math.abs(available.x)) {
                    // available.y < 0: content moves up (scrolling down the page).
                    barsVisible = available.y > 0
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    LaunchedEffect(route) { barsVisible = true }

    // Mini player style: a floating video window (drag it anywhere) or the classic bar above the tabs.
    val prefs = remember { com.vitube.app.ViTubeApp.instance.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE) }
    var floating by remember { mutableStateOf(prefs.getBoolean("floatingPlayer", true)) }
    val setFloating: (Boolean) -> Unit = { floating = it; prefs.edit().putBoolean("floatingPlayer", it).apply() }
    // First launch: a short welcome (theme, import, topics).
    val appContext = androidx.compose.ui.platform.LocalContext.current
    var onboarding by remember { mutableStateOf(!Onboarding.done(appContext)) }

    LaunchedEffect(Unit) { PlayerManager.messages.collect { showSnack(it) } }
    LaunchedEffect(Unit) { com.vitube.app.data.KidsGuard.check() }
    LaunchedEffect(Unit) { deepLinks.collect { link -> openLink(link, nav) } }
    LaunchedEffect(Unit) {
        delay(3000)
        if (com.vitube.app.ViTubeApp.instance.settings.value.autoUpdateCheck) com.vitube.app.ViTubeApp.instance.updater.check()
    }
    val libState by com.vitube.app.ViTubeApp.instance.library.state.collectAsStateWithLifecycle()
    val subsCount = libState.subscriptions.size
    LaunchedEffect(subsCount) { delay(1500); com.vitube.app.data.SubscriptionHydrator.run(com.vitube.app.ViTubeApp.instance.library) }

    CompositionLocalProvider(LocalNav provides nav, LocalSnackbar provides showSnack, LocalPip provides inPip, LocalBarsVisible provides barsVisible) {
        UpdateDialog()
        Box(Modifier.fillMaxSize().onSizeChanged { OpenOrigin.windowW = it.width.toFloat(); OpenOrigin.windowH = it.height.toFloat() }) {
        val haze = dev.chrisbanes.haze.rememberHazeState()
        val showBar = !onWatch && !inPip
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHost, Modifier.padding(bottom = if (showBar && barsVisible) 96.dp else 0.dp)) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                NavHost(navController, startDestination = "home", modifier = Modifier.fillMaxSize().hazeSource(haze).nestedScroll(scrollHider)) {
                    composable("home") { HomeScreen() }
                    composable("subscriptions") { SubscriptionsScreen() }
                    composable("explore") { ExploreScreen() }
                    composable("podcasts") { com.vitube.app.ui.screens.PodcastsScreen() }
                    composable("library") { LibraryScreen() }
                    composable("shorts") { com.vitube.app.ui.screens.ShortsScreen() }
                    composable("music") { com.vitube.app.ui.screens.MusicScreen() }
                    composable("downloads") { com.vitube.app.ui.screens.DownloadsScreen() }
                    composable("search?q={q}") { SearchScreen(it.arguments?.getString("q").orEmpty()) }
                    // Opening a video: the player grows in; leaving it shrinks away.
                    composable(
                        "watch",
                        enterTransition = { OpenOrigin.enter() },
                        exitTransition = { androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(220), targetScale = 0.9f) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(220)) },
                        // Leaving the player (back, or the predictive back gesture): it shrinks down toward the mini player.
                        popExitTransition = {
                            androidx.compose.animation.scaleOut(
                                androidx.compose.animation.core.tween(300, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                targetScale = 0.3f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (floating) 0.95f else 0.5f, 0.95f),
                            ) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(300))
                        },
                    ) { WatchScreen() }
                    composable("channel/{id}") { ChannelScreen(Uri.decode(it.arguments?.getString("id").orEmpty())) }
                    composable("playlist/{id}") { PlaylistScreen(it.arguments?.getString("id").orEmpty()) }
                    composable("local/{id}") { LocalPlaylistScreen(it.arguments?.getString("id").orEmpty()) }
                    composable("history") { HistoryScreen() }
                    composable("channels") { ChannelsScreen() }
                    composable("settings") { SettingsScreen() }
                    composable("import") { ImportScreen() }
                    composable("notifications") { com.vitube.app.ui.screens.NotificationsScreen() }
                }
                // Floating, see-through tab bar (the page shows blurred behind it); slides away while scrolling down.
                if (showBar) androidx.compose.animation.AnimatedVisibility(
                    barsVisible,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically { it } + androidx.compose.animation.fadeIn(),
                    exit = slideOutVertically { it } + androidx.compose.animation.fadeOut(),
                ) {
                    Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 12.dp, vertical = 8.dp)) {
                        if (route != "shorts" && !floating) Box(Modifier.padding(bottom = 8.dp)) {
                            MiniPlayer(onExpand = { nav.watch() }, onPopOut = { setFloating(true) })
                        }
                        FloatingTabBar(route, haze) { t, sel ->
                            if (sel) {
                                if (t.route == "home") homeReselect.tryEmit(Unit)
                            } else {
                                navController.navigate(t.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                    }
                }
            }
        }
        if (floating && !onWatch && !inPip && route != "shorts") FloatingPlayer(onExpand = { nav.watch() }, onDock = { setFloating(false) })
        if (onboarding && !inPip) OnboardingScreen(onImport = { onboarding = false; nav.go("import") }, onDone = { onboarding = false })
        val timeUp by com.vitube.app.data.KidsGuard.timeUp.collectAsStateWithLifecycle()
        if (timeUp && !inPip) TimeUpScreen()
        var intro by remember { mutableStateOf(!Intro.shown && !inPip) }
        if (intro) AppIntro(
            com.vitube.app.R.drawable.logo_mark, listOf("Vi" to Color.White, "Tube" to Color(0xFFFF3B47)),
            com.vitube.app.ui.theme.Outfit, listOf(Color(0xFF6D3AE0), Color(0xFFD7357F), Color(0xFFFF4A3D)),
        ) { Intro.shown = true; intro = false }
        }
    }
}

/** Rounded, floating tab bar with a blurred see-through background and a highlight that slides to the selected tab. */
@Composable
private fun FloatingTabBar(route: String?, haze: dev.chrisbanes.haze.HazeState, onTab: (Tab, Boolean) -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    val scheme = MaterialTheme.colorScheme
    val selected = TABS.indexOfFirst { it.route == route }
    val shape = RoundedCornerShape(28.dp)
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().height(66.dp)
            .shadow(14.dp, shape, clip = false)
            .clip(shape)
            .hazeEffect(haze, style = dev.chrisbanes.haze.HazeStyle(
                backgroundColor = scheme.surface,
                tint = dev.chrisbanes.haze.HazeTint(scheme.surfaceContainer.copy(alpha = 0.72f)),
                blurRadius = 24.dp,
            ))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.35f), shape),
    ) {
        val tabW = maxWidth / TABS.size
        val x by androidx.compose.animation.core.animateDpAsState(
            tabW * selected.coerceAtLeast(0),
            androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = 500f), label = "tab",
        )
        // The sliding pill behind the selected tab.
        if (selected >= 0) Box(
            Modifier.offset(x = x).width(tabW).fillMaxHeight().padding(horizontal = 6.dp, vertical = 7.dp)
                .clip(RoundedCornerShape(22.dp)).background(scheme.secondaryContainer.copy(alpha = 0.9f)),
        )
        Row(Modifier.fillMaxSize()) {
            TABS.forEachIndexed { i, t ->
                val sel = i == selected
                val tint by androidx.compose.animation.animateColorAsState(if (sel) scheme.onSecondaryContainer else scheme.onSurfaceVariant, label = "tint")
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = androidx.compose.material3.ripple(bounded = false, radius = 32.dp),
                        ) {
                            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                            onTab(t, sel)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Icon(if (sel) t.selected else t.icon, t.label, tint = tint, modifier = Modifier.size(24.dp))
                    Text(
                        t.label, color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false,
                        overflow = TextOverflow.Clip, modifier = Modifier.padding(top = 2.dp),
                        fontWeight = if (sel) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                    )
                }
            }
        }
    }
}

/** Floating mini player: the video keeps playing in a small window you can drag to any corner while browsing. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun FloatingPlayer(onExpand: () -> Unit, onDock: () -> Unit) {
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    if (now == null) return
    var playing by remember { mutableStateOf(PlayerManager.player.isPlaying) }
    LaunchedEffect(Unit) {
        while (true) {
            val p = PlayerManager.player
            playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED
            delay(400)
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = 208.dp
        val h = 117.dp
        val margin = 12.dp
        val maxX = with(density) { (maxWidth - w - margin).toPx() }
        val maxY = with(density) { (maxHeight - h - margin).toPx() }
        val minX = with(density) { margin.toPx() }
        val minY = with(density) { (margin + 48.dp).toPx() }
        // Starts bottom-right, above the tabs.
        var x by remember { mutableFloatStateOf(maxX) }
        var y by remember { mutableFloatStateOf(maxY - with(density) { 96.dp.toPx() }) }
        val ax by androidx.compose.animation.core.animateFloatAsState(x, label = "x")
        val ay by androidx.compose.animation.core.animateFloatAsState(y, label = "y")
        var dragging by remember { mutableStateOf(false) }
        Surface(
            shape = RoundedCornerShape(12.dp), shadowElevation = 10.dp, color = androidx.compose.ui.graphics.Color.Black,
            modifier = Modifier
                .offset { androidx.compose.ui.unit.IntOffset((if (dragging) x else ax).toInt(), (if (dragging) y else ay).toInt()) }
                .size(w, h)
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            dragging = false
                            // Snap to the nearest side.
                            x = if (x + with(density) { w.toPx() } / 2 < (maxX + minX + with(density) { w.toPx() }) / 2) minX else maxX
                            y = y.coerceIn(minY, maxY)
                        },
                        onDragCancel = { dragging = false },
                    ) { change, amount -> change.consume(); x = (x + amount.x).coerceIn(minX, maxX); y = (y + amount.y).coerceIn(minY, maxY) }
                }
                .clickable(onClick = onExpand),
        ) {
            Box {
                androidx.compose.ui.viewinterop.AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        androidx.media3.ui.PlayerView(ctx).apply {
                            useController = false
                            resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            player = PlayerManager.player
                        }
                    },
                    update = { if (it.player !== PlayerManager.player) it.player = PlayerManager.player },
                    onRelease = { it.player = null },
                )
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.7f)))),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
                ) {
                    val tint = androidx.compose.ui.graphics.Color.White
                    IconButton(onClick = onDock, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.PictureInPictureAlt, "Dock as a bar", tint = tint, modifier = Modifier.size(20.dp)) }
                    IconButton(onClick = { val p = PlayerManager.player; if (p.isPlaying) p.pause() else p.play() }, modifier = Modifier.size(36.dp)) {
                        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", tint = tint)
                    }
                    IconButton(onClick = { PlayerManager.stop() }, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.Close, "Close", tint = tint, modifier = Modifier.size(20.dp)) }
                }
            }
        }
    }
}

/** Opens youtube.com / youtu.be links (or plain text) inside ViTube. */
fun openLink(text: String, nav: Nav) {
    val url = Regex("""https?://\S+""").find(text)?.value ?: text
    YouTube.videoId(url)?.takeIf { url.contains("youtu") }?.let { id ->
        val t = Regex("""[?&](?:t|start)=(\d+)""").find(url)?.groupValues?.get(1)?.toLongOrNull()
        PlayerManager.play(Video(id), startMs = t?.times(1000))
        nav.watch()
        return
    }
    if (url.contains("list=")) YouTube.playlistId(url)?.let { return nav.playlist(it) }
    if (Regex("""youtube\.com/(channel/|@|c/|user/)""").containsMatchIn(url)) {
        val id = YouTube.channelId(url) ?: url
        return nav.channel(id)
    }
    if (text.isNotBlank()) nav.search(text)
}

@Composable
private fun MiniPlayer(onExpand: () -> Unit, onPopOut: () -> Unit) {
    val now by PlayerManager.now.collectAsStateWithLifecycle()
    var playing by remember { mutableStateOf(PlayerManager.player.isPlaying) }
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            val p = PlayerManager.player
            playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED
            progress = if (p.duration > 0) p.currentPosition.toFloat() / p.duration else 0f
            delay(500)
        }
    }
    AnimatedVisibility(now != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
        val v = now?.video ?: return@AnimatedVisibility
        Surface(tonalElevation = 3.dp, shadowElevation = 6.dp, color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(20.dp)) {
            Column {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp), drawStopIndicator = {}, gapSize = 0.dp)
                Row(Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.height(56.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        com.vitube.app.ui.components.VideoThumbImage(v, Modifier.fillMaxSize())
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(v.title.ifBlank { "Loading…" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(v.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    if ((now?.queue?.size ?: 0) > 1) Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton(onClick = onPopOut) { Icon(Icons.Default.PictureInPictureAlt, "Floating player") }
                    IconButton(onClick = { val p = PlayerManager.player; if (p.isPlaying) p.pause() else p.play() }) {
                        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play")
                    }
                    IconButton(onClick = { PlayerManager.stop() }) { Icon(Icons.Default.Close, "Close") }
                }
            }
        }
    }
}


/** Kids profile: today's watch time is used up. A parent can unlock with the PIN. */
@Composable
private fun TimeUpScreen() {
    var asking by remember { mutableStateOf(false) }
    val snackbar = LocalSnackbar.current
    LaunchedEffect(Unit) { PlayerManager.player.pause() }
    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0xFF1E1B4B), androidx.compose.ui.graphics.Color(0xFF0F0F12))))
            .clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Text("🌙", style = MaterialTheme.typography.displayLarge)
            Text("Time's up for today!", style = MaterialTheme.typography.headlineMedium, color = androidx.compose.ui.graphics.Color.White, modifier = Modifier.padding(top = 16.dp))
            Text(
                "You've watched all of today's videos. See you tomorrow!", style = MaterialTheme.typography.bodyLarge,
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 8.dp),
            )
            androidx.compose.material3.OutlinedButton(onClick = { asking = true }, modifier = Modifier.padding(top = 28.dp)) { Text("Parent: unlock with PIN", color = androidx.compose.ui.graphics.Color.White) }
        }
    }
    if (asking) com.vitube.app.ui.screens.PinDialog("Parent PIN", onDismiss = { asking = false }) { pin ->
        val p = com.vitube.app.ViTubeApp.instance.library.activeProfileInfo
        if (p != null && com.vitube.app.data.KidsGuard.pinOk(pin)) { asking = false; com.vitube.app.data.KidsGuard.unlockToday(p.id) } else snackbar("Wrong PIN")
    }
}
