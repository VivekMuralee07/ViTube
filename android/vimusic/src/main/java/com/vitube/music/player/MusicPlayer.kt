package com.vitube.music.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.vitube.app.data.Codec
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.player.DashBuilder
import com.vitube.app.player.YouTubeDataSource
import com.vitube.music.MusicApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File

enum class Repeat { OFF, ALL, ONE }

data class PlayerState(
    val queue: List<Video> = emptyList(),
    val index: Int = -1,
    val queueTitle: String = "",
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.OFF,
    val loading: Boolean = false,
    val error: String? = null,
    val offline: Boolean = false,
) {
    val current: Video? get() = queue.getOrNull(index)
}

/**
 * ViMusic's audio player. Songs always start from the beginning (no resume) and only the best
 * audio stream is downloaded. Two ExoPlayers share one audio session so songs can crossfade:
 * the next song starts on the idle player while the current one fades out, then they swap.
 * The queue / shuffle / repeat logic lives here so the notification and lock screen work too.
 */
@OptIn(UnstableApi::class)
object MusicPlayer {
    private lateinit var appContext: Context
    private val app get() = appContext as MusicApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var players: List<ExoPlayer>
    private lateinit var sessionPlayers: List<Player>
    private var active = 0
    /** The audio session both players share (for the equalizer and the visualizer). */
    var audioSessionId = 0
        private set

    /** The player that is playing the current song. */
    val exo: ExoPlayer get() = players[active]
    /** What the media session (notification / lock screen / Bluetooth) controls; changes after a crossfade. */
    val sessionPlayer: Player get() = sessionPlayers[active]
    private val _sessionPlayerFlow = MutableStateFlow<Player?>(null)
    val sessionPlayerFlow: StateFlow<Player?> = _sessionPlayerFlow

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()
    private val _playing = MutableStateFlow(false)
    /** Whether music is playing right now (for the playing-bars animation and the widget). */
    val playing: StateFlow<Boolean> = _playing

    private var originalQueue: List<Video> = emptyList()
    private var loadJob: Job? = null
    private var tickJob: Job? = null
    private var retries = 0

    // crossfade
    private class Fade(val index: Int, val song: Video) {
        var job: Job? = null
        var ready = false
        var startedAt = 0L
    }
    private var fade: Fade? = null

    // sleep timer
    private var sleepDeadline: Long? = null
    private var sleepAtSongEnd = false
    private val _sleep = MutableStateFlow<String?>(null)
    val sleepLabel: StateFlow<String?> = _sleep

    private val audioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()

    fun init(context: Context) {
        if (::players.isInitialized) return
        appContext = context.applicationContext
        val sessionId = appContext.getSystemService(AudioManager::class.java).generateAudioSessionId()
        audioSessionId = sessionId
        players = List(2) { i ->
            ExoPlayer.Builder(appContext)
                .setAudioAttributes(audioAttributes, i == 0)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build().apply {
                    audioSessionId = sessionId
                    // Always the best audio quality: never step down to a lower bitrate.
                    trackSelectionParameters = trackSelectionParameters.buildUpon().setForceHighestSupportedBitrate(true).build()
                }
        }
        players.forEach { p -> p.addListener(listenerFor(p)) }
        sessionPlayers = players.map { forwarding(it) }
        _sessionPlayerFlow.value = sessionPlayers[0]
        SoundFx.attach(sessionId)
        scope.launch {
            app.store.state.map { listOf(it.eqEnabled, it.eqPreset, it.eqBands, it.bassBoost, it.normalize) }.distinctUntilChanged()
                .collect { SoundFx.apply(app.store.data) }
        }
    }

    private fun listenerFor(p: ExoPlayer) = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state != Player.STATE_ENDED) return
            if (p === exo) { if (fade?.startedAt?.let { it > 0 } == true) finishFade() else onSongEnded() }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (p === exo) _playing.value = isPlaying
            if (p === exo && isPlaying) { retries = 0; startTicker() }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (p !== exo) { cancelFade(); return } // the incoming crossfade song failed: just play on normally
            val cur = _state.value.current ?: return
            if (retries < 4) {
                retries++
                val pos = exo.currentPosition
                _messages.tryEmit("Connection problem, retrying…")
                scope.launch {
                    delay(1_000L shl retries)
                    if (_state.value.current?.id == cur.id) load(_state.value.index, startMs = pos, force = true)
                }
            } else {
                _state.update { it.copy(error = error.localizedMessage ?: "Playback error", loading = false) }
            }
        }
    }

    private fun forwarding(p: ExoPlayer): Player = object : ForwardingPlayer(p) {
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()
        override fun isCommandAvailable(command: Int) = availableCommands.contains(command)
        override fun seekToNext() = next()
        override fun seekToNextMediaItem() = next()
        override fun seekToPrevious() = previous()
        override fun seekToPreviousMediaItem() = previous()
        override fun hasNextMediaItem() = true
        override fun hasPreviousMediaItem() = true
    }

    private val offlineMode get() = app.store.data.offlineMode
    private fun playable(v: Video) = !offlineMode || app.store.isDownloaded(v.id)

    // ───────── queue control ─────────
    fun playList(songs: List<Video>, index: Int = 0, title: String = "") {
        if (songs.isEmpty()) return
        var list = songs
        var i = index.coerceIn(songs.indices)
        if (offlineMode) {
            // Offline: only downloaded songs.
            val picked = songs[i]
            list = songs.filter { app.store.isDownloaded(it.id) }
            if (list.isEmpty()) { _messages.tryEmit("Offline mode: none of these songs are downloaded"); return }
            i = list.indexOfFirst { it.id == picked.id }.coerceAtLeast(0)
        }
        originalQueue = list
        val shuffle = _state.value.shuffle
        val queue = if (shuffle) listOf(list[i]) + (list - list[i]).shuffled() else list
        _state.update { it.copy(queue = queue, index = if (shuffle) 0 else i, queueTitle = title, error = null) }
        load(_state.value.index)
    }

    fun playNext(song: Video) {
        val s = _state.value
        if (s.current == null) return playList(listOf(song), 0, "")
        val q = s.queue.toMutableList().apply { removeAll { it.id == song.id }; add((s.queue.indexOfFirst { it.id == s.current?.id }.coerceAtLeast(0)) + 1, song) }
        _state.update { it.copy(queue = q, index = q.indexOfFirst { v -> v.id == s.current?.id }) }
        cancelFade()
        _messages.tryEmit("Plays next: ${song.title}")
    }

    fun addToQueue(song: Video) {
        val s = _state.value
        if (s.current == null) return playList(listOf(song), 0, "")
        _state.update { it.copy(queue = it.queue.filterNot { v -> v.id == song.id && v.id != s.current?.id } + song).let { st -> st.copy(index = st.queue.indexOfFirst { v -> v.id == s.current?.id }) } }
        _messages.tryEmit("Added to queue")
    }

    fun removeFromQueue(i: Int) {
        val s = _state.value
        if (i == s.index || i !in s.queue.indices) return
        cancelFade()
        _state.update { it.copy(queue = it.queue.filterIndexed { j, _ -> j != i }, index = if (i < it.index) it.index - 1 else it.index) }
    }

    fun moveInQueue(from: Int, to: Int) {
        val s = _state.value
        if (from !in s.queue.indices || to !in s.queue.indices) return
        cancelFade()
        val cur = s.current
        val q = s.queue.toMutableList().apply { add(to, removeAt(from)) }
        _state.update { it.copy(queue = q, index = q.indexOf(cur)) }
    }

    fun skipTo(i: Int) {
        if (i in _state.value.queue.indices) { _state.update { it.copy(index = i) }; load(i) }
    }

    /** Index of the song that plays after the current one (skipping songs that can't play offline), or null. */
    private fun nextIndex(): Int? {
        val s = _state.value
        if (s.queue.isEmpty()) return null
        var n = s.index + 1
        while (n < s.queue.size && !playable(s.queue[n])) n++
        if (n < s.queue.size) return n
        if (s.repeat == Repeat.ALL) return s.queue.indices.firstOrNull { playable(s.queue[it]) }
        return null
    }

    fun next() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        val n = nextIndex()
        when {
            n != null -> skipTo(n)
            offlineMode -> _messages.tryEmit("End of your downloaded songs")
            else -> startRadioAfter(s.current)
        }
    }

    fun previous() {
        if (exo.currentPosition > 3000) return exo.seekTo(0)
        val s = _state.value
        var p = s.index - 1
        while (p >= 0 && !playable(s.queue[p])) p--
        if (p >= 0) skipTo(p) else exo.seekTo(0)
    }

    fun togglePlay() {
        if (exo.isPlaying) { exo.pause(); fade?.let { players[1 - active].pause() } }
        else { if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0); exo.play(); fade?.takeIf { it.startedAt > 0 }?.let { players[1 - active].play() } }
    }
    fun seekBy(ms: Long) { cancelFade(); exo.seekTo((exo.currentPosition + ms).coerceIn(0, maxOf(0, exo.duration))) }
    fun seekTo(ms: Long) { cancelFade(); exo.seekTo(ms) }
    fun setSpeed(speed: Float) = players.forEach { it.setPlaybackSpeed(speed) }

    fun toggleShuffle() {
        cancelFade()
        val s = _state.value
        val cur = s.current
        if (!s.shuffle) {
            originalQueue = s.queue
            val rest = s.queue.filterIndexed { i, _ -> i != s.index }.shuffled()
            val q = listOfNotNull(cur) + rest
            _state.update { it.copy(shuffle = true, queue = q, index = 0) }
            _messages.tryEmit("Shuffle on")
        } else {
            val q = originalQueue.ifEmpty { s.queue }
            _state.update { it.copy(shuffle = false, queue = q, index = q.indexOfFirst { v -> v.id == cur?.id }.coerceAtLeast(0)) }
            _messages.tryEmit("Shuffle off")
        }
    }

    fun cycleRepeat() {
        val r = when (_state.value.repeat) { Repeat.OFF -> Repeat.ALL; Repeat.ALL -> Repeat.ONE; Repeat.ONE -> Repeat.OFF }
        if (r == Repeat.ONE) cancelFade()
        _state.update { it.copy(repeat = r) }
        _messages.tryEmit(when (r) { Repeat.OFF -> "Repeat off"; Repeat.ALL -> "Repeat all"; Repeat.ONE -> "Repeat this song" })
    }

    /** Song radio: YouTube's endless mix of similar music. */
    fun startRadio(seed: Video) {
        if (offlineMode) { _messages.tryEmit("Radio needs internet. Turn off offline mode first."); return }
        _messages.tryEmit("Starting radio…")
        scope.launch {
            val list = runCatching { YouTube.radio(seed.id, 50) }.getOrDefault(emptyList())
            playList((listOf(seed) + list.filterNot { it.id == seed.id }).distinctBy { it.id }, 0, "${seed.title} radio")
        }
    }

    /** When the queue runs out, keep the music going with a radio of the last song. */
    private fun startRadioAfter(last: Video?) {
        last ?: return
        scope.launch {
            val more = runCatching { YouTube.radio(last.id, 30) }.getOrDefault(emptyList())
                .filterNot { s -> _state.value.queue.any { it.id == s.id } }
            if (more.isEmpty()) return@launch
            _state.update { it.copy(queue = it.queue + more) }
            skipTo(_state.value.index + 1)
        }
    }

    fun stop() {
        loadJob?.cancel()
        cancelFade()
        exo.stop()
        exo.clearMediaItems()
        _state.update { PlayerState(shuffle = it.shuffle, repeat = it.repeat) }
    }

    // ───────── loading ─────────
    private fun mediaItem(song: Video) = MediaItem.Builder()
        .setMediaId(song.id)
        .setUri(Uri.parse(song.url))
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(song.title).setArtist(com.vitube.music.data.Music.artist(song))
                .setArtworkUri(Uri.parse(song.thumb)).build(),
        )

    /** The audio of [song]: the downloaded file, or the best stream from YouTube. Returns the source and whether it is offline. */
    private suspend fun source(song: Video, force: Boolean): Pair<MediaSource, Boolean> {
        val item = mediaItem(song)
        val offline = app.store.download(song.id)
        if (offline != null) {
            return ProgressiveMediaSource.Factory(DefaultDataSource.Factory(appContext)).createMediaSource(item.setUri(Uri.fromFile(File(offline.path))).build()) to true
        }
        if (offlineMode) error("Not downloaded (offline mode)")
        val info = YouTube.stream(song.id, force)
        // Fill in details missing from search results / playlists.
        val full = with(YouTube) { info.toVideo() }
        _state.update { st -> st.copy(queue = st.queue.map { if (it.id == song.id && (it.title.isBlank() || it.duration == 0L || it.channelName.isBlank())) full.copy(thumbnail = it.thumbnail ?: full.thumbnail) else it }) }
        val src = withContext(Dispatchers.Default) { audioSource(info, item) } ?: error("No audio stream found")
        return src to false
    }

    private fun load(index: Int, startMs: Long = 0, force: Boolean = false) {
        val song = _state.value.queue.getOrNull(index) ?: return
        loadJob?.cancel()
        cancelFade()
        exo.volume = 1f
        _state.update { it.copy(loading = true, error = null) }
        loadJob = scope.launch {
            try {
                val (src, offline) = source(song, force)
                exo.skipSilenceEnabled = app.store.data.skipSilence
                exo.setMediaSource(src, startMs)
                exo.prepare()
                exo.play()
                app.store.addHistory(_state.value.queue.getOrNull(index) ?: song)
                _state.update { it.copy(loading = false, offline = offline) }
                prefetch(song)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Couldn't play this song") }
            }
        }
    }

    // ───────── crossfade ─────────
    private fun crossfadeMs() = app.store.data.crossfade.coerceIn(0, 12) * 1000L

    /** Called by the ticker: prepares the next song shortly before the fade and starts it when the fade begins. */
    private fun checkCrossfade() {
        val cf = crossfadeMs()
        val f = fade
        if (f == null) {
            if (cf <= 0 || !exo.isPlaying || exo.duration <= 0 || exo.duration < cf * 2 + 5_000) return
            if (_state.value.repeat == Repeat.ONE || sleepAtSongEnd) return
            val left = exo.duration - exo.currentPosition
            if (left > cf + 6_000) return
            val n = nextIndex() ?: return
            val song = _state.value.queue[n]
            val incoming = players[1 - active]
            val nf = Fade(n, song)
            fade = nf
            nf.job = scope.launch {
                try {
                    val (src, _) = source(song, false)
                    incoming.volume = 0f
                    incoming.skipSilenceEnabled = app.store.data.skipSilence
                    incoming.setPlaybackSpeed(exo.playbackParameters.speed)
                    incoming.setMediaSource(src, 0)
                    incoming.prepare()
                    nf.ready = true
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (fade === nf) cancelFade()
                }
            }
            return
        }
        val incoming = players[1 - active]
        val left = exo.duration - exo.currentPosition
        if (f.startedAt == 0L) {
            if (f.ready && left <= cf && exo.isPlaying) { incoming.play(); f.startedAt = android.os.SystemClock.elapsedRealtime() }
            return
        }
        val t = ((android.os.SystemClock.elapsedRealtime() - f.startedAt).toFloat() / cf).coerceIn(0f, 1f)
        incoming.volume = t
        exo.volume = 1f - t
        if (t >= 1f) finishFade()
    }

    /** The incoming song becomes the current one. */
    private fun finishFade() {
        val f = fade ?: return
        fade = null
        val old = exo
        val incoming = players[1 - active]
        if (f.startedAt == 0L) { incoming.stop(); return onSongEnded() }
        f.job?.cancel()
        old.setAudioAttributes(audioAttributes, false)
        active = 1 - active
        incoming.setAudioAttributes(audioAttributes, true)
        incoming.volume = 1f
        old.stop(); old.clearMediaItems(); old.volume = 1f
        _sessionPlayerFlow.value = sessionPlayers[active]
        _playing.value = incoming.isPlaying
        _state.update { it.copy(index = f.index, error = null, loading = false, offline = app.store.isDownloaded(f.song.id)) }
        app.store.addHistory(_state.value.queue.getOrNull(f.index) ?: f.song)
        prefetch(f.song)
        startTicker()
    }

    private fun cancelFade() {
        val f = fade ?: return
        fade = null
        f.job?.cancel()
        if (::players.isInitialized) {
            players[1 - active].apply { stop(); clearMediaItems(); volume = 1f }
            exo.volume = 1f
        }
    }

    /** Warm up the next song's stream details and this song's lyrics so they appear without waiting. */
    private fun prefetch(current: Video) {
        scope.launch(Dispatchers.IO) {
            runCatching { com.vitube.music.data.Lyrics.get(_state.value.queue.firstOrNull { it.id == current.id } ?: current) }
            val s = _state.value
            val next = s.queue.getOrNull(s.index + 1) ?: return@launch
            if (app.store.download(next.id) == null && !app.store.data.offlineMode) runCatching { YouTube.stream(next.id) }
        }
    }

    fun setSkipSilence(on: Boolean) {
        app.store.edit { it.copy(skipSilence = on) }
        players.forEach { it.skipSilenceEnabled = on }
    }

    /** Saves the current queue as a new playlist. */
    fun saveQueueAsPlaylist(name: String) {
        val q = _state.value.queue
        if (q.isEmpty()) return
        app.store.createPlaylist(name, q)
        _messages.tryEmit("Saved ${q.size} songs to “$name”")
    }

    private fun audioSource(info: org.schabi.newpipe.extractor.stream.StreamInfo, item: MediaItem.Builder): MediaSource? {
        val ds = YouTubeDataSource.factory()
        // DASH (seeks instantly) with the best audio track only…
        DashBuilder.build(info, Codec.AUTO, audioOnly = true, bestAudioOnly = true)?.let { xml ->
            val manifest = DashManifestParser().parse(Uri.parse("https://vimusic.local/${info.id}.mpd"), ByteArrayInputStream(xml.toByteArray()))
            return DashMediaSource.Factory(ds).createMediaSource(manifest, item.setMimeType(MimeTypes.APPLICATION_MPD).build())
        }
        // …or the audio file directly.
        val audio = DashBuilder.bestAudio(info.audioStreams.filter { it.isUrl && it.deliveryMethod == org.schabi.newpipe.extractor.stream.DeliveryMethod.PROGRESSIVE_HTTP })
            ?: return null
        return ProgressiveMediaSource.Factory(ds).createMediaSource(item.setUri(audio.content).build())
    }

    private fun onSongEnded() {
        if (sleepAtSongEnd) {
            cancelSleep()
            _messages.tryEmit("Sleep timer: stopped. Good night!")
            return
        }
        if (_state.value.repeat == Repeat.ONE) { exo.seekTo(0); exo.play(); return }
        next()
    }

    // ───────── sleep timer ─────────
    fun sleepIn(minutes: Int) {
        cancelSleep()
        sleepDeadline = android.os.SystemClock.elapsedRealtime() + minutes * 60_000L
        _sleep.value = "$minutes min"
        _messages.tryEmit("Sleep timer: $minutes minutes")
        startTicker()
    }

    fun sleepAtEndOfSong() {
        cancelSleep()
        cancelFade()
        sleepAtSongEnd = true
        _sleep.value = "End of song"
        _messages.tryEmit("Will stop after this song")
    }

    fun cancelSleep() {
        sleepDeadline = null
        sleepAtSongEnd = false
        _sleep.value = null
        if (::players.isInitialized && fade == null) exo.volume = 1f
    }

    private fun startTicker() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive && (exo.isPlaying || fade != null)) {
                sleepDeadline?.let { d ->
                    val left = d - android.os.SystemClock.elapsedRealtime()
                    if (left <= 0) { cancelFade(); exo.pause(); cancelSleep(); _messages.tryEmit("Sleep timer: paused. Good night!") }
                    else if (left < 10_000) exo.volume = left / 10_000f
                }
                if (sleepAtSongEnd && exo.duration > 0) {
                    val left = exo.duration - exo.currentPosition
                    if (left in 1 until 5_000) exo.volume = left / 5_000f
                }
                if (sleepDeadline == null && !sleepAtSongEnd) checkCrossfade()
                delay(200)
            }
        }
    }
}
