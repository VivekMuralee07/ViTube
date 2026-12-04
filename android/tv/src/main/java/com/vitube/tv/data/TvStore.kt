package com.vitube.tv.data

import android.content.Context
import com.vitube.app.data.Channel
import com.vitube.app.data.HistoryEntry
import com.vitube.app.data.LocalPlaylist
import com.vitube.app.data.Progress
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

/**
 * ViTube TV's library and settings, stored on the TV. The library part uses the same field
 * names as the phone app's backup, so a backup sent from the phone can be read straight in.
 */
@Serializable
data class TvData(
    val subscriptions: List<Channel> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val watchLater: List<Video> = emptyList(),
    val liked: List<Video> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    // TV settings
    val maxQuality: Int = 1080,
    /** Quality cap on metered networks (mobile hotspot). */
    val maxQualityMetered: Int = 720,
    /** Back on Home: 0 = exit, 1 = ask first, 2 = stay. */
    val backOnHome: Int = 1,
    /** Songs played in music mode (newest first). */
    val musicHistory: List<Video> = emptyList(),
    val captions: Boolean = false,
    val sponsorBlock: Boolean = true,
    val autoplay: Boolean = true,
    /** Muted previews inside the selected card. */
    val previews: Boolean = true,
    val autoUpdate: Boolean = true,
    val skippedUpdate: Int = 0,
    val region: String = "",
)

/** Just the library part of a phone backup (everything else in it is ignored). */
@Serializable
private data class PhoneBackup(
    val subscriptions: List<Channel> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val watchLater: List<Video> = emptyList(),
    val liked: List<Video> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val searchHistory: List<String> = emptyList(),
)

@OptIn(FlowPreview::class)
class TvStore(context: Context) {
    private val file = File(context.filesDir, "tv.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<TvData> = _state
    val data get() = _state.value

    init { _state.drop(1).debounce(500).onEach { save(it) }.launchIn(scope) }

    private fun load() = runCatching { json.decodeFromString<TvData>(file.readText()) }.getOrDefault(TvData())
    private fun save(d: TvData) {
        val tmp = File(file.parentFile, "tv.json.tmp")
        tmp.writeText(json.encodeToString(TvData.serializer(), d))
        tmp.renameTo(file)
    }

    fun edit(fn: (TvData) -> TvData) = _state.update(fn)

    // ── subscriptions
    fun isSubscribed(id: String) = data.subscriptions.any { it.id == id }
    fun toggleSubscription(c: Channel): Boolean {
        val had = isSubscribed(c.id)
        edit { d -> d.copy(subscriptions = if (had) d.subscriptions.filterNot { it.id == c.id } else d.subscriptions + c.copy(addedAt = System.currentTimeMillis())) }
        return !had
    }

    // ── history & progress
    fun addHistory(v: Video) = edit { d -> d.copy(history = (listOf(HistoryEntry(v, System.currentTimeMillis())) + d.history.filterNot { it.video.id == v.id }).take(1000)) }
    fun setProgress(id: String, pos: Long, dur: Long) = edit { d -> d.copy(progress = d.progress + (id to Progress(pos, dur, System.currentTimeMillis()))) }
    fun progressRatio(id: String): Float = data.progress[id]?.let { if (it.durationMs > 0) (it.positionMs.toFloat() / it.durationMs).coerceIn(0f, 1f) else 0f } ?: 0f
    fun clearHistory() = edit { it.copy(history = emptyList(), progress = emptyMap()) }

    /** Videos watched part-way, most recent first. */
    fun continueWatching(d: TvData = data): List<Pair<Video, Float>> = d.history.asSequence().map { it.video }.distinctBy { it.id }
        .mapNotNull { v -> d.progress[v.id]?.let { p -> if (p.durationMs > 60_000) v to p.positionMs.toFloat() / p.durationMs else null } }
        .filter { (_, r) -> r in 0.03f..0.92f }.take(20).toList()

    // ── lists
    fun toggleWatchLater(v: Video): Boolean {
        val had = data.watchLater.any { it.id == v.id }
        edit { d -> d.copy(watchLater = if (had) d.watchLater.filterNot { it.id == v.id } else listOf(v) + d.watchLater) }
        return !had
    }
    fun toggleLike(v: Video): Boolean {
        val had = data.liked.any { it.id == v.id }
        edit { d -> d.copy(liked = if (had) d.liked.filterNot { it.id == v.id } else listOf(v) + d.liked) }
        return !had
    }
    fun addSearch(q: String) = edit { d -> d.copy(searchHistory = (listOf(q) + d.searchHistory.filterNot { it.equals(q, true) }).take(20)) }

    /** The TV's library in the phone app's backup format (for two-way sync). */
    fun exportLibrary(): String = json.encodeToString(PhoneBackup.serializer(), data.let { d ->
        PhoneBackup(d.subscriptions, d.history.take(2000), d.progress, d.watchLater, d.liked, d.playlists, d.searchHistory)
    })

    /** Merges a backup from the phone app: adds subscriptions, history, playlists… Returns a summary. */
    fun importPhoneBackup(text: String): String {
        val b = json.decodeFromString(PhoneBackup.serializer(), text)
        edit { d ->
            d.copy(
                subscriptions = (d.subscriptions + b.subscriptions).distinctBy { it.id },
                history = (d.history + b.history).distinctBy { it.video.id }.sortedByDescending { it.watchedAt }.take(1000),
                // The newer watch position wins.
                progress = (d.progress.keys + b.progress.keys).associateWith { k -> listOfNotNull(d.progress[k], b.progress[k]).maxBy { it.at } },
                watchLater = (d.watchLater + b.watchLater).distinctBy { it.id },
                liked = (d.liked + b.liked).distinctBy { it.id },
                playlists = d.playlists + b.playlists.filter { p -> d.playlists.none { it.id == p.id } },
                searchHistory = (d.searchHistory + b.searchHistory).distinct().take(20),
            )
        }
        return "${b.subscriptions.size} subscriptions, ${b.history.size} watched videos, ${b.playlists.size} playlists"
    }
}
