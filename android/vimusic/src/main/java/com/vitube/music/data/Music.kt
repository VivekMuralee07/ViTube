package com.vitube.music.data

import com.vitube.app.data.Item
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where ViMusic's music comes from: YouTube Music search, charts, radio mixes. */
object Music {
    private val _trending = MutableStateFlow<List<Video>?>(null)
    val trending: StateFlow<List<Video>?> = _trending
    private val _recs = MutableStateFlow<List<Video>>(emptyList())
    val recommended: StateFlow<List<Video>> = _recs
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private var recsKey = ""
    private val lock = Mutex()

    suspend fun loadTrending(force: Boolean = false) {
        if (!force && _trending.value != null) return
        runCatching { YouTube.kiosk("trending_music") }.onSuccess { _trending.value = it }
    }

    suspend fun search(query: String) = YouTube.musicSearch(query)

    /** "Quick picks": radio mixes of songs you played plus more from your favourite artists. */
    suspend fun loadRecommendations(history: List<Video>, force: Boolean = false) = lock.withLock {
        val seeds = history.take(15).shuffled().take(3).ifEmpty { _trending.value.orEmpty().take(10).shuffled().take(2) }
        if (seeds.isEmpty()) return@withLock
        val key = history.take(5).joinToString { it.id }
        if (!force && key == recsKey && _recs.value.isNotEmpty()) return@withLock
        _loading.value = true
        try {
            val artists = history.take(40).map { artist(it) }.filter { it.isNotBlank() }
                .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(4).shuffled().take(2)
            val played = history.map { it.id }.toSet()
            val buckets = coroutineScope {
                (seeds.map { s -> async { runCatching { YouTube.radio(s.id, 25).drop(1) }.getOrDefault(emptyList()) } } +
                    artists.map { a -> async { runCatching { YouTube.musicSearch(a).items.filterIsInstance<Item.V>().map { it.video }.take(10) }.getOrDefault(emptyList()) } })
                    .map { it.await() }
            }
            val mixed = mutableListOf<Video>()
            var i = 0
            while (buckets.any { it.size > i }) { buckets.forEach { b -> b.getOrNull(i)?.let { mixed += it } }; i++ }
            val perArtist = mutableMapOf<String, Int>()
            val result = mixed.distinctBy { it.id }.sortedBy { if (it.id in played) 1 else 0 }
                .filter { v -> val n = perArtist.getOrDefault(artist(v), 0); perArtist[artist(v)] = n + 1; n < 3 && !v.isLive }
                .take(40)
            if (result.isNotEmpty()) { _recs.value = result; recsKey = key }
        } finally {
            _loading.value = false
        }
    }

    /** Artist name: YouTube's auto-generated "Artist - Topic" channels without the suffix. */
    fun artist(v: Video) = v.channelName.removeSuffix(" - Topic").trim()

    /** All songs of a YouTube / YouTube Music playlist link. */
    suspend fun importPlaylist(link: String): Pair<String, List<Video>> {
        val id = YouTube.playlistId(link.trim()) ?: error("That doesn't look like a playlist link")
        val (ref, _, first) = YouTube.playlist(id)
        val songs = first.items.toMutableList()
        var more = first.next
        while (more != null && songs.size < 2000) { val p = more.invoke(); songs += p.items; more = p.next }
        return ref.title to songs.distinctBy { it.id }
    }
}
