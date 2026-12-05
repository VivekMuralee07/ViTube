package com.vitube.app.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.serializer
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

/**
 * Suggestion categories. YouTube's old per-category "trending" pages are gone (they now return a
 * mixed list, which put devotional songs under Gaming), so each category is built from searches
 * that really are about that topic, newest first. Categories you watch most come first.
 */
object Topics {
    data class Topic(val id: String, val title: String, val queries: List<String>, val keywords: List<String>)

    val all = listOf(
        Topic("cricket", "Cricket", listOf("cricket highlights", "cricket match analysis", "India cricket news", "IPL highlights"),
            listOf("cricket", "ipl", "wtc", "odi", "t20", "kohli", "gambhir", "rohit", "bcci", "wicket", "bumrah", "test match")),
        Topic("chess", "Chess", listOf("chess game analysis", "chess tournament highlights", "chess world championship"),
            listOf("chess", "gukesh", "magnus", "carlsen", "sindarov", "fide", "grandmaster", "hikaru", "agadmator", "praggnanandhaa")),
        Topic("tech", "Tech", listOf("tech review", "smartphone review", "new gadgets", "AI news this week"),
            listOf("iphone", "android", "tech", "laptop", "samsung", "gadget", "pixel", "unboxing", "smartphone", "openai", "chatgpt")),
        Topic("science", "Science", listOf("science explained", "space documentary", "physics explained", "kurzgesagt"),
            listOf("science", "space", "universe", "physics", "nasa", "planet", "biology", "kurzgesagt", "black hole", "evolution")),
        Topic("gaming", "Gaming", listOf("gameplay walkthrough", "GTA gameplay", "minecraft", "new game trailer"),
            listOf("gameplay", "gaming", "gta", "minecraft", "valorant", "bgmi", "playthrough", "ps5", "xbox", "walkthrough", "fortnite")),
        Topic("comedy", "Comedy", listOf("stand up comedy", "comedy sketch", "comedy podcast"),
            listOf("comedy", "standup", "stand-up", "stand up", "funny", "roast", "sketch")),
        Topic("movies", "Movies & shows", listOf("official trailer", "movie review", "web series review"),
            listOf("trailer", "movie", "film", "netflix", "series", "bollywood", "cinema", "box office")),
        Topic("news", "News", listOf("news today India", "world news today", "news explained"),
            listOf("news", "election", "government", "minister", "politics", "breaking", "parliament")),
        Topic("business", "Business & money", listOf("stock market explained", "business case study", "personal finance tips"),
            listOf("stock", "market", "business", "finance", "money", "startup", "investing", "economy", "sensex", "nifty")),
        Topic("food", "Food", listOf("street food India", "easy recipe", "cooking show"),
            listOf("recipe", "food", "cooking", "kitchen", "chef", "street food")),
        Topic("travel", "Travel", listOf("travel vlog", "travel documentary"),
            listOf("travel", "vlog", "trip", "tour", "himalaya", "trek")),
        Topic("fitness", "Fitness & health", listOf("workout routine", "health tips doctor"),
            listOf("workout", "fitness", "gym", "health", "diet", "yoga", "protein")),
        Topic("cars", "Cars & bikes", listOf("car review", "bike review"),
            listOf("car", "bike", "engine", "tesla", "suv", "mahindra", "royal enfield", "motorcycle")),
        Topic("football", "Football", listOf("football highlights", "premier league highlights"),
            listOf("football", "messi", "ronaldo", "premier league", "fifa", "uefa", "la liga")),
        Topic("music", "Music", listOf("new songs this week", "official music video"),
            listOf("song", "music", "official video", "lyrics", "album")),
    )

    private val patterns by lazy { all.associate { t -> t.id to t.keywords.map { k -> Regex("""(?<![\p{L}\p{N}])${Regex.escape(k)}(?![\p{L}\p{N}])""") } } }
    private fun hits(t: Topic, text: String) = patterns.getValue(t.id).count { it.containsMatchIn(text) }

    /** The topic a video is about, if any (by its title and channel). */
    fun of(v: Video): Topic? {
        val text = (v.title + " " + v.channelName).lowercase()
        return all.map { it to hits(it, text) }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    /** All topics, the ones you watch most first (the rest in random order). */
    fun ranked(history: List<Video>): List<Topic> {
        val texts = history.take(150).map { (it.title + " " + it.channelName).lowercase() }
        val score = all.associateWith { t -> texts.count { hits(t, it) > 0 } }
        val (liked, rest) = all.partition { score.getValue(it) > 0 }
        return liked.sortedByDescending { score.getValue(it) } + rest.shuffled()
    }

    private val cache = ConcurrentHashMap<String, Pair<Long, List<Video>>>()

    /** Recent, long-enough videos for [topic] (two of its searches mixed; cached 30 minutes). */
    suspend fun videos(topic: Topic, limit: Int = 24): List<Video> {
        cache[topic.id]?.let { (at, v) -> if (System.currentTimeMillis() - at < 30 * 60_000) return v }
        val lists = coroutineScope {
            topic.queries.shuffled().take(2).map { q ->
                async { runCatching { YouTube.search(q, SearchFilter.VIDEOS).first.items.filterIsInstance<Item.V>().map { it.video } }.getOrDefault(emptyList()) }
            }.awaitAll()
        }
        val mixed = mutableListOf<Video>()
        var i = 0
        while (lists.any { it.size > i }) { lists.forEach { l -> l.getOrNull(i)?.let { mixed += it } }; i++ }
        val good = mixed.distinctBy { it.id }.filter { !it.isShort && !it.isLive && (it.duration == 0L || it.duration >= 120) }
        // Prefer the last few months when upload dates are known.
        val cutoff = System.currentTimeMillis() - 180L * 24 * 3600_000
        val recent = good.filter { (it.uploadedAt ?: Long.MAX_VALUE) >= cutoff }
        val perChannel = mutableMapOf<String, Int>()
        val out = (if (recent.size >= 8) recent else good).filter { v ->
            val c = v.channelId.ifBlank { v.channelName }; val n = perChannel.getOrDefault(c, 0); perChannel[c] = n + 1; n < 2
        }.take(limit)
        if (out.isNotEmpty()) cache[topic.id] = System.currentTimeMillis() to out
        return out
    }

    /** Several topic rows at once: (title, videos), in [topics] order, empty rows dropped. */
    suspend fun rows(topics: List<Topic>): List<Pair<String, List<Video>>> = coroutineScope {
        val sem = Semaphore(4)
        topics.map { t -> async { sem.withPermit { t.title to videos(t) } } }.awaitAll().filter { it.second.size >= 4 }
    }
}

/**
 * Keeps "related videos" on topic. Without an account, YouTube's related list is padded with
 * whatever is popular in your region (e.g. political videos after a cricket video), so related
 * videos are kept only if they share words, the channel or the topic with the video you watched,
 * and are in a language (script) you actually watch. If too few are left, a search for the
 * video's key words fills the row.
 */
object Relevance {
    private val STOP = setOf(
        "the", "and", "for", "with", "you", "your", "this", "that", "what", "why", "how", "are", "was", "has", "have", "from", "after",
        "into", "about", "will", "not", "but", "all", "out", "his", "her", "its", "our", "they", "them", "who", "new", "full", "video",
        "official", "episode", "part", "best", "most", "more", "just", "can", "get", "got", "one", "two", "vs", "ft", "feat", "live",
        "today", "now", "here", "there", "when", "where", "which", "watch", "ever", "every", "first", "last", "time", "make", "made",
    )

    fun words(s: String): Set<String> = s.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length >= 3 && it !in STOP && !it.all(Char::isDigit) }.toSet()

    /** The main writing system of a title (Latin, Tamil, Devanagari …); null if it has no letters. */
    fun script(s: String): Character.UnicodeScript? =
        s.filter { it.isLetter() }.map { Character.UnicodeScript.of(it.code) }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

    /** Scripts you watch regularly (at least 10% of your history), plus Latin. */
    fun scripts(history: List<Video>): Set<Character.UnicodeScript> {
        val s = history.take(150).mapNotNull { script(it.title) }
        val counts = s.groupingBy { it }.eachCount()
        return counts.filter { it.value >= maxOf(2, s.size / 10) }.keys + Character.UnicodeScript.LATIN
    }

    fun filter(seed: Video, candidates: List<Video>, allowed: Set<Character.UnicodeScript>): List<Video> {
        val sw = words(seed.title)
        val seedTopic = Topics.of(seed)
        val seedScript = script(seed.title)
        return candidates.map { c ->
            val overlap = (words(c.title + " " + c.channelName) intersect sw).size
            val sameChannel = c.channelId.isNotBlank() && c.channelId == seed.channelId
            val sameTopic = seedTopic != null && Topics.of(c) == seedTopic
            val sc = script(c.title)
            val scriptOk = sc == null || sc == seedScript || sc in allowed
            c to (if (!scriptOk) -1 else overlap * 2 + (if (sameChannel) 3 else 0) + (if (sameTopic) 2 else 0))
        }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    }

    private val cache = ConcurrentHashMap<String, List<Video>>()

    @kotlinx.serialization.Serializable
    private class Saved(val at: Long, val videos: List<Video>)
    private var file: java.io.File? = null
    private val saved = ConcurrentHashMap<String, Saved>()
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val DAY = 24 * 3600_000L
    private val saveScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    private var saveJob: kotlinx.coroutines.Job? = null

    /**
     * Keeps related lists on the device for a day: they hardly change, and fetching one means
     * loading the whole video page, the slowest part of building Home.
     */
    fun init(dir: java.io.File) {
        val f = java.io.File(dir, "related.json"); file = f
        runCatching {
            val now = System.currentTimeMillis()
            json.decodeFromString(kotlinx.serialization.builtins.MapSerializer(String.serializer(), Saved.serializer()), f.readText()).forEach { (k, v) -> if (now - v.at < DAY) saved[k] = v }
        }
    }

    private fun persist() {
        val f = file ?: return
        saveJob?.cancel()
        saveJob = saveScope.launch {
            kotlinx.coroutines.delay(3000)
            val keep = saved.entries.sortedByDescending { it.value.at }.take(300).associate { it.key to it.value }
            runCatching { f.writeText(json.encodeToString(kotlinx.serialization.builtins.MapSerializer(String.serializer(), Saved.serializer()), keep)) }
        }
    }

    /** On-topic videos to watch after [seed] (related videos, filtered, topped up by a search). */
    suspend fun relatedFor(seed: Video, history: List<Video>, min: Int = 8): List<Video> {
        cache[seed.id]?.let { return it }
        saved[seed.id]?.let { s -> if (System.currentTimeMillis() - s.at < DAY) { cache[seed.id] = s.videos; return s.videos } }
        val allowed = scripts(history)
        val related = runCatching { YouTube.related(YouTube.stream(seed.id)).filterIsInstance<Item.V>().map { it.video } }.getOrDefault(emptyList())
        var out = filter(seed, related, allowed)
        if (out.size < min) {
            val q = words(seed.title).sortedByDescending { it.length }.take(5).joinToString(" ").ifBlank { seed.title }
            val found = runCatching { YouTube.search(q, SearchFilter.VIDEOS).first.items.filterIsInstance<Item.V>().map { it.video } }.getOrDefault(emptyList())
            out = (out + found.filter { it.id != seed.id && (script(it.title).let { s -> s == null || s in allowed || s == script(seed.title) }) }).distinctBy { it.id }
        }
        if (out.isNotEmpty()) {
            cache[seed.id] = out
            if (file != null) { saved[seed.id] = Saved(System.currentTimeMillis(), out); persist() }
        }
        return out
    }
}
