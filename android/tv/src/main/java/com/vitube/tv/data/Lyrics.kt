package com.vitube.tv.data

import com.vitube.app.data.Video
import com.vitube.app.data.json
import com.vitube.tv.TvApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import kotlin.math.abs

/** One timed line of synced lyrics. */
data class LyricLine(val timeMs: Long, val text: String)

/** Lyrics of a song: time-synced lines when available, otherwise plain text. */
data class SongLyrics(val synced: List<LyricLine>, val plain: String?, val source: String = "LRCLIB") {
    val isEmpty get() = synced.isEmpty() && plain.isNullOrBlank()
}

/**
 * Lyrics from LRCLIB (lrclib.net): a free, open lyrics database with synced (karaoke-style)
 * lyrics and no API key. Results are cached in memory per song.
 */
object Lyrics {
    @Serializable
    private data class Entry(
        val trackName: String? = null,
        val artistName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null,
    )

    private val cache = HashMap<String, SongLyrics?>()
    private const val API = "https://lrclib.net/api"

    fun cached(id: String): SongLyrics? = cache[id]

    /** Lyrics for [song], or null when none are found. */
    suspend fun get(song: Video): SongLyrics? = withContext(Dispatchers.IO) {
        if (cache.containsKey(song.id)) return@withContext cache[song.id]
        val (artist, title) = guess(song)
        val dur = song.duration.toDouble()
        val result = runCatching {
            // 1) exact match by title, artist and duration
            exact(title, artist, dur)
                // 2) search by title + artist, closest duration
                ?: search(mapOf("track_name" to title, "artist_name" to artist), dur)
                // 3) free-text search
                ?: search(mapOf("q" to "$artist $title"), dur)
                ?: search(mapOf("q" to title), dur)
        }.getOrNull()?.toLyrics()
        cache[song.id] = result
        result
    }

    private fun exact(title: String, artist: String, dur: Double): Entry? {
        if (artist.isBlank() || dur <= 0) return null
        val url = "$API/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title).addQueryParameter("artist_name", artist)
            .addQueryParameter("duration", dur.toLong().toString()).build()
        val body = fetch(url.toString()) ?: return null
        return runCatching { json.decodeFromString<Entry>(body) }.getOrNull()?.takeIf { it.hasLyrics() }
    }

    private fun search(params: Map<String, String>, dur: Double): Entry? {
        if (params.values.any { it.isBlank() }) return null
        val b = "$API/search".toHttpUrl().newBuilder()
        params.forEach { (k, v) -> b.addQueryParameter(k, v) }
        val body = fetch(b.build().toString()) ?: return null
        val list = runCatching { json.decodeFromString<List<Entry>>(body) }.getOrNull().orEmpty().filter { it.hasLyrics() }
        if (list.isEmpty()) return null
        if (dur <= 0) return list.firstOrNull { it.syncedLyrics != null } ?: list.first()
        // Prefer synced lyrics with a duration close to the song's.
        val near = list.filter { abs((it.duration ?: 0.0) - dur) <= 8 }
        return near.firstOrNull { it.syncedLyrics != null } ?: near.firstOrNull()
            ?: list.filter { abs((it.duration ?: 0.0) - dur) <= 30 }.minByOrNull { abs((it.duration ?: 0.0) - dur) }
    }

    private fun fetch(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", "ViMusic/1.0").build()
        TvApp.instance.http.newCall(req).execute().use { r -> return if (r.isSuccessful) r.body.string() else null }
    }

    private fun Entry.hasLyrics() = instrumental || !plainLyrics.isNullOrBlank() || !syncedLyrics.isNullOrBlank()

    private fun Entry.toLyrics(): SongLyrics {
        if (instrumental && plainLyrics.isNullOrBlank()) return SongLyrics(emptyList(), "♪ Instrumental ♪")
        return SongLyrics(parseLrc(syncedLyrics.orEmpty()), plainLyrics)
    }

    private val TIME = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parseLrc(lrc: String): List<LyricLine> = lrc.lineSequence().flatMap { line ->
        val times = TIME.findAll(line).toList()
        if (times.isEmpty()) return@flatMap emptySequence()
        val text = line.substring(times.last().range.last + 1).trim()
        times.asSequence().map { m ->
            val (mm, ss, frac) = m.destructured
            val ms = frac.padEnd(3, '0').take(3).ifBlank { "0" }.toLong()
            LyricLine(mm.toLong() * 60_000 + ss.toLong() * 1000 + ms, text)
        }
    }.sortedBy { it.timeMs }.toList()

    private val NOISE = Regex(
        """\s*[(\[](?:[^)\]]*\b(?:official|video|audio|lyrics?|lyrical|visuali[sz]er|music video|mv|hd|4k|remaster(?:ed)?|full song|from|feat\.?|ft\.?)\b[^)\]]*)[)\]]""",
        RegexOption.IGNORE_CASE,
    )

    /** Best guess of (artist, title) from a YouTube title like "Artist - Song (Official Video) ft. X". */
    fun guess(song: Video): Pair<String, String> {
        var title = song.title.replace(NOISE, "").replace(Regex("""\s*\|.*$"""), "")
        title = title.replace(Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE), "").trim()
        var artist = song.channelName.removeSuffix(" - Topic").trim().removeSuffix("VEVO").removeSuffix("Official").trim()
        val dash = Regex("""\s+[-–—]\s+""").find(title)
        if (dash != null && !song.channelName.endsWith(" - Topic")) {
            artist = title.substring(0, dash.range.first).trim()
            title = title.substring(dash.range.last + 1).trim()
        }
        return artist.substringBefore(",").substringBefore(" & ").trim() to title.trim('"', '“', '”', ' ')
    }
}
