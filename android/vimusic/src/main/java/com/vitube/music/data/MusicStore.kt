package com.vitube.music.data

import android.content.Context
import com.vitube.app.data.Video
import com.vitube.app.data.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import java.io.File
import java.util.UUID

@Serializable
data class MusicPlaylist(
    val id: String,
    val name: String,
    val songs: List<Video> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
data class DownloadedSong(val song: Video, val path: String, val size: Long, val at: Long = System.currentTimeMillis())

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

@Serializable
data class MusicData(
    val playlists: List<MusicPlaylist> = emptyList(),
    val liked: List<Video> = emptyList(),
    val history: List<Video> = emptyList(),
    val searches: List<String> = emptyList(),
    val downloads: List<DownloadedSong> = emptyList(),
    // settings
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val highQuality: Boolean = true,
    val autoUpdate: Boolean = true,
    val skippedUpdate: Int = 0,
    val pauseHistory: Boolean = false,
    /** How many times each song was played (song id → plays), for "Your top songs". */
    val playCounts: Map<String, Int> = emptyMap(),
    /** Skip silent parts at the start / end of songs. */
    val skipSilence: Boolean = false,
    /** Open Now Playing on the lyrics view. */
    val lyricsFirst: Boolean = false,
)

/** ViMusic's library, stored privately on the phone as a JSON file. */
@OptIn(FlowPreview::class)
class MusicStore(context: Context) {
    private val file = File(context.filesDir, "music.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<MusicData> = _state
    val data get() = _state.value

    init {
        _state.drop(1).debounce(400).onEach { save(it) }.launchIn(scope)
    }

    private fun load() = runCatching { json.decodeFromString<MusicData>(file.readText()) }.getOrDefault(MusicData())
    private fun save(d: MusicData) {
        val tmp = File(file.parentFile, "music.json.tmp")
        tmp.writeText(json.encodeToString(MusicData.serializer(), d))
        tmp.renameTo(file)
    }

    fun edit(fn: (MusicData) -> MusicData) = _state.update(fn)

    // ── likes & history
    fun isLiked(id: String) = data.liked.any { it.id == id }
    fun toggleLike(s: Video): Boolean {
        val had = isLiked(s.id)
        edit { d -> d.copy(liked = if (had) d.liked.filterNot { it.id == s.id } else listOf(s) + d.liked) }
        return !had
    }
    fun addHistory(s: Video) {
        if (data.pauseHistory) return
        edit { d ->
            d.copy(
                history = (listOf(s) + d.history.filterNot { it.id == s.id }).take(500),
                playCounts = (d.playCounts + (s.id to (d.playCounts[s.id] ?: 0) + 1)).let { m -> if (m.size > 2000) m.entries.sortedByDescending { it.value }.take(1500).associate { it.toPair() } else m },
            )
        }
    }
    fun clearHistory() = edit { it.copy(history = emptyList(), playCounts = emptyMap()) }

    /** Most played songs (that are still in the history), most played first. */
    fun topSongs(d: MusicData = data, limit: Int = 30): List<Video> =
        d.history.filter { (d.playCounts[it.id] ?: 0) >= 2 }.sortedByDescending { d.playCounts[it.id] ?: 0 }.take(limit)

    // ── backup
    fun exportJson(): String = json.encodeToString(MusicData.serializer(), data.copy(downloads = emptyList()))

    /** Merges a backup into the library: playlists, likes, history and searches are added, settings are kept. */
    fun importJson(text: String): Int {
        val b = json.decodeFromString(MusicData.serializer(), text)
        edit { d ->
            d.copy(
                playlists = d.playlists + b.playlists.filter { p -> d.playlists.none { it.id == p.id } },
                liked = (d.liked + b.liked).distinctBy { it.id },
                history = (d.history + b.history).distinctBy { it.id }.take(500),
                searches = (d.searches + b.searches).distinct().take(30),
                playCounts = (b.playCounts.keys + d.playCounts.keys).associateWith { (d.playCounts[it] ?: 0) + (b.playCounts[it] ?: 0) },
            )
        }
        return b.playlists.size
    }
    fun addSearch(q: String) = edit { d -> d.copy(searches = (listOf(q) + d.searches.filterNot { it.equals(q, true) }).take(30)) }
    fun removeSearch(q: String) = edit { d -> d.copy(searches = d.searches - q) }

    // ── playlists
    fun playlist(id: String) = data.playlists.firstOrNull { it.id == id }
    fun createPlaylist(name: String, songs: List<Video> = emptyList()): MusicPlaylist {
        val p = MusicPlaylist("pl-" + UUID.randomUUID().toString().take(8), name.ifBlank { "My playlist" }, songs.distinctBy { it.id })
        edit { d -> d.copy(playlists = listOf(p) + d.playlists) }
        return p
    }
    fun renamePlaylist(id: String, name: String) = editPlaylist(id) { it.copy(name = name) }
    fun deletePlaylist(id: String) = edit { d -> d.copy(playlists = d.playlists.filterNot { it.id == id }) }
    fun inPlaylist(id: String, songId: String) = playlist(id)?.songs?.any { it.id == songId } == true
    fun togglePlaylistSong(id: String, s: Video) = editPlaylist(id) { p ->
        if (p.songs.any { it.id == s.id }) p.copy(songs = p.songs.filterNot { it.id == s.id }) else p.copy(songs = p.songs + s)
    }
    fun removeFromPlaylist(id: String, songId: String) = editPlaylist(id) { p -> p.copy(songs = p.songs.filterNot { it.id == songId }) }
    fun moveInPlaylist(id: String, from: Int, to: Int) = editPlaylist(id) { p ->
        val l = p.songs.toMutableList()
        if (from in l.indices && to in l.indices) l.add(to, l.removeAt(from))
        p.copy(songs = l)
    }
    private fun editPlaylist(id: String, fn: (MusicPlaylist) -> MusicPlaylist) = edit { d -> d.copy(playlists = d.playlists.map { if (it.id == id) fn(it) else it }) }

    // ── downloads
    fun download(id: String) = data.downloads.firstOrNull { it.song.id == id && File(it.path).exists() }
    fun addDownload(d: DownloadedSong) = edit { s -> s.copy(downloads = listOf(d) + s.downloads.filterNot { it.song.id == d.song.id }) }
    fun removeDownload(id: String) {
        data.downloads.firstOrNull { it.song.id == id }?.let { File(it.path).delete() }
        edit { s -> s.copy(downloads = s.downloads.filterNot { it.song.id == id }) }
    }
}
