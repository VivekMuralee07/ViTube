package com.vitube.tv.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.vitube.app.data.Codec
import com.vitube.app.data.Item
import com.vitube.app.data.SponsorSegment
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.player.DashBuilder
import com.vitube.app.player.YouTubeDataSource
import com.vitube.tv.TvApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.ByteArrayInputStream

data class TvNow(
    val video: Video,
    val queue: List<Video> = emptyList(),
    val info: StreamInfo? = null,
    val related: List<Video> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val qualities: List<Int> = emptyList(),
    val quality: Int = 0,
    /** Music mode: audio only, with artwork and lyrics on screen. */
    val audioOnly: Boolean = false,
    val chapters: List<com.vitube.app.data.Chapter> = emptyList(),
)

/** The TV's video player: DASH up to 4K, captions, resume, SponsorBlock and autoplay. */
@OptIn(UnstableApi::class)
object TvPlayer {
    private lateinit var app: TvApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var player: ExoPlayer
        private set
    private val _now = MutableStateFlow<TvNow?>(null)
    val now: StateFlow<TvNow?> = _now
    /** Short messages for the screen ("Skipped sponsor", "Up next: …"). */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    private var loadJob: Job? = null
    private var tickJob: Job? = null
    private var segments: List<SponsorSegment> = emptyList()
    private val skipped = mutableSetOf<String>()
    private var retries = 0
    private val SB_SKIP = setOf("sponsor", "selfpromo", "interaction", "music_offtopic")

    fun init(context: Context) {
        if (::player.isInitialized) return
        app = context.applicationContext as TvApp
        player = ExoPlayer.Builder(app)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000)
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 60_000, 1_000, 2_500).build())
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) onEnded() }
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                _captions.value = cueGroup.cues.mapNotNull { it.text?.toString()?.trim()?.takeIf { t -> t.isNotEmpty() } }.joinToString("\n")
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) startTicker() }
            override fun onPlayerError(error: PlaybackException) {
                val cur = _now.value ?: return
                if (retries < 3) {
                    retries++
                    val pos = player.currentPosition
                    scope.launch { delay(1500L * retries); if (_now.value?.video?.id == cur.video.id) load(cur.video, pos, force = true) }
                } else _now.value = cur.copy(error = error.localizedMessage ?: "Playback error", loading = false)
            }
        })
    }

    fun play(video: Video, queue: List<Video> = emptyList(), startMs: Long? = null, audioOnly: Boolean = false) {
        PreviewPlayer.stop()
        autoplayCancelledFor = null
        saveProgress()
        retries = 0
        _now.value = TvNow(video, queue = queue, audioOnly = audioOnly)
        load(video, startMs?.takeIf { it > 0 })
    }

    fun stop() {
        saveProgress()
        loadJob?.cancel()
        player.stop()
        player.clearMediaItems()
        _now.value = null
    }

    private fun isMusic(info: StreamInfo?, v: Video) = info?.category.equals("Music", true) || v.channelName.endsWith(" - Topic")

    private fun load(video: Video, startMs: Long?, force: Boolean = false, quality: Int? = null) {
        loadJob?.cancel()
        segments = emptyList(); skipped.clear()
        loadJob = scope.launch {
            try {
                val info = YouTube.stream(video.id, force)
                val full = with(YouTube) { info.toVideo() }
                val d = app.store.data
                val qualities = DashBuilder.qualities(info)
                // Separate cap on a mobile hotspot (metered network) to save data.
                val wanted = quality ?: if (isMetered()) d.maxQualityMetered else d.maxQuality
                val q = resolveQuality(wanted, qualities, info)
                val related = YouTube.related(info).filterIsInstance<Item.V>().map { it.video }.filterNot { it.isShort }
                val audioOnly = _now.value?.audioOnly == true
                _now.value = (_now.value ?: TvNow(full)).copy(video = full, info = info, related = related, loading = false, error = null, qualities = qualities, quality = q, chapters = YouTube.chapters(info))
                val src = withContext(Dispatchers.Default) { source(info, full, q, audioOnly) } ?: error("No playable stream found")
                // Opening a video starts it from the beginning; "Resume" passes the saved position.
                val start = startMs ?: 0L
                player.setMediaSource(src, start)
                applyTracks(q > 0)
                player.prepare()
                player.play()
                if (audioOnly) app.store.edit { s -> s.copy(musicHistory = (listOf(full) + s.musicHistory.filterNot { it.id == full.id }).take(200)) }
                else app.store.addHistory(full)
                if (d.sponsorBlock) scope.launch { segments = runCatching { app.community.sponsorSegments(full.id, SB_SKIP) }.getOrDefault(emptyList()) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Errors (not just exceptions) end up here too, so a problem shows a message instead of closing the app.
                _now.value = _now.value?.copy(loading = false, error = "Couldn't play this video: " + (e.message ?: e.javaClass.simpleName))
            }
        }
    }

    private fun source(info: StreamInfo, video: Video, quality: Int, audioOnly: Boolean): MediaSource? {
        val ds = YouTubeDataSource.factory()
        val item = MediaItem.Builder().setMediaId(video.id).setUri(Uri.parse(video.url))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(video.title).setArtist(video.channelName).build())
        if (audioOnly) {
            // Music mode: only the best audio stream.
            DashBuilder.build(info, Codec.AUTO, audioOnly = true, bestAudioOnly = true)?.let { xml ->
                val manifest = DashManifestParser().parse(Uri.parse("https://vitube.local/${video.id}.mpd"), ByteArrayInputStream(xml.toByteArray()))
                return DashMediaSource.Factory(ds).createMediaSource(manifest, item.setMimeType(MimeTypes.APPLICATION_MPD).build())
            }
            DashBuilder.pickAudio(info)?.let { return ProgressiveMediaSource.Factory(ds).createMediaSource(item.setUri(it.content).build()) }
        }
        if (video.isLive && !info.hlsUrl.isNullOrBlank()) return HlsMediaSource.Factory(ds).createMediaSource(item.setUri(info.hlsUrl).setMimeType(MimeTypes.APPLICATION_M3U8).build())
        DashBuilder.build(info, bestCodec, false, if (quality > 0) quality else Int.MAX_VALUE)?.let { xml ->
            val manifest = DashManifestParser().parse(Uri.parse("https://vitube.local/${video.id}.mpd"), ByteArrayInputStream(xml.toByteArray()))
            return DashMediaSource.Factory(ds).createMediaSource(manifest, item.setMimeType(MimeTypes.APPLICATION_MPD).build())
        }
        if (!info.hlsUrl.isNullOrBlank()) return HlsMediaSource.Factory(ds).createMediaSource(item.setUri(info.hlsUrl).setMimeType(MimeTypes.APPLICATION_M3U8).build())
        val muxed = info.videoStreams.filter { it.isUrl }.maxByOrNull { it.height } ?: return null
        return ProgressiveMediaSource.Factory(ds).createMediaSource(item.setUri(muxed.content).build())
    }

    /**
     * The video codec this TV decodes in hardware, best first (AV1 → VP9 → H.264). 1440p, 4K and HDR on
     * YouTube are VP9 / AV1 only; software decoding them would stutter, so only hardware ones count.
     */
    val bestCodec: Codec by lazy {
        val decoders = runCatching { android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder } }.getOrDefault(emptyList())
        fun hw(mime: String) = decoders.any { d ->
            d.supportedTypes.any { it.equals(mime, true) } &&
                (if (android.os.Build.VERSION.SDK_INT >= 29) d.isHardwareAccelerated else !d.name.startsWith("OMX.google") && !d.name.startsWith("c2.android"))
        }
        when { hw("video/av01") -> Codec.AV1; hw("video/x-vnd.on2.vp9") -> Codec.VP9; else -> Codec.H264 }
    }

    private fun isMetered(): Boolean = runCatching {
        (app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered
    }.getOrDefault(false)

    /** Audio languages of the current video (dubbed tracks), with the one playing marked. */
    fun audioTracks(): List<Triple<String, androidx.media3.common.Tracks.Group, Boolean>> =
        player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.mapIndexed { i, g ->
            val f = g.getTrackFormat(0)
            val name = f.label ?: f.language?.let { java.util.Locale.forLanguageTag(it).displayLanguage } ?: "Track ${i + 1}"
            Triple(name, g, g.isSelected)
        }.distinctBy { it.first }

    fun selectAudio(group: androidx.media3.common.Tracks.Group) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
    }

    fun applyTracks(forceHighest: Boolean = (_now.value?.quality ?: 0) > 0) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setForceHighestSupportedBitrate(forceHighest)
            .setPreferredTextLanguage("en")
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !app.store.data.captions)
            .build()
    }

    fun setCaptions(on: Boolean) {
        app.store.edit { it.copy(captions = on) }
        applyTracks()
    }

    /** Switches quality (0 = Auto) and keeps playing from the same position. */
    fun setQuality(q: Int) {
        val cur = _now.value ?: return
        load(cur.video, player.currentPosition, quality = q)
    }

    /** Quality to use for a wanted setting (0 = Auto; 1080p Enhanced falls back to plain 1080p or lower if the video has no such stream). */
    private fun resolveQuality(wanted: Int, qualities: List<Int>, info: org.schabi.newpipe.extractor.stream.StreamInfo): Int = when {
        wanted <= 0 -> 0
        wanted == DashBuilder.ENHANCED_1080 && DashBuilder.enhanced1080(info) != null -> DashBuilder.ENHANCED_1080
        else -> { val cap = if (wanted == DashBuilder.ENHANCED_1080) 1080 else wanted; qualities.firstOrNull { it <= cap } ?: qualities.lastOrNull() ?: 0 }
    }

    /** 1080p Enhanced: the highest-bitrate 1080p stream this TV decodes in hardware, always at full quality (no dropping). */
    fun hasEnhanced(): Boolean = _now.value?.info?.let { DashBuilder.enhanced1080(it) } != null

    fun qualityLabel(q: Int) = when {
        q <= 0 -> "Auto"
        q == DashBuilder.ENHANCED_1080 -> "1080p Enhanced"
        else -> "${q}p"
    }

    fun nextVideo(): Video? {
        val cur = _now.value ?: return null
        val i = cur.queue.indexOfFirst { it.id == cur.video.id }
        if (i >= 0 && i + 1 < cur.queue.size) return cur.queue[i + 1]
        val d = app.store.data
        val recent = (if (cur.audioOnly) d.musicHistory.take(50).map { it.id } else d.history.take(50).map { it.video.id }).toSet()
        return cur.related.firstOrNull { it.id !in recent && !it.isLive } ?: cur.related.firstOrNull()
    }

    fun next() { val cur = _now.value; nextVideo()?.let { play(it, cur?.queue.orEmpty(), audioOnly = cur?.audioOnly == true) } }

    fun previous() {
        if (player.currentPosition > 5000) return player.seekTo(0)
        val cur = _now.value ?: return
        val i = cur.queue.indexOfFirst { it.id == cur.video.id }
        if (i > 0) play(cur.queue[i - 1], cur.queue, audioOnly = cur.audioOnly) else player.seekTo(0)
    }

    private val _captions = kotlinx.coroutines.flow.MutableStateFlow("")
    /** Current caption text (drawn by the player screen: smaller and centred). */
    val captions: kotlinx.coroutines.flow.StateFlow<String> = _captions

    /** "Cancel" on the Up next card: this video won't move on by itself. */
    var autoplayCancelledFor: String? = null

    private fun onEnded() {
        val cur = _now.value ?: return
        if (autoplayCancelledFor == cur.video.id) return
        if (player.duration > 0) app.store.setProgress(cur.video.id, player.duration, player.duration)
        if (app.store.data.autoplay || cur.audioOnly) nextVideo()?.let { n -> messages.tryEmit("Up next: ${n.title}"); play(n, cur.queue, audioOnly = cur.audioOnly) }
    }

    fun saveProgress() {
        if (!::player.isInitialized) return
        val cur = _now.value ?: return
        val dur = player.duration; val pos = player.currentPosition
        if (dur > 0 && pos > 3000 && !cur.video.isLive && !isMusic(cur.info, cur.video)) app.store.setProgress(cur.video.id, pos, dur)
    }

    private fun startTicker() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            var n = 0
            while (isActive && player.isPlaying) {
                val pos = player.currentPosition / 1000.0
                segments.firstOrNull { pos >= it.start && pos < it.end - 0.3 && it.uuid !in skipped }?.let { s ->
                    skipped += s.uuid
                    player.seekTo((s.end * 1000).toLong())
                    messages.tryEmit("Skipped ${s.category.replace('_', ' ')}")
                }
                if (++n % 20 == 0) saveProgress()
                delay(250)
            }
        }
    }
}
