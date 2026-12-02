package com.vitube.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** Subscription feed shared by Home and Subscriptions, cached for 15 minutes. */
object Feed {
    private val _items = MutableStateFlow<List<Video>?>(null)
    val items: StateFlow<List<Video>?> = _items
    private val _progress = MutableStateFlow(1f)
    val progress: StateFlow<Float> = _progress
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private var loadedAt = 0L
    private var key = ""
    private val lock = Mutex()

    suspend fun load(subs: List<Channel>, force: Boolean = false) = lock.withLock {
        val k = subs.joinToString(",") { it.id }
        if (!force && k == key && _items.value != null && System.currentTimeMillis() - loadedAt < 15 * 60_000) return@withLock
        if (subs.isEmpty()) {
            _items.value = emptyList(); key = k; return@withLock
        }
        _error.value = null
        _progress.value = 0f
        try {
            val result = YouTube.subscriptionFeed(subs) { p, partial ->
                _progress.value = p
                if (partial.isNotEmpty() && (_items.value.isNullOrEmpty() || k != key)) _items.value = partial
            }
            _items.value = result
            key = k
            loadedAt = System.currentTimeMillis()
        } catch (e: Exception) {
            _error.value = e.message
        } finally {
            _progress.value = 1f
        }
    }

    fun invalidate() { loadedAt = 0 }

    fun isRecent(v: Video, hours: Int) = v.uploadedAt?.let { System.currentTimeMillis() - it < hours * 3_600_000L } == true
}

/** Fills in names/avatars of imported subscriptions in the background. */
object SubscriptionHydrator {
    private val lock = Mutex()
    suspend fun run(library: Library) = lock.withLock {
        val missing = library.data.subscriptions.filter { it.avatar == null || it.name.isBlank() }.take(300)
        val sem = kotlinx.coroutines.sync.Semaphore(3)
        kotlinx.coroutines.coroutineScope {
            missing.forEach { ch ->
                launch {
                    sem.withPermit {
                        runCatching { YouTube.channel(ch.id).channel }.onSuccess { library.updateChannelMeta(it) }
                    }
                }
            }
        }
    }
}

/**
 * Videos from outside your subscriptions for Home, like YouTube's recommendations. Gathered
 * on the phone from three public sources, then mixed so no source or channel dominates:
 *  1. "related videos" of things you watched (or that are in your feed),
 *  2. searches for the topics you watch most (keywords from your history, or your channels' names),
 *  3. trending charts for your region (music, gaming, podcasts, movies).
 */
object Discover {
    fun invalidate() { loadedAt = 0; _items.value = emptyList() }
    private val _items = MutableStateFlow<List<Video>>(emptyList())
    val items: StateFlow<List<Video>> = _items
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private var loadedAt = 0L
    private val lock = Mutex()

    private val STOP = setOf(
        "this", "that", "with", "from", "your", "what", "when", "will", "have", "about", "they", "their", "there", "here", "into",
        "more", "most", "than", "then", "them", "were", "been", "being", "just", "like", "make", "made", "only", "over", "some",
        "very", "best", "full", "part", "official", "video", "videos", "episode", "live", "new", "how", "why", "the", "and", "for",
        "you", "are", "all", "out", "can", "not", "but", "one", "two", "after", "before", "every", "first", "last", "time", "world",
        "shorts", "short", "vs", "ft", "feat", "hd", "4k", "trailer", "review", "reaction", "today", "2024", "2025", "2026",
    )

    /** The words that show up most in the titles you watched: your current interests. */
    fun topics(history: List<Video>, channels: List<Channel>, count: Int): List<String> {
        val words = history.take(60).flatMap { v ->
            v.title.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { w -> w.length >= 4 && w !in STOP && !w.all { it.isDigit() } }.distinct()
        }
        val common = words.groupingBy { it }.eachCount().filter { it.value >= 2 }.entries.sortedByDescending { it.value }.map { it.key }.take(12)
        val picked = common.shuffled().take(count)
        if (picked.size >= count) return picked
        // Not enough history yet: use the names of channels you follow ("videos like this channel").
        return picked + channels.shuffled().map { it.name }.filter { it.isNotBlank() }.take(count - picked.size)
    }

    suspend fun load(history: List<Video>, feed: List<Video>, channels: List<Channel> = emptyList(), force: Boolean = false) = lock.withLock {
        if (!force && _items.value.isNotEmpty() && System.currentTimeMillis() - loadedAt < 30 * 60_000) return@withLock
        _loading.value = true
        try {
            val seeds = (history.take(30).shuffled().take(3) + feed.filterNot { it.isShort }.take(60).shuffled().take(2)).distinctBy { it.id }
            val seedIds = seeds.map { it.id }.toSet()
            val queries = topics(history, channels, 3)
            val kiosks = YouTube.kiosks.map { it.first }.filter { it != "live" }.shuffled().take(2)
            val sem = kotlinx.coroutines.sync.Semaphore(4)
            val buckets = kotlinx.coroutines.coroutineScope {
                val jobs = mutableListOf<kotlinx.coroutines.Deferred<List<Video>>>()
                seeds.forEach { seed ->
                    jobs += async { sem.withPermit { runCatching { YouTube.related(YouTube.stream(seed.id)).filterIsInstance<Item.V>().map { it.video } }.getOrDefault(emptyList()) } }
                }
                queries.forEach { q ->
                    jobs += async { sem.withPermit { runCatching { YouTube.search(q, SearchFilter.VIDEOS).first.items.filterIsInstance<Item.V>().map { it.video } }.getOrDefault(emptyList()) } }
                }
                kiosks.forEach { k ->
                    jobs += async { sem.withPermit { runCatching { YouTube.kiosk(k).shuffled().take(15) }.getOrDefault(emptyList()) } }
                }
                jobs.map { it.await() }
            }
            // Take from each source in turn so the mix stays varied.
            val cleaned = buckets.map { b -> b.filter { !it.isShort && !it.isLive && it.id !in seedIds && (it.duration == 0L || it.duration > 60) }.shuffled() }
            val mixed = mutableListOf<Video>()
            var i = 0
            while (cleaned.any { it.size > i }) {
                cleaned.shuffled().forEach { b -> b.getOrNull(i)?.let { mixed += it } }
                i++
            }
            // At most 3 videos per channel.
            val perChannel = mutableMapOf<String, Int>()
            val result = mixed.distinctBy { it.id }.filter { v ->
                val key = v.channelId.ifBlank { v.channelName }
                val n = perChannel.getOrDefault(key, 0)
                perChannel[key] = n + 1
                n < 3
            }
            if (result.isNotEmpty()) {
                _items.value = result
                loadedAt = System.currentTimeMillis()
            }
        } finally {
            _loading.value = false
        }
    }
}

/**
 * "Based on what you watched": videos related to your most recent watches, the newest watch
 * first. Each recent video contributes its top related videos in turn, so the start of the list
 * follows what you just watched while still mixing in your other recent interests.
 */
object WatchedRecs {
    private val _items = MutableStateFlow<List<Video>>(emptyList())
    val items: StateFlow<List<Video>> = _items
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val related = HashMap<String, List<Video>>()
    private var key = ""
    private val lock = Mutex()

    suspend fun load(history: List<Video>, force: Boolean = false) = lock.withLock {
        val seeds = history.filterNot { it.isShort || it.isLive }.distinctBy { it.id }.take(6)
        val k = seeds.joinToString { it.id }
        if (seeds.isEmpty()) { _items.value = emptyList(); key = k; return@withLock }
        if (!force && k == key && _items.value.isNotEmpty()) return@withLock
        _loading.value = true
        try {
            if (force) seeds.forEach { related.remove(it.id) }
            val sem = kotlinx.coroutines.sync.Semaphore(4)
            val lists = kotlinx.coroutines.coroutineScope {
                seeds.map { seed ->
                    async {
                        related[seed.id] ?: sem.withPermit {
                            runCatching { YouTube.related(YouTube.stream(seed.id)).filterIsInstance<Item.V>().map { it.video } }.getOrDefault(emptyList())
                        }.also { if (it.isNotEmpty()) related[seed.id] = it }
                    }
                }.map { it.await() }
            }
            val watched = history.map { it.id }.toSet()
            val cleaned = lists.map { l ->
                l.filter { !it.isShort && !it.isLive && it.id !in watched && (it.duration == 0L || it.duration > 60) &&
                    !Regex("""(?i)#shorts?\b""").containsMatchIn(it.title) }
            }
            // Round-robin: newest watch first; its top suggestions lead the list.
            val out = mutableListOf<Video>()
            var i = 0
            while (cleaned.any { it.size > i } && out.size < 80) {
                cleaned.forEach { l -> l.getOrNull(i)?.let { out += it } }
                i++
            }
            val perChannel = mutableMapOf<String, Int>()
            _items.value = out.distinctBy { it.id }.filter { v ->
                val c = v.channelId.ifBlank { v.channelName }
                val n = perChannel.getOrDefault(c, 0)
                perChannel[c] = n + 1
                n < 2
            }
            key = k
        } finally {
            _loading.value = false
        }
    }
}

/**
 * Music recommendations, like YouTube Music's "Quick picks": radio mixes of songs you played
 * recently plus more from your most-played artists. Falls back to mixes of trending songs.
 */
object MusicRecs {
    private val _items = MutableStateFlow<List<Video>>(emptyList())
    val items: StateFlow<List<Video>> = _items
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private var key = ""
    private val lock = Mutex()

    suspend fun load(history: List<Video>, trending: List<Video>, force: Boolean = false) = lock.withLock {
        val seeds = history.take(15).shuffled().take(3).ifEmpty { trending.take(10).shuffled().take(2) }
        if (seeds.isEmpty()) return@withLock
        val k = history.take(5).joinToString { it.id }
        if (!force && k == key && _items.value.isNotEmpty()) return@withLock
        _loading.value = true
        try {
            val artists = history.take(40).map { it.channelName.removeSuffix(" - Topic").trim() }.filter { it.isNotBlank() }
                .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(4).shuffled().take(2)
            val played = history.map { it.id }.toSet()
            val buckets = kotlinx.coroutines.coroutineScope {
                val jobs = seeds.map { s -> async { runCatching { YouTube.radio(s.id, 25).drop(1) }.getOrDefault(emptyList()) } } +
                    artists.map { a ->
                        async {
                            runCatching { YouTube.musicSearch(a).items.filterIsInstance<Item.V>().map { it.video }.take(10) }.getOrDefault(emptyList())
                        }
                    }
                jobs.map { it.await() }
            }
            val mixed = mutableListOf<Video>()
            var i = 0
            while (buckets.any { it.size > i }) {
                buckets.forEach { b -> b.getOrNull(i)?.let { mixed += it } }
                i++
            }
            // Mostly songs you haven't played, at most 3 per artist.
            val perArtist = mutableMapOf<String, Int>()
            val result = mixed.distinctBy { it.id }
                .sortedBy { if (it.id in played) 1 else 0 }
                .filter { v -> val n = perArtist.getOrDefault(v.channelName, 0); perArtist[v.channelName] = n + 1; n < 3 && !v.isLive }
                .take(40)
            if (result.isNotEmpty()) {
                _items.value = result
                key = k
            }
        } finally {
            _loading.value = false
        }
    }
}
