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

    private val officialCache = HashMap<String, Video>()
    private val NOT_OFFICIAL = Regex("""(?i)\blyrics?\b|lyrical|karaoke|\(audio\)|\[audio\]|official audio|audio only|visuali[sz]er|slowed|reverb|\b8d\b|sped ?up|nightcore|bass boosted|\bcover\b|\bremix\b|\blive\b|instrumental|ringtone|status""")
    private val OFFICIAL = Regex("""(?i)official (music )?video|\bm/?v\b|full video|video song|official 4k""")

    private fun norm(s: String) = s.lowercase().replace(Regex("""[^\p{L}\p{N} ]"""), " ").replace(Regex("""\s+"""), " ").trim()

    /**
     * The song's real music video for "Watch video in ViTube". YouTube Music songs are often
     * audio-only "- Topic" uploads or lyric videos, so search for the official video, preferring the
     * artist's own channel / VEVO and a similar length. Lyric or audio videos are only used when
     * nothing better exists; otherwise the song itself is returned.
     */
    suspend fun officialVideo(song: Video): Video {
        officialCache[song.id]?.let { return it }
        // Already a proper video (not a Topic upload or a lyric/audio version): keep it.
        if (!song.channelName.endsWith(" - Topic") && song.channelName.isNotBlank() && !NOT_OFFICIAL.containsMatchIn(song.title)) return song
        val (artist, title) = Lyrics.guess(song)
        val t = norm(title)
        val a = norm(artist)
        val results = runCatching {
            YouTube.search("$artist $title official video", com.vitube.app.data.SearchFilter.VIDEOS).first.items
                .filterIsInstance<Item.V>().map { it.video }.take(20)
        }.getOrDefault(emptyList())
        // Words like "remix" or "live" only disqualify a result when the song itself isn't one.
        val ownTags = NOT_OFFICIAL.findAll(song.title).map { it.value.lowercase() }.toSet()
        val candidates = results.filter { v ->
            v.id != song.id && !v.isShort && !v.isLive && !v.channelName.endsWith(" - Topic") && t.isNotBlank() && norm(v.title).contains(t) &&
                (song.duration <= 0 || v.duration <= 0 || v.duration in (song.duration - 30)..(song.duration * 2 + 120))
        }
        fun bad(v: Video) = NOT_OFFICIAL.findAll(v.title).any { it.value.lowercase() !in ownTags }
        fun score(v: Video): Double {
            val ch = norm(v.channelName)
            var sc = 0.0
            if (OFFICIAL.containsMatchIn(v.title)) sc += 3
            if (a.isNotBlank() && ch.isNotBlank() && (ch.contains(a) || a.contains(ch.removeSuffix(" vevo").removeSuffix(" official")))) sc += 4
            if (ch.endsWith("vevo")) sc += 3
            if (song.duration > 0 && v.duration > 0 && kotlin.math.abs(v.duration - song.duration) <= 25) sc += 1
            sc += kotlin.math.log10(v.views.coerceAtLeast(1).toDouble()) / 4
            return sc
        }
        val best = candidates.filterNot { bad(it) }.maxByOrNull { score(it) }
            ?: candidates.maxByOrNull { score(it) } // only lyric / audio versions exist
            ?: song
        officialCache[song.id] = best
        return best
    }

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
