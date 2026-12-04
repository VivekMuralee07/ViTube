package com.vitube.tv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.data.Codec
import com.vitube.app.player.DashBuilder
import com.vitube.app.player.YouTubeDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Muted preview inside a selected card: a small (≤480p, H.264) clip from about a quarter of the
 * way into the video. One preview at a time; it never runs while a video is playing.
 */
@OptIn(UnstableApi::class)
object PreviewPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var job: Job? = null
    /** The video being previewed (set as soon as one is requested). */
    var currentId: String? = null
        private set
    /** The video whose first frame is on screen (cards show the preview only then). */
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

    fun start(context: Context, video: Video) {
        if (video.isLive || video.isShort || video.id == currentId) return
        if (TvPlayer.now.value != null) return
        stop()
        currentId = video.id
        val p = player(context)
        job = scope.launch {
            runCatching {
                val info = YouTube.stream(video.id)
                val stream = DashBuilder.pickVideo(info, Codec.H264, 480) ?: return@launch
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

    /** Stops the preview only if it's for [id] (a card losing focus). */
    fun stopIf(id: String) { if (currentId == id) stop() }
}
