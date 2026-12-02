package com.vitube.music.player

import android.content.Context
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
 * ViMusic's audio player. Songs always start from the beginning (no resume), only the audio
 * stream is downloaded, and the queue / shuffle / repeat logic lives here so the media
 * notification and lock screen get working next / previous buttons too.
 */
@OptIn(UnstableApi::class)
object MusicPlayer {
    private lateinit var appContext: Context
    private val app get() = appContext as MusicApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var exo: ExoPlayer
        private set
    /** What the media session (notification / lock screen / Bluetooth) controls. */
    lateinit var sessionPlayer: Player
        private set

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private var originalQueue: List<Video> = emptyList()
    private var loadJob: Job? = null
    private var tickJob: Job? = null
    private var retries = 0

    // sleep timer
    private var sleepDeadline: Long? = null
    private var sleepAtSongEnd = false
    private val _sleep = MutableStateFlow<String?>(null)
    val sleepLabel: StateFlow<String?> = _sleep

    fun init(context: Context) {
        if (::exo.isInitialized) return
        appContext = context.applicationContext
        exo = ExoPlayer.Builder(appContext)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        // Always the best audio quality: never step down to a lower bitrate.
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setForceHighestSupportedBitrate(true).build()
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) onSongEnded()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) { retries = 0; startTicker() }
            }

            override fun onPlayerError(error: PlaybackException) {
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
        })
        sessionPlayer = object : ForwardingPlayer(exo) {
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
    }

    // ───────── queue control ─────────
    fun playList(songs: List<Video>, index: Int = 0, title: String = "") {
        if (songs.isEmpty()) return
        val i = index.coerceIn(songs.indices)
        originalQueue = songs
        val shuffle = _state.value.shuffle
        val queue = if (shuffle) listOf(songs[i]) + (songs - songs[i]).shuffled() else songs
        _state.update { it.copy(queue = queue, index = if (shuffle) 0 else i, queueTitle = title, error = null) }
        load(_state.value.index)
    }

    fun playNext(song: Video) {
        val s = _state.value
        if (s.current == null) return playList(listOf(song), 0, "")
        val q = s.queue.toMutableList().apply { removeAll { it.id == song.id }; add((s.queue.indexOfFirst { it.id == s.current?.id }.coerceAtLeast(0)) + 1, song) }
        _state.update { it.copy(queue = q, index = q.indexOfFirst { v -> v.id == s.current?.id }) }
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
        _state.update { it.copy(queue = it.queue.filterIndexed { j, _ -> j != i }, index = if (i < it.index) it.index - 1 else it.index) }
    }

    fun moveInQueue(from: Int, to: Int) {
        val s = _state.value
        if (from !in s.queue.indices || to !in s.queue.indices) return
        val cur = s.current
        val q = s.queue.toMutableList().apply { add(to, removeAt(from)) }
        _state.update { it.copy(queue = q, index = q.indexOf(cur)) }
    }

    fun skipTo(i: Int) {
        if (i in _state.value.queue.indices) { _state.update { it.copy(index = i) }; load(i) }
    }

    fun next() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        val n = s.index + 1
        when {
            n < s.queue.size -> skipTo(n)
            s.repeat == Repeat.ALL -> skipTo(0)
            else -> startRadioAfter(s.current)
        }
    }

    fun previous() {
        if (exo.currentPosition > 3000) return exo.seekTo(0)
        val s = _state.value
        if (s.index > 0) skipTo(s.index - 1) else exo.seekTo(0)
    }

    fun togglePlay() { if (exo.isPlaying) exo.pause() else { if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(0); exo.play() } }
    fun seekBy(ms: Long) = exo.seekTo((exo.currentPosition + ms).coerceIn(0, maxOf(0, exo.duration)))
    fun seekTo(ms: Long) = exo.seekTo(ms)
    fun setSpeed(speed: Float) = exo.setPlaybackSpeed(speed)

    fun toggleShuffle() {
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
        _state.update { it.copy(repeat = r) }
        _messages.tryEmit(when (r) { Repeat.OFF -> "Repeat off"; Repeat.ALL -> "Repeat all"; Repeat.ONE -> "Repeat this song" })
    }

    /** Song radio: YouTube's endless mix of similar music. */
    fun startRadio(seed: Video) {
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
        exo.stop()
        exo.clearMediaItems()
        _state.update { PlayerState(shuffle = it.shuffle, repeat = it.repeat) }
    }

    // ───────── loading ─────────
    private fun load(index: Int, startMs: Long = 0, force: Boolean = false) {
        val song = _state.value.queue.getOrNull(index) ?: return
        loadJob?.cancel()
        exo.volume = 1f
        _state.update { it.copy(loading = true, error = null) }
        loadJob = scope.launch {
            try {
                val item = MediaItem.Builder()
                    .setMediaId(song.id)
                    .setUri(Uri.parse(song.url))
                    .setMediaMetadata(
                        MediaMetadata.Builder().setTitle(song.title).setArtist(com.vitube.music.data.Music.artist(song))
                            .setArtworkUri(Uri.parse(song.thumb)).build(),
                    )
                val offline = app.store.download(song.id)
                val source: MediaSource = if (offline != null) {
                    ProgressiveMediaSource.Factory(DefaultDataSource.Factory(appContext)).createMediaSource(item.setUri(Uri.fromFile(File(offline.path))).build())
                } else {
                    val info = YouTube.stream(song.id, force)
                    // Fill in details missing from search results / playlists.
                    val full = with(YouTube) { info.toVideo() }
                    _state.update { st -> st.copy(queue = st.queue.map { if (it.id == song.id && (it.title.isBlank() || it.duration == 0L || it.channelName.isBlank())) full.copy(thumbnail = it.thumbnail ?: full.thumbnail) else it }) }
                    withContext(Dispatchers.Default) { audioSource(info, item) } ?: error("No audio stream found")
                }
                exo.skipSilenceEnabled = app.store.data.skipSilence
                exo.setMediaSource(source, startMs)
                exo.prepare()
                exo.play()
                app.store.addHistory(_state.value.queue.getOrNull(index) ?: song)
                _state.update { it.copy(loading = false, offline = offline != null) }
                prefetch(song)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Couldn't play this song") }
            }
        }
    }

    /** Warm up the next song's stream details and this song's lyrics so they appear without waiting. */
    private fun prefetch(current: Video) {
        scope.launch(Dispatchers.IO) {
            runCatching { com.vitube.music.data.Lyrics.get(_state.value.queue.firstOrNull { it.id == current.id } ?: current) }
            val s = _state.value
            val next = s.queue.getOrNull(s.index + 1) ?: return@launch
            if (app.store.download(next.id) == null) runCatching { YouTube.stream(next.id) }
        }
    }

    fun setSkipSilence(on: Boolean) {
        app.store.edit { it.copy(skipSilence = on) }
        exo.skipSilenceEnabled = on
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
        // DASH (seeks instantly) with the audio track only…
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
        sleepAtSongEnd = true
        _sleep.value = "End of song"
        _messages.tryEmit("Will stop after this song")
    }

    fun cancelSleep() {
        sleepDeadline = null
        sleepAtSongEnd = false
        _sleep.value = null
        if (::exo.isInitialized) exo.volume = 1f
    }

    private fun startTicker() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive && exo.isPlaying) {
                sleepDeadline?.let { d ->
                    val left = d - android.os.SystemClock.elapsedRealtime()
                    if (left <= 0) { exo.pause(); cancelSleep(); _messages.tryEmit("Sleep timer: paused. Good night!") }
                    else if (left < 10_000) exo.volume = left / 10_000f
                }
                if (sleepAtSongEnd && exo.duration > 0) {
                    val left = exo.duration - exo.currentPosition
                    if (left in 1 until 5_000) exo.volume = left / 5_000f
                }
                delay(250)
            }
        }
    }
}
