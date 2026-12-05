package com.vitube.app.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Codec
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Muted previews on Home: the video card nearest the middle of the screen plays a small
 * (≤360p, H.264) clip from about a quarter of the way in, once scrolling has settled.
 * One preview at a time, never while a video is playing, and only on Wi-Fi unless set to "Always".
 */
@OptIn(UnstableApi::class)
object CardPreview {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var job: Job? = null
    private var pending: Job? = null

    /** Cards report how far their centre is from the middle of the screen (px); the closest wins. */
    private val distances = HashMap<String, Pair<Video, Float>>()

    /** True while Home is on screen (previews only play there). */
    var onHome by mutableStateOf(false)

    /** The video whose preview is playing (cards show the picture once [readyId] matches). */
    var currentId by mutableStateOf<String?>(null)
        private set
    var readyId by mutableStateOf<String?>(null)
        private set

    fun player(context: Context): ExoPlayer = player ?: ExoPlayer.Builder(context.applicationContext).build().also { p ->
        p.volume = 0f
        p.repeatMode = Player.REPEAT_MODE_ONE
        p.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { readyId = currentId }
        })
        player = p
    }

    private fun allowed(context: Context): Boolean {
        val mode = ViTubeApp.instance.settings.value.previews
        if (mode == 0) return false
        if (PlayerManager.now.value != null) return false
        if (mode == 2) return true
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return !cm.isActiveNetworkMetered && !caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    /** A card moved: [distance] from the screen's middle, or null when it's off screen. */
    fun report(context: Context, video: Video, distance: Float?) {
        if (distance == null) distances.remove(video.id) else distances[video.id] = video to distance
        if (distance == null && currentId == video.id) stop()
        pending?.cancel()
        pending = scope.launch {
            delay(900) // wait for scrolling to settle
            val best = distances.values.filter { it.second < 0.2f }.minByOrNull { it.second }?.first
            if (best == null) { stop(); return@launch }
            if (best.id != currentId) start(context, best)
        }
    }

    private fun start(context: Context, video: Video) {
        if (video.isLive || video.isShort || !allowed(context)) return
        stop()
        currentId = video.id
        val p = player(context)
        job = scope.launch {
            runCatching {
                val info = YouTube.stream(video.id)
                val stream = DashBuilder.pickVideo(info, Codec.H264, 360) ?: return@launch
                if (currentId != video.id) return@launch
                val dur = info.duration * 1000
                val start = if (dur > 60_000) (dur / 4).coerceAtMost(10 * 60_000L) else 0L
                p.setMediaSource(ProgressiveMediaSource.Factory(YouTubeDataSource.factory()).createMediaSource(MediaItem.fromUri(stream.content)), start)
                p.prepare()
                p.playWhenReady = true
            }
        }
    }

    fun stop() {
        job?.cancel(); job = null
        currentId = null; readyId = null
        player?.run { stop(); clearMediaItems() }
    }

    /** Leaving Home (or opening a video): no previews. */
    fun reset() { pending?.cancel(); distances.clear(); stop() }
}
