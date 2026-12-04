package com.vitube.app.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * Recommendations, worked out on the device from your own history (no account, nothing uploaded).
 *
 * 1. Every video you watched gets a weight: how much of it you watched × how recently (a watch
 *    loses half its weight every two weeks) × how often you came back to it.
 * 2. Seeds are drawn by that weight; their (on-topic) related videos, your favourite categories and
 *    any extra sources become candidates. A candidate earns points from every seed that leads to it.
 * 3. Points go up for channels and topics you watch a lot, channels you follow and new uploads;
 *    down for videos shown to you several times that you never opened, and for channels / topics you
 *    said "Not interested" to. Watched, hidden, blocked, Shorts and live videos are left out.
 * 4. The list is spread out (fewer from the same channel or topic in a row), with an occasional
 *    lower-ranked pick so it doesn't get stuck in a bubble.
 */
object Recommender {
    class Input(
        val history: List<HistoryEntry>,
        val progress: Map<String, Progress>,
        val subscriptions: List<Channel> = emptyList(),
        val hidden: Set<String> = emptySet(),
    )

    /** A list of candidate videos, best first, and how much it counts. */
    class Source(val videos: List<Video>, val weight: Double)

    class Seed(val video: Video, val weight: Double)

    class Result(val videos: List<Video>, val seeds: List<Seed>, val related: Map<String, List<Video>>)

    private const val HALF_LIFE_DAYS = 14.0
    private val DAY = 24 * 3600_000.0

    /** How much of [v] you watched, 0..1 (0.6 when unknown). */
    private fun engagement(v: Video, p: Progress?): Double {
        if (p == null || p.durationMs <= 0) return 0.6
        val r = (p.positionMs.toDouble() / p.durationMs).coerceIn(0.0, 1.0)
        if (r < 0.1 && p.positionMs < 60_000) return 0.12 // opened and left: barely counts
        return if (r >= 0.9) 1.0 else 0.3 + 0.7 * r
    }

    /** Your watched videos with their weights, strongest first. */
    fun seeds(input: Input, now: Long = System.currentTimeMillis()): List<Seed> =
        input.history.filterNot { it.video.isShort || it.video.isLive }.groupBy { it.video.id }.map { (_, entries) ->
            val latest = entries.maxBy { it.watchedAt }
            val ageDays = max(0.0, (now - latest.watchedAt) / DAY)
            val recency = 0.5.pow(ageDays / HALF_LIFE_DAYS).coerceAtLeast(0.03)
            val repeat = min(2.0, 1.0 + 0.3 * (entries.size - 1))
            Seed(latest.video, recency * engagement(latest.video, input.progress[latest.video.id]) * repeat)
        }.sortedByDescending { it.weight }.take(300)

    /** [n] seeds drawn by weight (stronger ones more often, but not always the same ones). */
    fun pick(seeds: List<Seed>, n: Int, rnd: Random = Random(System.nanoTime())): List<Seed> {
        val pool = seeds.take(60).toMutableList()
        val out = mutableListOf<Seed>()
        while (out.size < n && pool.isNotEmpty()) {
            val total = pool.sumOf { it.weight }
            var r = rnd.nextDouble() * total
            val i = pool.indexOfFirst { r -= it.weight; r <= 0 }.let { if (it < 0) pool.lastIndex else it }
            out += pool.removeAt(i)
        }
        return out
    }

    private fun normalise(m: Map<String, Double>): Map<String, Double> {
        val top = m.values.maxOrNull() ?: return emptyMap()
        return if (top <= 0) emptyMap() else m.mapValues { it.value / top }
    }

    /** Rough age of a video in days, from its upload time or text like "3 weeks ago". */
    fun ageDays(v: Video, now: Long = System.currentTimeMillis()): Double? {
        v.uploadedAt?.let { return (now - it) / DAY }
        val m = Regex("""(\d+)\s*(second|minute|hour|day|week|month|year)""").find(v.uploaded?.lowercase().orEmpty()) ?: return null
        val n = m.groupValues[1].toDouble()
        return n * when (m.groupValues[2]) { "second", "minute", "hour" -> 0.04; "day" -> 1.0; "week" -> 7.0; "month" -> 30.0; else -> 365.0 }
    }

    /** Whether [v] can be suggested at all. */
    fun allowed(v: Video, watched: Set<String>, hidden: Set<String>, s: SignalsData = Signals.data): Boolean =
        !v.isShort && !v.isLive && (v.duration == 0L || v.duration > 60) && v.id !in watched && v.id !in hidden &&
            v.id !in s.hiddenVideos && Signals.key(v) !in s.blockedChannels &&
            !Regex("""(?i)#shorts?\b""").containsMatchIn(v.title)

    /** Scores and orders the candidates from [sources] (see the class description). */
    fun rank(input: Input, seeds: List<Seed>, sources: List<Source>, limit: Int = 80, rnd: Random = Random(System.nanoTime())): List<Video> {
        val s = Signals.data
        val now = System.currentTimeMillis()
        val watched = input.history.map { it.video.id }.toSet()
        val hidden = input.hidden

        // What you like: channels and topics, weighted the same way as the seeds.
        val chAff = normalise(seeds.groupBy { Signals.key(it.video) }.mapValues { e -> e.value.sumOf { it.weight } })
        val topicAff = normalise(seeds.mapNotNull { sd -> Topics.of(sd.video)?.let { it.id to sd.weight } }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() })
        val subscribed = input.subscriptions.map { it.id }.toSet()
        // Channels whose videos you keep opening and leaving straight away.
        val quickExits = input.history.groupBy { Signals.key(it.video) }.filter { (_, es) ->
            es.size >= 2 && es.all { e -> engagement(e.video, input.progress[e.video.id]) < 0.15 }
        }.keys

        class Cand(val video: Video, var points: Double, var hits: Int)
        val cands = LinkedHashMap<String, Cand>()
        for (src in sources) {
            src.videos.forEachIndexed { rank, v ->
                if (!allowed(v, watched, hidden, s)) return@forEachIndexed
                val add = src.weight / (1.0 + rank * 0.12)
                val c = cands.getOrPut(v.id) { Cand(v, 0.0, 0) }
                c.points += add; c.hits++
            }
        }
        if (cands.isEmpty()) return emptyList()
        val maxPoints = cands.values.maxOf { it.points }

        fun score(c: Cand): Double {
            val v = c.video
            val ch = Signals.key(v)
            val topic = Topics.of(v)?.id
            var sc = c.points / maxPoints                         // how strongly your watches point here
            if (c.hits >= 2) sc *= 1.0 + 0.15 * min(c.hits - 1, 4) // several of them agree
            sc += 0.35 * (chAff[ch] ?: 0.0)
            if (v.channelId in subscribed) sc += 0.2
            if (topic != null) sc += 0.2 * (topicAff[topic] ?: 0.0)
            ageDays(v, now)?.let { age ->
                sc += when { age < 3 -> 0.3; age < 14 -> 0.2; age < 60 -> 0.08; age > 730 -> -0.15; else -> 0.0 }
            }
            // Shown again and again but never opened.
            s.seen[v.id]?.let { seen -> if (seen.n > 1) sc *= max(0.2, 0.75.pow(seen.n - 1)) }
            s.dislikedChannels[ch]?.let { sc *= 0.5.pow(it) }
            topic?.let { t -> s.dislikedTopics[t]?.let { sc *= 0.75.pow(it) } }
            if (ch in quickExits) sc *= 0.6
            return sc
        }

        val pool = cands.values.map { it.video to score(it) }.sortedByDescending { it.second }.toMutableList()
        val out = mutableListOf<Video>()
        val perChannel = HashMap<String, Int>()
        val lastTopics = ArrayDeque<String?>()
        while (out.size < limit && pool.isNotEmpty()) {
            val explore = out.size % 9 == 8 && pool.size > 12
            val index = if (explore) {
                rnd.nextInt(pool.size / 3, pool.size)
            } else {
                var best = -1; var bestScore = Double.NEGATIVE_INFINITY
                for (i in 0 until min(pool.size, 40)) {
                    val (v, sc) = pool[i]
                    val n = perChannel[Signals.key(v)] ?: 0
                    if (n >= 3) continue
                    val t = Topics.of(v)?.id
                    val adj = sc * 0.55.pow(n) * (if (t != null && t in lastTopics) 0.8 else 1.0)
                    if (adj > bestScore) { bestScore = adj; best = i }
                }
                best
            }
            if (index < 0) break
            val (v, _) = pool.removeAt(index)
            val key = Signals.key(v)
            if ((perChannel[key] ?: 0) >= 3) continue
            perChannel[key] = (perChannel[key] ?: 0) + 1
            out += v
            lastTopics.addLast(Topics.of(v)?.id); if (lastTopics.size > 4) lastTopics.removeFirst()
        }
        return out
    }

    /**
     * The whole thing: draws [seedCount] seeds, fetches their related videos and your two favourite
     * categories, adds [extra] sources and ranks everything.
     */
    suspend fun build(input: Input, seedCount: Int = 6, extra: List<Source> = emptyList(), limit: Int = 80): Result {
        val all = seeds(input)
        if (all.isEmpty()) return Result(emptyList(), emptyList(), emptyMap())
        val picked = pick(all, seedCount)
        val history = input.history.map { it.video }
        val topics = Topics.ranked(history).take(3).shuffled().take(2)
        val sem = Semaphore(4)
        val (related, topicVideos) = coroutineScope {
            val r = picked.map { sd -> async { sem.withPermit { sd.video.id to runCatching { Relevance.relatedFor(sd.video, history) }.getOrDefault(emptyList()) } } }
            val t = topics.map { tp -> async { sem.withPermit { runCatching { Topics.videos(tp) }.getOrDefault(emptyList()) } } }
            r.awaitAll().toMap() to t.awaitAll()
        }
        val top = picked.maxOf { it.weight }.coerceAtLeast(1e-6)
        val sources = picked.map { sd -> Source(related[sd.video.id].orEmpty(), 0.4 + 0.6 * sd.weight / top) } +
            topicVideos.map { Source(it.shuffled(), 0.35) } + extra
        return Result(rank(input, all, sources, limit), picked, related)
    }
}
