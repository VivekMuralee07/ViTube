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

@kotlinx.serialization.Serializable
private class SavedRow(val title: String, val videos: List<Video>)

@kotlinx.serialization.Serializable
private class SavedHome(
    val recommended: List<Video> = emptyList(),
    val because: List<SavedRow> = emptyList(),
    val subscriptions: List<Video>? = null,
    val charts: List<SavedRow> = emptyList(),
)

/**
 * The rows on the TV's Home screen. The last Home is saved on the TV and shown the moment the app
 * opens; fresh rows are then fetched in the background and swapped in.
 */
object TvFeed {
    private var file: java.io.File? = null
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    /** Shows the Home saved last time (call at app start, before anything is drawn). */
    fun init(context: android.content.Context) {
        val f = java.io.File(context.filesDir, "tv_home.json"); file = f
        runCatching {
            val h = json.decodeFromString(SavedHome.serializer(), f.readText())
            recommended.value = h.recommended
            becauseRows.value = h.because.map { it.title to it.videos }
            subscriptions.value = h.subscriptions
            charts.value = h.charts.map { it.title to it.videos }
        }
    }

    private fun save() {
        val f = file ?: return
        val h = SavedHome(
            recommended.value.take(60), becauseRows.value.map { SavedRow(it.first, it.second) },
            subscriptions.value?.take(60), charts.value.map { SavedRow(it.first, it.second.take(25)) },
        )
        runCatching { f.writeText(json.encodeToString(SavedHome.serializer(), h)) }
    }

    /** Related videos of what you watched most recently (newest first). */
    val recommended = MutableStateFlow<List<Video>>(emptyList())
    /** Latest uploads from your subscriptions. */
    val subscriptions = MutableStateFlow<List<Video>?>(null)
    /** YouTube charts by topic: (title, videos). */
    val charts = MutableStateFlow<List<Pair<String, List<Video>>>>(emptyList())
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val lock = Mutex()
    private var subsKey = ""
    private var subsAt = 0L

    /** Takes videos out of the Home rows right away (after "Not interested" / "Don't recommend"). */
    fun remove(drop: (Video) -> Boolean) {
        recommended.value = recommended.value.filterNot(drop)
        becauseRows.value = becauseRows.value.map { it.first to it.second.filterNot(drop) }.filter { it.second.isNotEmpty() }
        charts.value = charts.value.map { it.first to it.second.filterNot(drop) }.filter { it.second.isNotEmpty() }
        subscriptions.value = subscriptions.value?.filterNot(drop)
    }

    suspend fun load(force: Boolean = false) = lock.withLock {
        _loading.value = true
        try {
            coroutineScope {
                val a = async { loadRecs(force) }
                val b = async { loadSubs(force) }
                val c = async { if (force || charts.value.isEmpty() || System.currentTimeMillis() - chartsAt > 30 * 60_000) loadCharts() }
                a.await(); b.await(); c.await()
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { save() }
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
        // Scored by the shared recommender (see com.vitube.app.data.Recommender).
        val input = com.vitube.app.data.Recommender.Input(d.history, d.progress, d.subscriptions)
        val result = com.vitube.app.data.Recommender.build(input, seedCount = 7, limit = 60)
        recommended.value = result.videos
        val watched = d.history.map { it.video.id }.toSet()
        becauseRows.value = result.seeds.sortedByDescending { it.weight }.mapNotNull { sd ->
            val vids = result.related[sd.video.id].orEmpty().filter { com.vitube.app.data.Recommender.allowed(it, watched, emptySet()) }
            if (vids.size >= 4) sd.video.title to vids.take(20) else null
        }.take(3)
        historyKey = hk
        mixedAt = System.currentTimeMillis()
    }

    private suspend fun loadSubs(force: Boolean) {
        val subs = TvApp.instance.store.data.subscriptions
        val k = subs.joinToString { it.id }
        if (subs.isEmpty()) { subscriptions.value = emptyList(); return }
        if (!force && k == subsKey && subscriptions.value != null && System.currentTimeMillis() - subsAt < 15 * 60_000) return
        // With nothing on screen yet, the row fills in as channels answer (every ~0.7 s);
        // otherwise the saved row stays until the new one is complete.
        val growing = subscriptions.value.isNullOrEmpty()
        var shownAt = 0L
        runCatching {
            YouTube.subscriptionFeed(subs) { _, partial ->
                val now = System.currentTimeMillis()
                if (growing && partial.isNotEmpty() && now - shownAt > 700) { shownAt = now; subscriptions.value = partial.filterNot { v -> v.isShort } }
            }
        }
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
        val fresh = charts.value.isEmpty()
        val out = coroutineScope {
            val pods = async { runCatching { com.vitube.app.data.Podcasts.latest(25) }.getOrDefault(emptyList()) }
            // Your top 3 categories first (shown straight away on a first start), then the rest.
            val first = com.vitube.app.data.Topics.rows(topics.take(3)).toMutableList()
            if (fresh && first.isNotEmpty()) charts.value = first.toList()
            val r = (first + com.vitube.app.data.Topics.rows(topics.drop(3))).toMutableList()
            val p = pods.await()
            if (p.isNotEmpty()) r.add(minOf(2, r.size), "Podcasts" to p)
            r
        }
        if (out.isNotEmpty()) { charts.value = out; chartsAt = System.currentTimeMillis() }
    }
}
