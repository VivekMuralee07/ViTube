package com.vitube.tv.data

import com.vitube.app.data.Item
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.tv.TvApp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** The rows on the TV's Home screen. */
object TvFeed {
    /** Related videos of what you watched most recently (newest first). */
    val recommended = MutableStateFlow<List<Video>>(emptyList())
    /** Latest uploads from your subscriptions. */
    val subscriptions = MutableStateFlow<List<Video>?>(null)
    /** YouTube charts by topic: (title, videos). */
    val charts = MutableStateFlow<List<Pair<String, List<Video>>>>(emptyList())
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val lock = Mutex()
    private val related = HashMap<String, List<Video>>()
    private var subsKey = ""
    private var subsAt = 0L

    suspend fun load(force: Boolean = false) = lock.withLock {
        _loading.value = true
        try {
            coroutineScope {
                val a = async { loadRecs(force) }
                val b = async { loadSubs(force) }
                val c = async { if (force || charts.value.isEmpty() || System.currentTimeMillis() - chartsAt > 30 * 60_000) loadCharts() }
                a.await(); b.await(); c.await()
            }
        } finally { _loading.value = false }
    }

    /** "Because you watched …" rows: (seed video title, related videos). */
    val becauseRows = MutableStateFlow<List<Pair<String, List<Video>>>>(emptyList())
    private var mixedAt = 0L
    private var historyKey = ""

    /**
     * Random picks based on what you watch: a few recent videos plus random older ones from your
     * history are used as seeds; their related videos are shuffled into "Mix for you", and each
     * seed also gets its own "Because you watched" row. Re-mixed whenever you come back to Home
     * (at most every 2 minutes) or when you've watched something new.
     */
    private suspend fun loadRecs(force: Boolean) {
        val d = TvApp.instance.store.data
        val watchedVideos = d.history.map { it.video }.filterNot { it.isShort || it.isLive }.distinctBy { it.id }
        if (watchedVideos.isEmpty()) { recommended.value = emptyList(); becauseRows.value = emptyList(); return }
        val hk = watchedVideos.take(3).joinToString { it.id }
        val fresh = hk != historyKey
        if (!force && !fresh && recommended.value.isNotEmpty() && System.currentTimeMillis() - mixedAt < 2 * 60_000) return
        val rnd = kotlin.random.Random(System.nanoTime())
        // 3 of your latest 5 + 4 random ones from the last 80 you watched.
        val recent = watchedVideos.take(5).shuffled(rnd).take(3)
        val older = watchedVideos.drop(5).take(80).shuffled(rnd).take(4)
        val seeds = (recent + older).distinctBy { it.id }
        val sem = Semaphore(4)
        val lists = coroutineScope {
            seeds.map { s ->
                async {
                    // Only on-topic related videos (see Relevance).
                    related[s.id] ?: sem.withPermit { runCatching { com.vitube.app.data.Relevance.relatedFor(s, watchedVideos) }.getOrDefault(emptyList()) }
                        .also { if (it.isNotEmpty()) related[s.id] = it }
                }
            }.map { it.await() }
        }
        val watched = d.history.map { it.video.id }.toSet()
        fun clean(l: List<Video>) = l.filter { !it.isShort && !it.isLive && it.id !in watched && (it.duration == 0L || it.duration > 60) }
        val cleaned = lists.map { clean(it).shuffled(rnd) }
        // Mix: take from each seed in turn (in random order), then shuffle lightly.
        val out = mutableListOf<Video>()
        var i = 0
        while (cleaned.any { it.size > i } && out.size < 60) { cleaned.shuffled(rnd).forEach { l -> l.getOrNull(i)?.let { out += it } }; i++ }
        val perChannel = mutableMapOf<String, Int>()
        recommended.value = out.distinctBy { it.id }.filter { v ->
            val c = v.channelId.ifBlank { v.channelName }
            val n = perChannel.getOrDefault(c, 0); perChannel[c] = n + 1; n < 3
        }
        becauseRows.value = seeds.zip(cleaned).filter { it.second.size >= 4 }.take(3).map { (seed, vids) -> seed.title to vids.take(20) }
        historyKey = hk
        mixedAt = System.currentTimeMillis()
    }

    private suspend fun loadSubs(force: Boolean) {
        val subs = TvApp.instance.store.data.subscriptions
        val k = subs.joinToString { it.id }
        if (subs.isEmpty()) { subscriptions.value = emptyList(); return }
        if (!force && k == subsKey && subscriptions.value != null && System.currentTimeMillis() - subsAt < 15 * 60_000) return
        runCatching { YouTube.subscriptionFeed(subs) { _, partial -> if (subscriptions.value.isNullOrEmpty() && partial.isNotEmpty()) subscriptions.value = partial } }
            .onSuccess { subscriptions.value = it.filterNot { v -> v.isShort }; subsKey = k; subsAt = System.currentTimeMillis() }
            .onFailure { if (subscriptions.value == null) subscriptions.value = emptyList() }
    }

    private var chartsAt = 0L

    /**
     * Category rows (Cricket, Tech, Science, Gaming …), the ones you watch most first, plus the
     * latest podcast episodes. Each row really is about its topic (built from topic searches).
     */
    private suspend fun loadCharts() {
        val history = TvApp.instance.store.data.history.map { it.video }
        val topics = com.vitube.app.data.Topics.ranked(history).take(10)
        val out = coroutineScope {
            val rows = async { com.vitube.app.data.Topics.rows(topics) }
            val pods = async { runCatching { com.vitube.app.data.Podcasts.latest(25) }.getOrDefault(emptyList()) }
            val r = rows.await().toMutableList()
            val p = pods.await()
            if (p.isNotEmpty()) r.add(minOf(2, r.size), "Podcasts" to p)
            r
        }
        if (out.isNotEmpty()) { charts.value = out; chartsAt = System.currentTimeMillis() }
    }
}
