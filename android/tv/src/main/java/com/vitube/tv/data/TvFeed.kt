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
    private var recKey = ""
    private var subsKey = ""
    private var subsAt = 0L

    suspend fun load(force: Boolean = false) = lock.withLock {
        _loading.value = true
        try {
            coroutineScope {
                val a = async { loadRecs(force) }
                val b = async { loadSubs(force) }
                val c = async { if (force || charts.value.isEmpty()) loadCharts() }
                a.await(); b.await(); c.await()
            }
        } finally { _loading.value = false }
    }

    private suspend fun loadRecs(force: Boolean) {
        val d = TvApp.instance.store.data
        val seeds = d.history.map { it.video }.filterNot { it.isShort || it.isLive }.distinctBy { it.id }.take(6)
        val k = seeds.joinToString { it.id }
        if (seeds.isEmpty()) { recommended.value = emptyList(); return }
        if (!force && k == recKey && recommended.value.isNotEmpty()) return
        val sem = Semaphore(4)
        val lists = coroutineScope {
            seeds.map { s ->
                async {
                    related[s.id] ?: sem.withPermit {
                        runCatching { YouTube.related(YouTube.stream(s.id)).filterIsInstance<Item.V>().map { it.video } }.getOrDefault(emptyList())
                    }.also { if (it.isNotEmpty()) related[s.id] = it }
                }
            }.map { it.await() }
        }
        val watched = d.history.map { it.video.id }.toSet()
        val cleaned = lists.map { l -> l.filter { !it.isShort && !it.isLive && it.id !in watched && (it.duration == 0L || it.duration > 60) } }
        val out = mutableListOf<Video>()
        var i = 0
        while (cleaned.any { it.size > i } && out.size < 60) { cleaned.forEach { l -> l.getOrNull(i)?.let { out += it } }; i++ }
        recommended.value = out.distinctBy { it.id }
        recKey = k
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

    private suspend fun loadCharts() {
        val out = coroutineScope {
            YouTube.kiosks.filter { it.first != "live" }.map { (id, title) ->
                async { title to runCatching { YouTube.kiosk(id).filterNot { it.isShort } }.getOrDefault(emptyList()) }
            }.map { it.await() }
        }
        charts.value = out.filter { it.second.isNotEmpty() }
    }
}
