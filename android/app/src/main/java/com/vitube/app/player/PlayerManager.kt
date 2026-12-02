package com.vitube.app.player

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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.vitube.app.ViTubeApp
import com.vitube.app.data.Chapter
import com.vitube.app.data.Item
import com.vitube.app.data.SponsorSegment
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.data.YouTube.toVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.ByteArrayInputStream

data class NowPlaying(
    val video: Video,
    val info: StreamInfo? = null,
    val related: List<Item> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val segments: List<SponsorSegment> = emptyList(),
    val queue: List<Video> = emptyList(),
    val queueTitle: String? = null,
    val queueIndex: Int = -1,
    val loading: Boolean = true,
    val error: String? = null,
    /** Available video qualities (short side in pixels, e.g. 1080), highest first. */
    val qualities: List<Int> = emptyList(),
    /** Selected quality; 0 = automatic. */
    val quality: Int = 0,
    /** Played as a Short (looping, normal speed) — set by the Shorts tab. */
    val asShort: Boolean = false,
    /** Audio only (Music tab) — no video stream is downloaded. */
    val audioOnly: Boolean = false,
    /** How the stream is delivered, for Stats for nerds. */
    val sourceKind: String = "",
    /** Set while waiting to retry after a network error. */
    val retrying: Boolean = false,
    /** A song (YouTube category Music or an auto-generated "- Topic" channel): always starts from the beginning. */
    val music: Boolean = false,
)

/** Single app-wide player (shared by the watch screen, mini player and the media notification). */
@OptIn(UnstableApi::class)
object PlayerManager {
    private lateinit var appContext: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val app get() = appContext as ViTubeApp

    private val _now = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = _now
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    lateinit var player: ExoPlayer
        private set

    private var loadJob: Job? = null
    private var retries = 0
    private const val MAX_RETRIES = 8
    private val NETWORK_ERRORS = setOf(
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        PlaybackException.ERROR_CODE_TIMEOUT,
    )
    private var tickJob: Job? = null
    private val skipped = mutableSetOf<String>()
    private var recordedHistory = false
    var sleepAtEnd = false
        private set

    // ───────── sleep timer ─────────
    private var sleepDeadline: Long? = null      // SystemClock.elapsedRealtime() deadline
    private var sleepChapterEndMs: Long? = null  // stop when playback reaches this position
    private var remindedDay = -1
    private val _sleepLabel = MutableStateFlow<String?>(null)
    /** Human-readable sleep timer state for the UI (null = off). */
    val sleepLabel: StateFlow<String?> = _sleepLabel

    fun sleepIn(minutes: Int) {
        cancelSleep()
        sleepDeadline = android.os.SystemClock.elapsedRealtime() + minutes * 60_000L
        _sleepLabel.value = "$minutes min"
        _messages.tryEmit("Sleep timer: $minutes minutes")
        startTicker()
    }

    fun sleepAtChapterEnd(): Boolean {
        val cur = _now.value ?: return false
        val pos = player.currentPosition
        val next = cur.chapters.map { it.startSec * 1000L }.filter { it > pos + 1000 }.minOrNull() ?: return false
        cancelSleep()
        sleepChapterEndMs = next
        _sleepLabel.value = "End of chapter"
        _messages.tryEmit("Will stop at the end of this chapter")
        return true
    }

    fun sleepAtVideoEnd() {
        cancelSleep()
        sleepAtEnd = true
        _sleepLabel.value = "End of video"
        _messages.tryEmit("Will stop at the end of this video")
    }

    fun cancelSleep() {
        sleepDeadline = null
        sleepChapterEndMs = null
        sleepAtEnd = false
        _sleepLabel.value = null
        if (::player.isInitialized) player.volume = 1f
    }

    private fun checkSleep() {
        val fade = app.settings.value.sleepFade
        sleepDeadline?.let { deadline ->
            val left = deadline - android.os.SystemClock.elapsedRealtime()
            if (left <= 0) stopForSleep() else if (fade && left < 10_000) player.volume = left / 10_000f
        }
        sleepChapterEndMs?.let { end ->
            val left = end - player.currentPosition
            if (left <= 300) stopForSleep() else if (fade && left < 5_000) player.volume = left / 5_000f
        }
        if (sleepAtEnd && fade && player.duration > 0) {
            val left = player.duration - player.currentPosition
            if (left in 1 until 5_000) player.volume = left / 5_000f
        }
        // Bedtime reminder (once a day, within 3 hours after the chosen time)
        val bedtime = app.settings.value.bedtime
        if (bedtime >= 0) {
            val cal = java.util.Calendar.getInstance()
            val minutes = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
            val since = (minutes - bedtime + 1440) % 1440
            val day = cal.get(java.util.Calendar.DAY_OF_YEAR)
            if (since < 180 && remindedDay != day) {
                remindedDay = day
                _messages.tryEmit("It's past your bedtime (%02d:%02d) — set a sleep timer from the video's Sleep button".format(bedtime / 60, bedtime % 60))
            }
        }
    }

    private fun stopForSleep() {
        player.pause()
        cancelSleep()
        _messages.tryEmit("Sleep timer: paused. Good night!")
    }
    /** Quality picked by the user during this session (null = use the default from settings). */
    private var sessionQuality: Int? = null

    fun init(context: Context) {
        if (::player.isInitialized) return
        appContext = context.applicationContext
        player = ExoPlayer.Builder(appContext)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            // Start playing after 0.75 s of buffer (default 2.5 s) so videos and Shorts start almost at once.
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 50_000, 750, 2_000)
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .build(),
            )
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) onEnded()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    retries = 0
                    _now.value?.takeIf { it.retrying }?.let { _now.value = it.copy(retrying = false) }
                    recordHistory()
                    startTicker()
                } else saveProgress()
            }

            override fun onPlayerError(error: PlaybackException) {
                val cur = _now.value ?: return
                val network = error.errorCode in NETWORK_ERRORS
                val expired = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                if ((network || expired) && retries < MAX_RETRIES) {
                    // Keep trying until it plays again: wait a little longer each time.
                    retries++
                    val pos = player.currentPosition
                    _now.value = cur.copy(retrying = true)
                    _messages.tryEmit(if (network) "Connection lost, retrying…" else "Refreshing the stream…")
                    scope.launch {
                        delay(minOf(30_000L, 1_000L shl retries))
                        val now = _now.value ?: return@launch
                        if (now.video.id != cur.video.id) return@launch
                        load(cur.video, pos, force = expired || retries > 2, keepRetries = true)
                    }
                } else {
                    _now.value = cur.copy(error = error.localizedMessage ?: "Playback error", loading = false, retrying = false)
                }
            }
        })
    }

    // ───────── public API ─────────
    fun play(
        video: Video,
        queue: List<Video> = emptyList(),
        queueTitle: String? = null,
        startMs: Long? = null,
        asShort: Boolean = false,
        audioOnly: Boolean = false,
    ) {
        // ViTube always plays video now; audio-only listening lives in the ViMusic app.
        @Suppress("NAME_SHADOWING") val audioOnly = false
        if (com.vitube.app.data.KidsGuard.check()) { _messages.tryEmit("Today's watch time is used up"); return }
        val cur = _now.value
        if (cur?.video?.id == video.id && cur.error == null && cur.audioOnly == audioOnly) {
            startMs?.let { player.seekTo(it) }
            player.play()
            return
        }
        saveProgress()
        retries = 0
        // Shorts: cut the previous one off right away (its thumbnail shows until the new one starts).
        if (asShort) player.stop()
        val idx = queue.indexOfFirst { it.id == video.id }
        _now.value = NowPlaying(video, queue = queue, queueTitle = queueTitle, queueIndex = idx, asShort = asShort, audioOnly = audioOnly)
        load(video, startMs)
    }

    /** Fetches stream details in the background so these videos start without waiting (used by Shorts). */
    fun prefetch(videos: List<Video>) {
        scope.launch { videos.forEach { v -> runCatching { YouTube.stream(v.id) } } }
    }

    /** Plays a downloaded file — no network needed. */
    fun playOffline(item: com.vitube.app.data.DownloadItem) {
        val uri = item.uri ?: return
        saveProgress()
        loadJob?.cancel()
        retries = 0
        _now.value = NowPlaying(item.video, loading = false, audioOnly = item.audioOnly, sourceKind = "Downloaded file (${item.label})")
        val media = MediaItem.Builder()
            .setMediaId(item.video.id)
            .setUri(Uri.parse(uri))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.video.title).setArtist(item.video.channelName).setArtworkUri(Uri.parse(item.video.thumb)).build())
            .build()
        val source = ProgressiveMediaSource.Factory(androidx.media3.datasource.DefaultDataSource.Factory(appContext)).createMediaSource(media)
        val p = app.library.data.progress[item.video.id]
        val start = if (p != null && !isMusic(null, item.video.channelName) && p.positionMs > 10_000 && p.positionMs < p.durationMs - 20_000) p.positionMs else 0L
        player.setMediaSource(source, start)
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.prepare()
        player.play()
    }

    /** Keep playing the current Short as a normal video (Shorts tab → watch page). */
    fun leaveShortsMode() {
        val cur = _now.value ?: return
        _now.value = cur.copy(asShort = false, video = cur.video.copy(isShort = false))
        player.repeatMode = Player.REPEAT_MODE_OFF
    }

    fun playQueue(list: List<Video>, index: Int, title: String?, audioOnly: Boolean = false) {
        if (list.isEmpty()) return
        play(list[index.coerceIn(list.indices)], list, title, audioOnly = audioOnly)
    }

    /** Song radio: YouTube's mix of similar music, played as audio. */
    fun startRadio(seed: Video) {
        _messages.tryEmit("Starting radio for “${seed.title}”…")
        scope.launch {
            val list = runCatching { YouTube.radio(seed.id) }.getOrDefault(emptyList())
            val queue = (listOf(seed) + list.filterNot { it.id == seed.id }).distinctBy { it.id }
            play(seed, queue, "Radio · ${seed.title}")
        }
    }

    fun next() {
        val n = nextVideo() ?: return
        val cur = _now.value
        play(n, cur?.queue.orEmpty(), cur?.queueTitle, audioOnly = cur?.audioOnly == true)
    }

    // ───────── queue editing ─────────
    /** The queue as a list that always contains what's playing (a single video gets a one-item queue). */
    private fun editableQueue(cur: NowPlaying): Pair<MutableList<Video>, Int> {
        if (cur.queue.isNotEmpty() && cur.queueIndex in cur.queue.indices) return cur.queue.toMutableList() to cur.queueIndex
        return mutableListOf(cur.video) to 0
    }

    /** Plays [v] right after the current video (or now, if nothing is playing). */
    fun playNext(v: Video) {
        val cur = _now.value ?: return play(v)
        val (q, idx) = editableQueue(cur)
        val keep = q.withIndex().filter { (i, x) -> x.id != v.id || i == idx }.map { it.value }.toMutableList()
        val ci = keep.indexOfFirst { it.id == cur.video.id }.coerceAtLeast(0)
        keep.add(ci + 1, v)
        _now.value = cur.copy(queue = keep, queueIndex = ci, queueTitle = cur.queueTitle ?: "Queue")
        _messages.tryEmit("Plays next: ${v.title}")
    }

    /** Adds [v] to the end of the queue (or plays it, if nothing is playing). */
    fun addToQueue(v: Video) {
        val cur = _now.value ?: return play(v)
        val (q, idx) = editableQueue(cur)
        val keep = q.withIndex().filter { (i, x) -> x.id != v.id || i == idx }.map { it.value }.toMutableList()
        keep.add(v)
        _now.value = cur.copy(queue = keep, queueIndex = keep.indexOfFirst { it.id == cur.video.id }.coerceAtLeast(0), queueTitle = cur.queueTitle ?: "Queue")
        _messages.tryEmit("Added to queue · ${keep.size} videos")
    }

    fun removeFromQueue(i: Int) {
        val cur = _now.value ?: return
        if (i == cur.queueIndex || i !in cur.queue.indices) return
        val q = cur.queue.filterIndexed { j, _ -> j != i }
        _now.value = cur.copy(queue = q, queueIndex = if (i < cur.queueIndex) cur.queueIndex - 1 else cur.queueIndex)
    }

    fun moveInQueue(from: Int, to: Int) {
        val cur = _now.value ?: return
        if (from !in cur.queue.indices || to !in cur.queue.indices) return
        val q = cur.queue.toMutableList().apply { add(to, removeAt(from)) }
        _now.value = cur.copy(queue = q, queueIndex = q.indexOfFirst { it.id == cur.video.id })
    }

    /** Keeps only what's playing. */
    fun clearQueue() {
        val cur = _now.value ?: return
        _now.value = cur.copy(queue = emptyList(), queueIndex = -1, queueTitle = null)
        _messages.tryEmit("Queue cleared")
    }

    fun previous() {
        if (player.currentPosition > 5000) return player.seekTo(0)
        val cur = _now.value ?: return
        if (cur.queueIndex > 0) play(cur.queue[cur.queueIndex - 1], cur.queue, cur.queueTitle, audioOnly = cur.audioOnly)
        else player.seekTo(0)
    }

    fun stop() {
        saveProgress()
        loadJob?.cancel()
        player.stop()
        player.clearMediaItems()
        _now.value = null
    }

    fun reload() {
        val cur = _now.value ?: return
        load(cur.video, player.currentPosition.takeIf { it > 0 }, force = true)
    }

    fun nextVideo(): Video? {
        val cur = _now.value ?: return null
        if (cur.queue.isNotEmpty() && cur.queueIndex in cur.queue.indices) {
            return cur.queue.getOrNull(cur.queueIndex + 1)
        }
        val recent = app.library.data.history.take(50).map { it.video.id }.toSet()
        val candidates = cur.related.filterIsInstance<Item.V>().map { it.video }.filter { !it.isShort && !it.isLive }
        return candidates.firstOrNull { it.id !in recent } ?: candidates.firstOrNull()
    }

    // ───────── loading ─────────
    private fun load(video: Video, startMs: Long?, force: Boolean = false, keepRetries: Boolean = false) {
        loadJob?.cancel()
        if (!keepRetries) retries = 0
        skipped.clear()
        recordedHistory = false
        loadJob = scope.launch {
            val settings = app.settings.value
            try {
                val info = YouTube.stream(video.id, force)
                val base = _now.value ?: NowPlaying(video)
                val full = info.toVideo().let { if (base.asShort) it.copy(isShort = true) else it }
                _now.value = base.copy(
                    video = full,
                    info = info,
                    related = YouTube.related(info),
                    chapters = YouTube.chapters(info),
                    loading = false,
                    error = null,
                    music = isMusic(info.category, full.channelName),
                )
                val qualities = DashBuilder.qualities(info)
                val wanted = sessionQuality ?: settings.maxQuality
                // Fixed quality: the best stream not above the wanted one (or the lowest available).
                val quality = resolveQuality(wanted, qualities, info)
                _now.value = _now.value?.copy(qualities = qualities, quality = quality)
                val audioOnly = base.audioOnly
                val (source, kind) = withContext(Dispatchers.Default) { buildSource(info, full, settings.codec, audioOnly, quality) }
                    ?: error("No playable stream found")
                _now.value = _now.value?.copy(sourceKind = kind)
                var start = startMs ?: 0L
                if (startMs == null && settings.resume && !full.isShort && _now.value?.music != true) {
                    app.library.data.progress[video.id]?.let { p ->
                        if (p.positionMs > 10_000 && p.positionMs < p.durationMs - 20_000) start = p.positionMs
                    }
                }
                player.setMediaSource(source, start)
                player.playbackParameters = player.playbackParameters.withSpeed(if (full.isShort) 1f else settings.speed)
                // Shorts tab: play once, then the tab moves on to the next short. Shorts opened elsewhere loop.
                player.repeatMode = if (base.asShort) Player.REPEAT_MODE_OFF else if (full.isShort) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                applyTrackPreferences(forceHighest = quality > 0)
                player.prepare()
                player.play()
                if (settings.sponsorBlock && !full.isShort) loadSegments(full.id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _now.value = (_now.value ?: NowPlaying(video)).copy(loading = false, error = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /**
     * Quality limits are applied by only putting allowed streams in the manifest, so here we
     * just tell ExoPlayer to take the best one straight away for a fixed quality (instead of
     * starting low and climbing), or to adapt freely in Auto mode.
     */
    fun applyTrackPreferences(forceHighest: Boolean = (_now.value?.quality ?: 0) > 0) {
        val s = app.settings.value
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .clearVideoSizeConstraints()
            .setForceHighestSupportedBitrate(forceHighest)
            .setPreferredAudioLanguage(null)
            .setPreferredTextLanguage("en")
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !s.captions)
            .build()
    }

    /** Picks the stream quality to use for a wanted setting (0 = Auto, ENHANCED_1080 = 1080p Enhanced). */
    private fun resolveQuality(wanted: Int, qualities: List<Int>, info: StreamInfo): Int = when {
        wanted <= 0 -> 0
        wanted == DashBuilder.ENHANCED_1080 && DashBuilder.enhanced1080(info) != null -> DashBuilder.ENHANCED_1080
        else -> {
            val cap = if (wanted == DashBuilder.ENHANCED_1080) 1080 else wanted
            qualities.firstOrNull { it <= cap } ?: qualities.lastOrNull() ?: 0
        }
    }

    fun qualityLabel(q: Int) = when (q) {
        0 -> "Auto"
        DashBuilder.ENHANCED_1080 -> "1080p Enhanced"
        else -> "${q}p"
    }

    /** Switch quality (0 = Auto) and keep playing from the same position. */
    fun setQuality(quality: Int) {
        sessionQuality = quality
        val cur = _now.value ?: return
        val info = cur.info ?: return
        val pos = player.currentPosition
        val playing = player.playWhenReady
        scope.launch {
            val q = resolveQuality(quality, cur.qualities, info)
            _now.value = _now.value?.copy(quality = q)
            val (source, kind) = withContext(Dispatchers.Default) { buildSource(info, cur.video, app.settings.value.codec, cur.audioOnly, q) } ?: return@launch
            _now.value = _now.value?.copy(sourceKind = kind)
            player.setMediaSource(source, pos)
            applyTrackPreferences(forceHighest = q > 0)
            player.prepare()
            player.playWhenReady = playing
            _messages.tryEmit(qualityLabel(q).let { "Quality: $it" })
        }
    }

    fun setCaptions(on: Boolean) {
        app.settings.update { it.copy(captions = on) }
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !on)
            .setPreferredTextLanguage("en")
            .build()
    }

    private fun buildSource(info: StreamInfo, video: Video, codec: com.vitube.app.data.Codec, audioOnly: Boolean, quality: Int): Pair<MediaSource, String>? {
        val ds = YouTubeDataSource.factory()
        val item = MediaItem.Builder()
            .setMediaId(video.id)
            .setUri(Uri.parse(video.url))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(video.title)
                    .setArtist(video.channelName)
                    .setArtworkUri(Uri.parse(video.thumb))
                    .build(),
            )
        // Live streams → HLS
        if (video.isLive && !info.hlsUrl.isNullOrBlank()) {
            return HlsMediaSource.Factory(ds).createMediaSource(item.setUri(info.hlsUrl).setMimeType(MimeTypes.APPLICATION_M3U8).build()) to "HLS (live)"
        }
        val maxHeight = if (quality > 0) quality else Int.MAX_VALUE  // ENHANCED_1080 is passed through to DashBuilder
        // Normal videos → locally generated DASH manifest with every allowed quality
        DashBuilder.build(info, codec, audioOnly, maxHeight)?.let { xml ->
            val manifest = DashManifestParser().parse(Uri.parse("https://vitube.local/${video.id}.mpd"), ByteArrayInputStream(xml.toByteArray()))
            return DashMediaSource.Factory(ds).createMediaSource(manifest, item.setMimeType(MimeTypes.APPLICATION_MPD).build()) to
                (if (audioOnly) "DASH (audio only, built on device)" else "DASH (built on device)")
        }
        if (audioOnly) {
            DashBuilder.pickAudio(info)?.let { a ->
                return ProgressiveMediaSource.Factory(ds).createMediaSource(item.setUri(a.content).build()) to "Progressive audio"
            }
        }
        // No index data for DASH: play the separate video and audio files side by side.
        val target = if (quality == DashBuilder.ENHANCED_1080) 1080 else if (quality > 0) quality else 1080
        DashBuilder.pickVideo(info, codec, target)?.let { v ->
            DashBuilder.pickAudio(info)?.let { a ->
                val f = ProgressiveMediaSource.Factory(ds)
                val subtitles = DashBuilder.captions(info).map { c -> subtitleSource(ds, c) }
                return MergingMediaSource(
                    f.createMediaSource(item.setUri(v.content).build()),
                    f.createMediaSource(MediaItem.fromUri(a.content)),
                    *subtitles.toTypedArray(),
                ) to "Separate video + audio files"
            }
        }
        if (!info.dashMpdUrl.isNullOrBlank()) {
            return DashMediaSource.Factory(ds).createMediaSource(item.setUri(info.dashMpdUrl).setMimeType(MimeTypes.APPLICATION_MPD).build()) to "DASH (YouTube)"
        }
        if (!info.hlsUrl.isNullOrBlank()) {
            return HlsMediaSource.Factory(ds).createMediaSource(item.setUri(info.hlsUrl).setMimeType(MimeTypes.APPLICATION_M3U8).build()) to "HLS"
        }
        // Last resort: a muxed (video+audio) progressive stream, usually 360p.
        val muxed = info.videoStreams.filter { it.isUrl }.maxByOrNull { it.height } ?: return null
        return ProgressiveMediaSource.Factory(ds).createMediaSource(item.setUri(muxed.content).build()) to "Muxed ${muxed.resolution}"
    }

    /** A side-loaded WebVTT track, parsed into cues while loading (as Media3's own factory does). */
    private fun subtitleSource(ds: androidx.media3.datasource.DataSource.Factory, c: DashBuilder.Caption): MediaSource {
        val format = androidx.media3.common.Format.Builder()
            .setSampleMimeType(MimeTypes.TEXT_VTT)
            .setLanguage(c.lang)
            .setLabel(c.label)
            .build()
        val parsers = androidx.media3.extractor.text.DefaultSubtitleParserFactory()
        val extractors = androidx.media3.extractor.ExtractorsFactory {
            arrayOf(androidx.media3.extractor.text.SubtitleExtractor(parsers.create(format), format))
        }
        return ProgressiveMediaSource.Factory(ds, extractors).createMediaSource(MediaItem.fromUri(c.url))
    }

    // ───────── SponsorBlock, progress, history ─────────
    private fun loadSegments(id: String) {
        scope.launch {
            val skip = app.settings.value.sbSkip
            val segs = app.community.sponsorSegments(id, skip)
            val cur = _now.value
            if (cur?.video?.id == id) _now.value = cur.copy(segments = segs)
        }
    }

    private fun startTicker() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            var n = 0
            while (isActive && player.isPlaying) {
                checkSegments()
                checkSleep()
                if (++n % 20 == 0) {
                    saveProgress()
                    // Kids profile: count watch time; pause when today's limit is reached.
                    if (com.vitube.app.data.KidsGuard.tick(5)) { player.pause(); _messages.tryEmit("Time's up for today") }
                }
                delay(250)
            }
        }
    }

    private fun checkSegments() {
        val cur = _now.value ?: return
        val pos = player.currentPosition / 1000.0
        for (s in cur.segments) {
            if (pos >= s.start && pos < s.end - 0.3 && s.uuid !in skipped) {
                skipped += s.uuid
                player.seekTo((s.end * 1000).toLong())
                _messages.tryEmit("Skipped ${com.vitube.app.data.SB_CATEGORIES[s.category] ?: "segment"}")
            }
        }
    }

    private fun isMusic(category: String?, channel: String) = category.equals("Music", ignoreCase = true) || channel.endsWith(" - Topic")

    fun saveProgress() {
        if (!::player.isInitialized) return
        val cur = _now.value ?: return
        if (cur.video.isShort || cur.video.isLive || cur.music) return
        val dur = player.duration
        val pos = player.currentPosition
        if (dur > 0 && pos > 3000 && !app.settings.value.pauseHistory) app.library.setProgress(cur.video.id, pos, dur)
    }

    private fun recordHistory() {
        if (recordedHistory) return
        val cur = _now.value ?: return
        recordedHistory = true
        app.library.addHistory(cur.video, app.settings.value.pauseHistory)
        if (cur.audioOnly) app.library.addMusicHistory(cur.video, app.settings.value.pauseHistory)
    }

    /** A short in the Shorts tab finished: the tab scrolls to the next one. */
    val shortEnded = MutableSharedFlow<String>(extraBufferCapacity = 1)

    private fun onEnded() {
        val cur = _now.value ?: return
        if (cur.asShort) { shortEnded.tryEmit(cur.video.id); return }
        if (!cur.video.isLive && player.duration > 0) app.library.setProgress(cur.video.id, player.duration, player.duration)
        // "Delete after watching": remove this video's download now that it's finished.
        com.vitube.app.data.Downloads.onWatched(appContext, cur.video.id)
        if (sleepAtEnd) {
            cancelSleep()
            _messages.tryEmit("Sleep timer: stopped. Good night!")
            return
        }
        if (app.settings.value.autoplay || cur.queue.isNotEmpty()) {
            nextVideo()?.let { next ->
                _messages.tryEmit("Up next: ${next.title}")
                play(next, cur.queue, cur.queueTitle, audioOnly = cur.audioOnly)
            }
        }
    }
}
