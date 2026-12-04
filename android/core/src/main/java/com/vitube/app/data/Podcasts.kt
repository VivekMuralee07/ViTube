package com.vitube.app.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import java.util.concurrent.ConcurrentHashMap

/** Podcast shows and their latest full episodes (clips and Shorts left out). Raj Shamani's comes first. */
object Podcasts {
    data class Show(val name: String, val host: String, val handle: String)

    val shows = listOf(
        Show("Figuring Out", "Raj Shamani", "@RajShamani"),
        Show("The Ranveer Show", "Ranveer Allahbadia", "@BeerBiceps"),
        Show("WTF is", "Nikhil Kamath", "@nikhil.kamath"),
        Show("Dostcast", "Vinamra Kasanaa", "@Dostcast"),
        Show("The Diary Of A CEO", "Steven Bartlett", "@TheDiaryOfACEO"),
        Show("Lex Fridman Podcast", "Lex Fridman", "@lexfridman"),
        Show("Huberman Lab", "Andrew Huberman", "@hubermanlab"),
    )
    val featured get() = shows.first()

    private val channels = ConcurrentHashMap<String, ChannelPage>()
    private val cache = ConcurrentHashMap<String, Pair<Long, List<Video>>>()

    private suspend fun page(show: Show): ChannelPage = channels[show.handle] ?: run {
        runCatching { YouTube.channel(show.handle) }.getOrElse {
            // Handle changed: find the channel by name.
            val c = YouTube.search("${show.name} ${show.host} podcast", SearchFilter.CHANNELS).first.items.filterIsInstance<Item.C>().first().channel
            YouTube.channel(c.id)
        }
    }.also { channels[show.handle] = it }

    /** The show's channel (name, picture). */
    suspend fun channel(show: Show): Channel = page(show).channel

    /** Latest full episodes (20 minutes or longer; shorter ones only if there are no long ones). Cached 30 minutes. */
    suspend fun episodes(show: Show): List<Video> {
        cache[show.handle]?.let { (at, v) -> if (System.currentTimeMillis() - at < 30 * 60_000) return v }
        val p = page(show)
        val vids = YouTube.channelTab(p, ChannelTabs.VIDEOS).items.filterIsInstance<Item.V>().map { it.video }.filter { !it.isShort && !it.isLive }
        val long = vids.filter { it.duration >= 20 * 60 }
        val out = (if (long.size >= 4) long else vids.filter { it.duration == 0L || it.duration >= 8 * 60 }).distinctBy { it.id }
        if (out.isNotEmpty()) cache[show.handle] = System.currentTimeMillis() to out
        return out
    }

    /** Every show with its episodes, in order (shows that fail to load are left out). */
    suspend fun all(): List<Pair<Show, List<Video>>> = coroutineScope {
        shows.map { s -> async { s to runCatching { episodes(s) }.getOrDefault(emptyList()) } }.awaitAll().filter { it.second.isNotEmpty() }
    }

    /** Newest episodes across all shows. */
    suspend fun latest(limit: Int = 30): List<Video> = all().flatMap { it.second.take(6) }.sortedByDescending { it.uploadedAt ?: 0L }.take(limit)
}
