package com.vitube.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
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
