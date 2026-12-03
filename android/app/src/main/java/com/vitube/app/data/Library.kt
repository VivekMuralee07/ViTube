package com.vitube.app.data

import android.content.Context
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
data class LibraryData(
    val app: String = "ViTube",
    val version: Int = 1,
    val subscriptions: List<Channel> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val watchLater: List<Video> = emptyList(),
    val liked: List<Video> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val savedPlaylists: List<PlaylistRef> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val hiddenVideos: List<String> = emptyList(),
    /** Songs played from the Music tab, newest first (drives music recommendations). */
    val musicHistory: List<Video> = emptyList(),
    /** Taste profiles: each keeps its own history, resume positions, searches and hidden videos. */
    val profiles: List<Profile> = listOf(Profile("default", "Me")),
    val activeProfile: String = "default",
    /** Stored state of the profiles that are not active. */
    val profileData: Map<String, ProfileState> = emptyMap(),
)

@Serializable
data class Profile(
    val id: String,
    val name: String,
    /** Kids profile: PIN-protected, with a daily time limit and its own blocked channels. */
    val kids: Boolean = false,
    val pin: String = "",
    /** Daily watch limit in minutes (0 = no limit). */
    val dailyLimitMin: Int = 0,
    val blocked: Set<String> = emptySet(),
    val hideShorts: Boolean = true,
)

@Serializable
data class ProfileState(
    val history: List<HistoryEntry> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val searchHistory: List<String> = emptyList(),
    val hiddenVideos: List<String> = emptyList(),
)


/**
 * The user's private library (subscriptions, history, playlists...). Stored as a JSON
 * file in app-private storage; nothing is ever sent to YouTube.
 */
@OptIn(FlowPreview::class)
class Library(context: Context) {
    private val file = File(context.filesDir, "library.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<LibraryData> = _state
    val data get() = _state.value

    init {
        _state.drop(1).debounce(400).onEach { save(it) }.launchIn(scope)
    }

    private fun load(): LibraryData = runCatching { json.decodeFromString<LibraryData>(file.readText()) }.getOrDefault(LibraryData())

    private fun save(d: LibraryData) {
        val tmp = File(file.parentFile, "library.json.tmp")
        tmp.writeText(json.encodeToString(LibraryData.serializer(), d))
        tmp.renameTo(file)
    }

    private fun edit(fn: (LibraryData) -> LibraryData) = _state.update(fn)

    // ───────── subscriptions ─────────
    fun isSubscribed(id: String) = data.subscriptions.any { it.id == id }
    fun subscribe(ch: Channel) = edit { d -> if (d.subscriptions.any { it.id == ch.id }) d else d.copy(subscriptions = d.subscriptions + ch.copy(addedAt = System.currentTimeMillis())) }
    fun unsubscribe(id: String) = edit { d -> d.copy(subscriptions = d.subscriptions.filterNot { it.id == id }) }
    fun toggleSubscription(ch: Channel): Boolean {
        val sub = isSubscribed(ch.id)
        if (sub) unsubscribe(ch.id) else subscribe(ch)
        return !sub
    }
    fun addSubscriptions(list: List<Channel>): Int {
        var added = 0
        edit { d ->
            val have = d.subscriptions.map { it.id }.toMutableSet()
            val now = System.currentTimeMillis()
            val add = list.filter { it.id.isNotBlank() && have.add(it.id) }.map { it.copy(addedAt = now) }
            added = add.size
            d.copy(subscriptions = d.subscriptions + add)
        }
        return added
    }
    fun isBelled(id: String) = data.subscriptions.any { it.id == id && it.notify }
    fun setBell(id: String, on: Boolean) = edit { d -> d.copy(subscriptions = d.subscriptions.map { if (it.id == id) it.copy(notify = on) else it }) }

    fun updateChannelMeta(ch: Channel) = edit { d ->
        d.copy(subscriptions = d.subscriptions.map {
            if (it.id == ch.id) it.copy(name = ch.name.ifBlank { it.name }, avatar = ch.avatar ?: it.avatar) else it
        })
    }

    // ───────── history & progress ─────────
    fun addHistory(v: Video, paused: Boolean) {
        if (paused) return
        edit { d -> d.copy(history = (listOf(HistoryEntry(v, System.currentTimeMillis())) + d.history.filterNot { it.video.id == v.id }).take(10_000)) }
    }
    fun addHistoryBulk(entries: List<HistoryEntry>): Int {
        var added = 0
        edit { d ->
            val have = d.history.map { it.video.id }.toMutableSet()
            val add = entries.filter { have.add(it.video.id) }
            added = add.size
            d.copy(history = (d.history + add).sortedByDescending { it.watchedAt }.take(10_000))
        }
        return added
    }
    fun removeHistory(id: String) = edit { d -> d.copy(history = d.history.filterNot { it.video.id == id }, progress = d.progress - id) }
    fun clearHistory() = edit { it.copy(history = emptyList(), progress = emptyMap()) }
    /** Forget resume positions of unfinished videos (empties "Continue watching", keeps history). */
    fun clearContinueWatching() = edit { d ->
        d.copy(progress = d.progress.filterValues { p -> p.durationMs > 0 && p.positionMs >= p.durationMs * 0.92 })
    }
    fun setProgress(id: String, pos: Long, dur: Long) = edit { d ->
        val p = d.progress + (id to Progress(pos, dur, System.currentTimeMillis()))
        d.copy(progress = if (p.size > 4000) p.entries.sortedByDescending { it.value.at }.take(3000).associate { it.toPair() } else p)
    }
    fun progressRatio(id: String): Float = data.progress[id]?.let { if (it.durationMs > 0) (it.positionMs.toFloat() / it.durationMs).coerceIn(0f, 1f) else 0f } ?: 0f

    // ───────── lists ─────────
    fun inWatchLater(id: String) = data.watchLater.any { it.id == id }
    fun toggleWatchLater(v: Video): Boolean {
        val has = inWatchLater(v.id)
        edit { d -> d.copy(watchLater = if (has) d.watchLater.filterNot { it.id == v.id } else listOf(v) + d.watchLater) }
        return !has
    }
    fun isLiked(id: String) = data.liked.any { it.id == id }
    fun toggleLike(v: Video): Boolean {
        val has = isLiked(v.id)
        edit { d -> d.copy(liked = if (has) d.liked.filterNot { it.id == v.id } else listOf(v) + d.liked) }
        return !has
    }
    fun addToLists(watchLater: List<Video>, liked: List<Video>) = edit { d ->
        val wl = d.watchLater.map { it.id }.toMutableSet()
        val lk = d.liked.map { it.id }.toMutableSet()
        d.copy(watchLater = d.watchLater + watchLater.filter { wl.add(it.id) }, liked = d.liked + liked.filter { lk.add(it.id) })
    }
    fun addMusicHistory(v: Video, paused: Boolean) {
        if (paused) return
        edit { d -> d.copy(musicHistory = (listOf(v) + d.musicHistory.filterNot { it.id == v.id }).take(300)) }
    }
    fun clearMusicHistory() = edit { it.copy(musicHistory = emptyList()) }

    fun hideVideo(id: String) = edit { d -> d.copy(hiddenVideos = (listOf(id) + d.hiddenVideos).distinct().take(5000)) }

    // ───────── local playlists ─────────
    fun createPlaylist(title: String, videos: List<Video> = emptyList(), description: String = "", music: Boolean = false): LocalPlaylist {
        val pl = LocalPlaylist(id = "local-" + UUID.randomUUID().toString().take(8), title = title.ifBlank { "Untitled playlist" }, description = description, videos = videos, music = music)
        edit { d -> d.copy(playlists = listOf(pl) + d.playlists) }
        return pl
    }
    fun playlist(id: String) = data.playlists.firstOrNull { it.id == id }
    private fun editPlaylist(id: String, fn: (LocalPlaylist) -> LocalPlaylist) = edit { d ->
        d.copy(playlists = d.playlists.map { if (it.id == id) fn(it).copy(updatedAt = System.currentTimeMillis()) else it })
    }
    fun renamePlaylist(id: String, title: String) = editPlaylist(id) { it.copy(title = title) }
    fun deletePlaylist(id: String) = edit { d -> d.copy(playlists = d.playlists.filterNot { it.id == id }) }
    fun playlistHas(id: String, videoId: String) = playlist(id)?.videos?.any { it.id == videoId } == true
    fun togglePlaylistVideo(id: String, v: Video) = editPlaylist(id) { pl ->
        if (pl.videos.any { it.id == v.id }) pl.copy(videos = pl.videos.filterNot { it.id == v.id }) else pl.copy(videos = pl.videos + v)
    }
    fun removeFromPlaylist(id: String, videoId: String) = editPlaylist(id) { pl -> pl.copy(videos = pl.videos.filterNot { it.id == videoId }) }
    fun moveInPlaylist(id: String, from: Int, to: Int) = editPlaylist(id) { pl ->
        val l = pl.videos.toMutableList()
        if (from in l.indices && to in l.indices) l.add(to, l.removeAt(from))
        pl.copy(videos = l)
    }
    fun isPlaylistSaved(id: String) = data.savedPlaylists.any { it.id == id }
    fun toggleSavedPlaylist(p: PlaylistRef): Boolean {
        val has = isPlaylistSaved(p.id)
        edit { d -> d.copy(savedPlaylists = if (has) d.savedPlaylists.filterNot { it.id == p.id } else listOf(p) + d.savedPlaylists) }
        return !has
    }
    /** Fill in titles for imported playlist entries that only had an id. */
    fun patchVideos(found: Map<String, Video>) = edit { d ->
        fun List<Video>.patch() = map { v -> found[v.id]?.takeIf { v.title.isBlank() } ?: v }
        d.copy(
            playlists = d.playlists.map { it.copy(videos = it.videos.patch()) },
            watchLater = d.watchLater.patch(),
            liked = d.liked.patch(),
        )
    }

    // ───────── search history ─────────
    fun addSearch(q: String, paused: Boolean) {
        if (paused || q.isBlank()) return
        edit { d -> d.copy(searchHistory = (listOf(q) + d.searchHistory.filterNot { it.equals(q, true) }).take(60)) }
    }
    fun removeSearch(q: String) = edit { d -> d.copy(searchHistory = d.searchHistory - q) }
    fun clearSearchHistory() = edit { it.copy(searchHistory = emptyList()) }

    // ───────── taste profiles ─────────
    val activeProfileName get() = data.profiles.firstOrNull { it.id == data.activeProfile }?.name ?: "Me"

    fun switchProfile(id: String) = edit { d ->
        if (id == d.activeProfile || d.profiles.none { it.id == id }) return@edit d
        val stash = ProfileState(d.history, d.progress, d.searchHistory, d.hiddenVideos)
        val next = d.profileData[id] ?: ProfileState()
        d.copy(
            activeProfile = id,
            history = next.history, progress = next.progress, searchHistory = next.searchHistory, hiddenVideos = next.hiddenVideos,
            profileData = d.profileData - id + (d.activeProfile to stash),
        )
    }

    fun createProfile(name: String): String {
        val id = "p-" + UUID.randomUUID().toString().take(8)
        edit { d -> d.copy(profiles = d.profiles + Profile(id, name.ifBlank { "Profile ${d.profiles.size + 1}" })) }
        switchProfile(id)
        return id
    }

    /** The profile in use. */
    val activeProfileInfo: Profile? get() = data.profiles.firstOrNull { it.id == data.activeProfile }
    val kidsMode: Boolean get() = activeProfileInfo?.kids == true

    fun createKidsProfile(name: String, pin: String, limitMin: Int): String {
        val id = "k-" + UUID.randomUUID().toString().take(8)
        edit { d -> d.copy(profiles = d.profiles + Profile(id, name.ifBlank { "Kids" }, kids = true, pin = pin, dailyLimitMin = limitMin)) }
        switchProfile(id)
        return id
    }

    fun updateProfile(id: String, fn: (Profile) -> Profile) = edit { d -> d.copy(profiles = d.profiles.map { if (it.id == id) fn(it) else it }) }

    fun renameProfile(id: String, name: String) = edit { d -> d.copy(profiles = d.profiles.map { if (it.id == id) it.copy(name = name) else it }) }

    fun deleteProfile(id: String) {
        if (id == "default") return
        if (data.activeProfile == id) switchProfile("default")
        edit { d -> d.copy(profiles = d.profiles.filterNot { it.id == id }, profileData = d.profileData - id) }
    }

    // ───────── backup ─────────
    fun export(): String = json.encodeToString(LibraryData.serializer(), data)
    fun merge(incoming: LibraryData) = edit { d ->
        fun <T> List<T>.mergeBy(other: List<T>, key: (T) -> String): List<T> {
            val seen = map(key).toMutableSet()
            return this + other.filter { seen.add(key(it)) }
        }
        d.copy(
            subscriptions = d.subscriptions.mergeBy(incoming.subscriptions) { it.id },
            history = d.history.mergeBy(incoming.history) { it.video.id }.sortedByDescending { it.watchedAt }.take(10_000),
            // The newer watch position wins (phone ↔ TV sync).
            progress = (d.progress.keys + incoming.progress.keys).associateWith { k ->
                listOfNotNull(d.progress[k], incoming.progress[k]).maxBy { it.at }
            },
            watchLater = d.watchLater.mergeBy(incoming.watchLater) { it.id },
            liked = d.liked.mergeBy(incoming.liked) { it.id },
            playlists = d.playlists.mergeBy(incoming.playlists) { it.id },
            savedPlaylists = d.savedPlaylists.mergeBy(incoming.savedPlaylists) { it.id },
            searchHistory = (d.searchHistory + incoming.searchHistory).distinct().take(60),
        )
    }
    fun reset() = edit { LibraryData() }
}
