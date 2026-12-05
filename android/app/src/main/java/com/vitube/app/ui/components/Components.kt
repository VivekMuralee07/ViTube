package com.vitube.app.ui.components

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.composed
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Channel
import com.vitube.app.data.Item
import com.vitube.app.data.PlaylistRef
import com.vitube.app.data.Video
import com.vitube.app.ui.LocalNav
import com.vitube.app.ui.LocalSnackbar
import com.vitube.app.ui.theme.BrandGradient
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private val app get() = ViTubeApp.instance

// ───────── thumbnails & avatars ─────────
@Composable
fun Thumbnail(video: Video, modifier: Modifier = Modifier, corner: Dp = 12.dp) {
    val lib by app.library.state.collectAsStateWithLifecycle()
    val progress = lib.progress[video.id]?.let { if (it.durationMs > 0) it.positionMs.toFloat() / it.durationMs else 0f } ?: 0f
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        VideoThumbImage(video, Modifier.fillMaxSize())
        val badge = when {
            video.isLive -> "LIVE"
            video.duration > 0 -> Fmt.duration(video.duration)
            video.isShort -> "SHORT"
            else -> null
        }
        if (badge != null) {
            Text(
                badge,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (video.isLive) Color(0xFFE5484D) else Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        if (progress > 0.02f) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                color = Color(0xFFFF2D55),
                trackColor = Color.White.copy(alpha = 0.35f),
                drawStopIndicator = {},
                gapSize = 0.dp,
            )
        }
    }
}

/** Loads the sharpest available thumbnail, stepping down when a size doesn't exist. */
@Composable
fun VideoThumbImage(video: Video, modifier: Modifier = Modifier) {
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val candidates = remember(video.id, video.thumbnail, settings.hqThumbnails) { video.thumbCandidates(settings.hqThumbnails) }
    var index by remember(candidates) { androidx.compose.runtime.mutableIntStateOf(0) }
    AsyncImage(
        model = candidates[index.coerceAtMost(candidates.lastIndex)],
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
        onError = { if (index < candidates.lastIndex) index++ },
    )
}

@Composable
fun Avatar(url: String?, name: String, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    if (url != null) {
        AsyncImage(
            model = url, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
        )
    } else {
        Box(modifier.size(size).clip(CircleShape).background(Brush.linearGradient(BrandGradient)), contentAlignment = Alignment.Center) {
            Text(name.removePrefix("@").take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value / 2.4f).sp)
        }
    }
}

// ───────── video cards ─────────
fun Video.statsLine(): String = listOf(Fmt.views(views), Fmt.ago(uploadedAt, uploaded)).filter { it.isNotBlank() }.joinToString(" • ")

@Composable
fun VideoCard(video: Video, queue: List<Video> = emptyList(), queueTitle: String? = null, extraMenu: List<MenuAction> = emptyList()) {
    val nav = LocalNav.current
    androidx.compose.runtime.LaunchedEffect(video.id) { com.vitube.app.data.Signals.seen(video.id) }
    val menu = remember { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
    Column(Modifier.fillMaxWidth().fadeInOnce().combinedClickable(onClick = { nav.play(video, queue, queueTitle) }, onLongClick = { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); menu.value = true }).padding(top = 4.dp, bottom = 16.dp)) {
        val previews = com.vitube.app.player.CardPreview.onHome
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).openOrigin()) {
            Thumbnail(video, Modifier.fillMaxWidth().then(if (previews) Modifier.previewTracker(video) else Modifier), corner = 18.dp)
            // Muted preview over the thumbnail once its first frame is ready.
            if (previews && com.vitube.app.player.CardPreview.readyId == video.id) {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx -> android.view.TextureView(ctx).also { com.vitube.app.player.CardPreview.player(ctx).setVideoTextureView(it) } },
                    onRelease = { tv -> com.vitube.app.player.CardPreview.player(tv.context).clearVideoTextureView(tv) },
                    modifier = Modifier.matchParentSize().clip(RoundedCornerShape(18.dp)),
                )
            }
        }
        Row(Modifier.padding(start = 14.dp, top = 10.dp)) {
            if (video.channelId.isNotBlank()) {
                Avatar(video.channelAvatar, video.channelName, 40.dp, Modifier.clickable { nav.channel(video.channelId) })
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(video.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(video.channelName, video.statsLine()).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                )
            }
            VideoMenu(video, extraMenu, menu)
        }
    }
}

@Composable
fun VideoRow(video: Video, queue: List<Video> = emptyList(), queueTitle: String? = null, extraMenu: List<MenuAction> = emptyList(), highlighted: Boolean = false, onClick: (() -> Unit)? = null) {
    val nav = LocalNav.current
    androidx.compose.runtime.LaunchedEffect(video.id) { com.vitube.app.data.Signals.seen(video.id) }
    val menu = remember { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
    Row(
        Modifier
            .fillMaxWidth()
            .fadeInOnce()
            .background(if (highlighted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent)
            .openOrigin()
            .combinedClickable(onClick = { onClick?.invoke() ?: nav.play(video, queue, queueTitle) }, onLongClick = { view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); menu.value = true })
            .padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Thumbnail(video, Modifier.width(164.dp), corner = 14.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp, top = 2.dp)) {
            Text(video.title.ifBlank { "Video ${video.id}" }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (video.channelName.isNotBlank()) {
                Text(video.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
            }
            val stats = video.statsLine()
            if (stats.isNotBlank()) Text(stats, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        VideoMenu(video, extraMenu, menu)
    }
}

data class MenuAction(val label: String, val icon: ImageVector, val action: () -> Unit)

@Composable
fun VideoMenu(video: Video, extra: List<MenuAction> = emptyList(), openState: androidx.compose.runtime.MutableState<Boolean>? = null) {
    val nav = LocalNav.current
    val ownState = remember { mutableStateOf(false) }
    var open by (openState ?: ownState)
    var playlistDialog by remember { mutableStateOf(false) }
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            extra.forEach { a -> DropdownMenuItem(text = { Text(a.label) }, leadingIcon = { Icon(a.icon, null) }, onClick = { open = false; a.action() }) }
            DropdownMenuItem(text = { Text("Play on TV") }, leadingIcon = { Icon(Icons.Default.Tv, null) }, onClick = { open = false; playOnTv(video, 0L, snackbar, nav) })
            DropdownMenuItem(text = { Text("Play next") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null) }, onClick = { open = false; com.vitube.app.player.PlayerManager.playNext(video) })
            DropdownMenuItem(text = { Text("Add to queue") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) }, onClick = { open = false; com.vitube.app.player.PlayerManager.addToQueue(video) })
            DropdownMenuItem(
                text = { Text("Play as music (ViMusic)") },
                leadingIcon = { Icon(Icons.Filled.MusicNote, null) },
                onClick = { open = false; com.vitube.app.ui.ViMusic.play(context, listOf(video), 0, video.title) },
            )
            val inWl = app.library.inWatchLater(video.id)
            DropdownMenuItem(
                text = { Text(if (inWl) "Remove from Watch later" else "Save to Watch later") },
                leadingIcon = { Icon(if (inWl) Icons.Filled.WatchLater else Icons.Outlined.WatchLater, null) },
                onClick = { open = false; val added = app.library.toggleWatchLater(video); snackbar(if (added) "Saved to Watch later" else "Removed from Watch later") },
            )
            DropdownMenuItem(text = { Text("Save to playlist") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) }, onClick = { open = false; playlistDialog = true })
            DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Default.Share, null) }, onClick = { open = false; shareVideo(context, video) })
            DropdownMenuItem(text = { Text("Not interested") }, leadingIcon = { Icon(Icons.Default.VisibilityOff, null) }, onClick = {
                open = false; app.library.hideVideo(video.id); com.vitube.app.data.Signals.notInterested(video)
                com.vitube.app.data.Discover.remove { it.id == video.id }; snackbar("Got it: fewer videos like this")
            })
            if (video.channelName.isNotBlank() || video.channelId.isNotBlank()) DropdownMenuItem(
                text = { Text("Don't recommend channel") }, leadingIcon = { Icon(Icons.Default.Block, null) },
                onClick = {
                    open = false; com.vitube.app.data.Signals.blockChannel(video)
                    val key = com.vitube.app.data.Signals.key(video)
                    com.vitube.app.data.Discover.remove { com.vitube.app.data.Signals.key(it) == key }; snackbar("You won't be recommended ${video.channelName.ifBlank { "this channel" }}") },
            )
            if (video.channelId.isNotBlank()) {
                DropdownMenuItem(text = { Text("Block ${video.channelName.ifBlank { "channel" }}") }, leadingIcon = { Icon(Icons.Default.Block, null) }, onClick = {
                    open = false
                    // In a kids profile the block applies to that profile only.
                    val p = app.library.activeProfileInfo
                    if (p?.kids == true) app.library.updateProfile(p.id) { it.copy(blocked = it.blocked + video.channelId) }
                    else app.settings.update { it.copy(blockedChannels = it.blockedChannels + video.channelId) }
                    snackbar("Channel blocked")
                })
            }
        }
    }
    if (playlistDialog) SaveToPlaylistDialog(video) { playlistDialog = false }
}

/** Sends [video] to the paired ViTube TV (or explains how to pair one). */
fun playOnTv(video: Video, positionMs: Long, snackbar: (String) -> Unit, nav: com.vitube.app.ui.Nav, onPlaying: () -> Unit = {}) {
    if (com.vitube.app.data.TvLink.paired.value == null) {
        snackbar("Pair your TV first: Library → Import & export → ViTube TV")
        nav.go("import")
        return
    }
    snackbar("Sending to your TV…")
    kotlinx.coroutines.MainScope().launch {
        com.vitube.app.data.TvLink.play(video, positionMs).onSuccess { snackbar(it); onPlaying() }.onFailure { snackbar(it.message ?: "Couldn't reach the TV") }
    }
}

fun shareVideo(context: android.content.Context, video: Video, atSeconds: Long? = null) {
    val url = "https://youtu.be/${video.id}" + (atSeconds?.let { "?t=$it" } ?: "")
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, video.title)
    context.startActivity(Intent.createChooser(send, "Share video"))
}

@Composable
fun SaveToPlaylistDialog(video: Video, onDismiss: () -> Unit) {
    val lib by app.library.state.collectAsStateWithLifecycle()
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save to…") },
        text = {
            Column {
                CheckRow("Watch later", lib.watchLater.any { it.id == video.id }) { app.library.toggleWatchLater(video) }
                lib.playlists.forEach { p -> CheckRow(p.title, p.videos.any { it.id == video.id }) { app.library.togglePlaylistVideo(p.id, video) } }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedTextField(newName, { newName = it }, placeholder = { Text("New playlist") }, singleLine = true, modifier = Modifier.weight(1f))
                    IconButton(onClick = { if (newName.isNotBlank()) { app.library.createPlaylist(newName.trim(), listOf(video)); newName = "" } }) { Icon(Icons.Default.Add, "Create") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
fun CheckRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onToggle).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ───────── channels & playlists ─────────
@Composable
fun SubscribeButton(channel: Channel, small: Boolean = false) {
    val lib by app.library.state.collectAsStateWithLifecycle()
    val subscribed = lib.subscriptions.any { it.id == channel.id }
    val snackbar = LocalSnackbar.current
    val (scale, bounce) = rememberBounce()
    val view = androidx.compose.ui.platform.LocalView.current
    val onClick = {
        bounce()
        view.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.CONTEXT_CLICK)
        val now = app.library.toggleSubscription(channel)
        snackbar(if (now) "Subscribed to ${channel.name}" else "Unsubscribed")
    }
    val padding = if (small) PaddingValues(horizontal = 12.dp, vertical = 0.dp) else ButtonDefaults.ContentPadding
    if (subscribed) {
        FilledTonalButton(onClick = onClick, contentPadding = padding, modifier = Modifier.scale(scale)) { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Subscribed") }
    } else {
        Button(onClick = onClick, contentPadding = padding, modifier = Modifier.scale(scale)) { Icon(Icons.Default.NotificationsNone, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Subscribe") }
    }
}

@Composable
fun ChannelRow(channel: Channel) {
    val nav = LocalNav.current
    Row(Modifier.fillMaxWidth().clickable { nav.channel(channel.id) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(channel.avatar, channel.name, 56.dp)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(channel.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (channel.subscribers >= 0) Text("${Fmt.count(channel.subscribers)} subscribers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SubscribeButton(channel, small = true)
    }
}

@Composable
fun PlaylistRow(p: PlaylistRef, onClick: (() -> Unit)? = null) {
    val nav = LocalNav.current
    Row(Modifier.fillMaxWidth().clickable { onClick?.invoke() ?: nav.playlist(p.id) }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(160.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(BrandGradient))) {
            if (p.thumbnail != null) AsyncImage(p.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text(
                if (p.count >= 0) "${p.count} videos" else "Playlist",
                color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(0.78f)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(p.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (p.uploader.isNotBlank()) Text(p.uploader, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ItemView(item: Item, layout: String = "card") {
    when (item) {
        is Item.V -> if (layout == "row") VideoRow(item.video) else VideoCard(item.video)
        is Item.C -> ChannelRow(item.channel)
        is Item.P -> PlaylistRow(item.playlist)
    }
}

/** Removes hidden videos, blocked channels and (optionally) Shorts / watched videos. */
@Composable
fun rememberFilter(): (List<Item>) -> List<Item> {
    val settings by app.settings.state.collectAsStateWithLifecycle()
    val lib by app.library.state.collectAsStateWithLifecycle()
    val profile = lib.profiles.firstOrNull { it.id == lib.activeProfile }
    val kids = profile?.kids == true
    val kidsBlocked = profile?.blocked.orEmpty()
    return { items ->
        val hidden = lib.hiddenVideos.toSet()
        items.filter { item ->
            when (item) {
                is Item.V -> {
                    val v = item.video
                    v.id !in hidden && v.channelId !in settings.blockedChannels && v.channelId !in kidsBlocked &&
                        !((settings.hideShorts || (kids && profile?.hideShorts == true)) && v.isShort) &&
                        !(settings.hideWatched && (lib.progress[v.id]?.let { p -> p.durationMs > 0 && p.positionMs > p.durationMs * 0.9 } == true))
                }
                is Item.C -> item.channel.id !in settings.blockedChannels && item.channel.id !in kidsBlocked
                else -> true
            }
        }
    }
}

@Composable
fun VideoShelf(title: String, videos: List<Video>, onMore: (() -> Unit)? = null, itemWidth: Dp = 220.dp, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    if (videos.isEmpty()) return
    val nav = LocalNav.current
    Column(Modifier.padding(bottom = 12.dp)) {
        if (actionLabel != null && onAction != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionHeader(title, onMore) }
                TextButton(onClick = onAction, modifier = Modifier.padding(top = 8.dp, end = 8.dp)) { Text(actionLabel) }
            }
        } else SectionHeader(title, onMore)
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(videos, key = { it.id }) { v ->
                Column(Modifier.width(itemWidth).clickable { nav.play(v, videos) }) {
                    Thumbnail(v, Modifier.fillMaxWidth(), corner = 10.dp)
                    Text(v.title.ifBlank { v.id }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    Text(v.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, onMore: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (onMore != null) TextButton(onClick = onMore) { Text("View all") }
    }
}

// ───────── states ─────────
@Composable
fun Loading(modifier: Modifier? = null) {
    // Default: placeholder cards in the shape of what's coming (a spinner only when a modifier is given).
    if (modifier == null) Column { repeat(2) { SkeletonCard() } }
    else Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun ErrorState(message: String, onRetry: (() -> Unit)? = null) {
    EmptyState(Icons.Default.ErrorOutline, "Something went wrong", message) {
        if (onRetry != null) Button(onClick = onRetry) { Text("Try again") }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String? = null, actions: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(88.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

/** Calls [onLoadMore] when the list is scrolled near its end. */
@Composable
fun LoadMoreEffect(state: LazyListState, enabled: Boolean, onLoadMore: suspend () -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(state, enabled) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index to state.layoutInfo.totalItemsCount }
            .distinctUntilChanged()
            .collect { (last, total) ->
                if (enabled && !busy && last != null && total > 0 && last >= total - 5) {
                    busy = true
                    scope.launch {
                        try { onLoadMore() } catch (_: Exception) { } finally { busy = false }
                    }
                }
            }
    }
}


/** Reports where this card's thumbnail is, so the one nearest the middle of the screen can preview. */
fun Modifier.previewTracker(video: Video): Modifier = composed {
    val context = androidx.compose.ui.platform.LocalContext.current
    val screenH = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toFloat().coerceAtLeast(1f)
    androidx.compose.runtime.DisposableEffect(video.id) { onDispose { com.vitube.app.player.CardPreview.report(context, video, null) } }
    onGloballyPositioned { c ->
        val b = c.boundsInWindow()
        val fullyShown = b.height >= c.size.height * 0.9f
        com.vitube.app.player.CardPreview.report(context, video, if (fullyShown) kotlin.math.abs(b.center.y - screenH / 2f) / screenH else null)
    }
}

/** Remembers where a video card is on screen when touched, so the player can grow out of it. */
fun Modifier.openOrigin(): Modifier = composed {
    var bounds by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    onGloballyPositioned { bounds = it.boundsInWindow() }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                com.vitube.app.ui.OpenOrigin.set(bounds)
            }
        }
}

/** Cards fade in the first time they appear. */
fun Modifier.fadeInOnce(): Modifier = composed {
    val alpha = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { alpha.animateTo(1f, androidx.compose.animation.core.tween(260)) }
    graphicsLayer { this.alpha = alpha.value }
}
