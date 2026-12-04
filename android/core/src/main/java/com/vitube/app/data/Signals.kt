package com.vitube.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class Seen(val n: Int, val at: Long)

@Serializable
data class SignalsData(
    /** How often each suggested video was shown (counted at most once per half hour). */
    val seen: Map<String, Seen> = emptyMap(),
    /** Videos marked "Not interested". */
    val hiddenVideos: Set<String> = emptySet(),
    /** How often you said "Not interested" to a channel's / topic's videos. */
    val dislikedChannels: Map<String, Int> = emptyMap(),
    val dislikedTopics: Map<String, Int> = emptyMap(),
    /** "Don't recommend this channel": channel key → name. */
    val blockedChannels: Map<String, String> = emptyMap(),
)

/**
 * Feedback the recommendations learn from, kept only on this device: what was shown to you,
 * "Not interested" and "Don't recommend this channel".
 */
object Signals {
    private var file: File? = null
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var saveJob: Job? = null
    private val _state = MutableStateFlow(SignalsData())
    val state: StateFlow<SignalsData> = _state
    val data get() = _state.value

    fun init(context: Context) {
        val f = File(context.filesDir, "signals.json")
        file = f
        _state.value = runCatching { json.decodeFromString<SignalsData>(f.readText()) }.getOrDefault(SignalsData())
    }

    fun key(v: Video) = v.channelId.ifBlank { v.channelName }

    private fun edit(change: (SignalsData) -> SignalsData) {
        synchronized(this) { _state.value = change(_state.value) }
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(2000)
            val f = file ?: return@launch
            runCatching { f.writeText(json.encodeToString(SignalsData.serializer(), _state.value)) }
        }
    }

    /** A video card was on screen. */
    fun seen(id: String) {
        val now = System.currentTimeMillis()
        val s = data.seen[id]
        if (s != null && now - s.at < 30 * 60_000) return
        edit { d ->
            val m = d.seen + (id to Seen((s?.n ?: 0) + 1, now))
            d.copy(seen = if (m.size > 4000) m.entries.sortedByDescending { it.value.at }.take(3000).associate { it.key to it.value } else m)
        }
    }

    fun notInterested(v: Video) = edit { d ->
        val ch = key(v)
        val topic = Topics.of(v)?.id
        d.copy(
            hiddenVideos = (d.hiddenVideos + v.id).let { if (it.size > 5000) it.drop(it.size - 5000).toSet() else it },
            dislikedChannels = if (ch.isBlank()) d.dislikedChannels else d.dislikedChannels + (ch to (d.dislikedChannels[ch] ?: 0) + 1),
            dislikedTopics = if (topic == null) d.dislikedTopics else d.dislikedTopics + (topic to (d.dislikedTopics[topic] ?: 0) + 1),
        )
    }

    fun blockChannel(v: Video) = edit { d -> d.copy(blockedChannels = d.blockedChannels + (key(v) to v.channelName.ifBlank { key(v) })) }

    fun unblockChannel(key: String) = edit { d -> d.copy(blockedChannels = d.blockedChannels - key) }

    /** Forget all feedback (start recommendations fresh from your watch history). */
    fun reset() = edit { SignalsData() }
}
