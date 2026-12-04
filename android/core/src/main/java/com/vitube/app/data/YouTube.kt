package com.vitube.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.feed.FeedInfo
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.concurrent.ConcurrentHashMap

/** A page of results plus a way to fetch the next one. */
class Paged<T>(val items: List<T>, val next: (suspend () -> Paged<T>)?)

enum class SearchFilter(val label: String, val contentFilter: String) {
    ALL("All", "all"), VIDEOS("Videos", "videos"), CHANNELS("Channels", "channels"), PLAYLISTS("Playlists", "playlists"),
}

data class ChannelPage(val info: ChannelInfo, val channel: Channel, val banner: String?, val description: String, val tabs: List<ListLinkHandler>)

/** Everything ViTube needs from YouTube, extracted on-device with NewPipeExtractor. */
object YouTube {
    private val service get() = ServiceList.YouTube
    private val streamCache = ConcurrentHashMap<String, Pair<Long, StreamInfo>>()

    fun setLocale(language: String, region: String) {
        NewPipe.setupLocalization(Localization(language, region), ContentCountry(region))
    }

    // ───────── helpers ─────────
    fun bestImage(images: List<Image>?, targetWidth: Int = 480): String? {
        if (images.isNullOrEmpty()) return null
        val sorted = images.sortedBy { if (it.width > 0) it.width else it.height * 16 / 9 }
        return (sorted.firstOrNull { (if (it.width > 0) it.width else it.height * 16 / 9) >= targetWidth } ?: sorted.last()).url
    }

    fun videoId(url: String): String? = runCatching { service.streamLHFactory.getId(url) }.getOrNull()
        ?: Regex("""(?:v=|youtu\.be/|shorts/|live/|embed/)([\w-]{11})""").find(url)?.groupValues?.get(1)

    fun channelId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        Regex("""(UC[\w-]{22})""").find(url)?.let { return it.groupValues[1] }
        return runCatching { service.channelLHFactory.getId(url) }.getOrNull()
    }

    fun playlistId(url: String): String? = Regex("""[?&]list=([\w-]+)""").find(url)?.groupValues?.get(1)
        ?: runCatching { service.playlistLHFactory.getId(url) }.getOrNull()

    private fun StreamInfoItem.toVideo(fallbackChannel: Channel? = null): Video? {
        val id = videoId(url) ?: return null
        return Video(
            id = id,
            title = name,
            channelId = channelId(uploaderUrl) ?: fallbackChannel?.id.orEmpty(),
            channelName = uploaderName ?: fallbackChannel?.name.orEmpty(),
            channelAvatar = bestImage(uploaderAvatars, 68) ?: fallbackChannel?.avatar,
            thumbnail = bestImage(thumbnails, 1280),
            duration = duration.coerceAtLeast(0),
            views = viewCount,
            uploaded = textualUploadDate,
            uploadedAt = uploadDate?.instant?.toEpochMilli(),
            // The subscription (RSS) feed only marks Shorts by their /shorts/ link.
            isShort = isShortFormContent || url.contains("/shorts/"),
            isLive = streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM,
        )
    }

    private fun ChannelInfoItem.toChannel(): Channel? {
        val id = channelId(url) ?: return null
        return Channel(id = id, name = name, avatar = bestImage(thumbnails, 176), subscribers = subscriberCount)
    }

    private fun PlaylistInfoItem.toPlaylist(): PlaylistRef? {
        val id = playlistId(url) ?: return null
        return PlaylistRef(id = id, title = name, thumbnail = bestImage(thumbnails), uploader = uploaderName.orEmpty(), count = streamCount)
    }

    fun toItem(item: InfoItem, fallbackChannel: Channel? = null): Item? = when (item) {
        is StreamInfoItem -> item.toVideo(fallbackChannel)?.let { Item.V(it) }
        is ChannelInfoItem -> item.toChannel()?.let { Item.C(it) }
        is PlaylistInfoItem -> item.toPlaylist()?.let { Item.P(it) }
        else -> null
    }

    // ───────── search ─────────
    suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        runCatching { service.suggestionExtractor.suggestionList(query) }.getOrDefault(emptyList())
    }

    suspend fun search(query: String, filter: SearchFilter = SearchFilter.ALL): Pair<Paged<Item>, String?> = withContext(Dispatchers.IO) {
        val handler = service.searchQHFactory.fromQuery(query, listOf(filter.contentFilter), "")
        val info = SearchInfo.getInfo(service, handler)
        val correction = info.searchSuggestion?.takeIf { it.isNotBlank() }
        Paged(info.relatedItems.mapNotNull { toItem(it) }, searchNext(handler, info.nextPage)) to correction
    }

    private fun searchNext(handler: SearchQueryHandler, page: Page?): (suspend () -> Paged<Item>)? {
        if (!Page.isValid(page)) return null
        return {
            withContext(Dispatchers.IO) {
                val more = SearchInfo.getMoreItems(service, handler, page)
                Paged(more.items.mapNotNull { toItem(it) }, searchNext(handler, more.nextPage))
            }
        }
    }

    /** YouTube Music song search (results play as audio in the Music tab). */
    /** YouTube Music search. [filter]: music_songs, music_videos, music_albums, music_playlists or music_artists. */
    suspend fun musicSearch(query: String, filter: String = "music_songs"): Paged<Item> = withContext(Dispatchers.IO) {
        val handler = service.searchQHFactory.fromQuery(query, listOf(filter), "")
        val info = SearchInfo.getInfo(service, handler)
        Paged(info.relatedItems.mapNotNull { toItem(it) }, searchNext(handler, info.nextPage))
    }

    /** Shorts for the Shorts tab when the subscription feed has few. */
    suspend fun discoverShorts(): List<Video> = withContext(Dispatchers.IO) {
        val handler = service.searchQHFactory.fromQuery("#shorts", listOf("videos"), "")
        SearchInfo.getInfo(service, handler).relatedItems.mapNotNull { toItem(it) }
            .filterIsInstance<Item.V>().map { it.video }.filter { it.isShort || it.duration in 1..60 }
            .map { it.copy(isShort = true) }
    }

    // ───────── videos ─────────
    suspend fun stream(id: String, force: Boolean = false): StreamInfo = withContext(Dispatchers.IO) {
        val cached = streamCache[id]
        if (!force && cached != null && System.currentTimeMillis() - cached.first < 60 * 60_000) return@withContext cached.second
        val info = try {
            StreamInfo.getInfo(service, "https://www.youtube.com/watch?v=$id")
        } catch (e: Exception) {
            // "Sign in to confirm you're not a bot": ask again as other YouTube apps (one of them
            // vouched for by YouTube's own BotGuard check), then over mobile data instead of Wi-Fi.
            if (!PlayerFallback.isBotCheck(e)) throw e
            try { PlayerFallback.stream(id) } catch (f: Throwable) {
                e.addSuppressed(f)
                return@withContext viaMobileData(id) ?: throw e
            }
        }
        streamCache[id] = System.currentTimeMillis() to info
        info
    }

    /** Fetches [id] over mobile data (phone on Wi-Fi only); its media then goes the same way. Not cached. */
    private suspend fun viaMobileData(id: String): StreamInfo? {
        if (!Cellular.supported || !Cellular.worthTrying()) return null
        val cell = Cellular.client() ?: return null
        return withContext(Cellular.override.asContextElement(cell)) {
            val info = try {
                StreamInfo.getInfo(service, "https://www.youtube.com/watch?v=$id")
            } catch (e: Exception) {
                if (!PlayerFallback.isBotCheck(e)) throw e
                PlayerFallback.stream(id)
            }
            Cellular.remember((info.videoStreams + info.videoOnlyStreams + info.audioStreams).map { it.content } + listOfNotNull(info.hlsUrl, info.dashMpdUrl))
            info
        }
    }

    fun StreamInfo.toVideo(): Video = Video(
        id = id,
        title = name,
        channelId = channelId(uploaderUrl).orEmpty(),
        channelName = uploaderName.orEmpty(),
        channelAvatar = bestImage(uploaderAvatars, 88),
        thumbnail = bestImage(thumbnails, 720),
        duration = duration,
        views = viewCount,
        uploaded = textualUploadDate,
        uploadedAt = uploadDate?.instant?.toEpochMilli(),
        isShort = isShortFormContent,
        isLive = streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM,
    )

    fun related(info: StreamInfo): List<Item> = info.relatedItems.mapNotNull { toItem(it) }

    fun chapters(info: StreamInfo): List<Chapter> = info.streamSegments.map {
        Chapter(it.title, it.startTimeSeconds, it.previewUrl)
    }

    // ───────── comments ─────────
    private fun CommentsInfoItem.toComment() = Comment(
        id = commentId ?: url,
        author = uploaderName.orEmpty(),
        authorAvatar = bestImage(uploaderAvatars, 88),
        authorChannelId = channelId(uploaderUrl).orEmpty(),
        text = htmlToText(commentText.content()),
        likes = textualLikeCount ?: (if (likeCount > 0) likeCount.toString() else ""),
        published = textualUploadDate.orEmpty(),
        replyCount = replyCount.coerceAtLeast(0),
        pinned = isPinned,
        hearted = isHeartedByUploader,
        isOwner = isChannelOwner,
        repliesPage = replies,
    )

    suspend fun comments(videoId: String): Pair<Int, Paged<Comment>> = withContext(Dispatchers.IO) {
        val url = "https://www.youtube.com/watch?v=$videoId"
        val info = CommentsInfo.getInfo(service, url)
        if (info.isCommentsDisabled) return@withContext -2 to Paged(emptyList(), null)
        info.commentsCount to Paged(info.relatedItems.map { it.toComment() }, commentsNext(url, info.nextPage))
    }

    fun commentsNext(url: String, page: Page?): (suspend () -> Paged<Comment>)? {
        if (!Page.isValid(page)) return null
        return {
            withContext(Dispatchers.IO) {
                val more = CommentsInfo.getMoreItems(service, url, page)
                Paged(more.items.map { it.toComment() }, commentsNext(url, more.nextPage))
            }
        }
    }

    suspend fun replies(videoId: String, page: Page): Paged<Comment> =
        commentsNext("https://www.youtube.com/watch?v=$videoId", page)!!.invoke()

    // ───────── channels ─────────
    suspend fun channel(idOrUrl: String): ChannelPage = withContext(Dispatchers.IO) {
        val url = if (idOrUrl.startsWith("http")) idOrUrl
        else if (idOrUrl.startsWith("@")) "https://www.youtube.com/$idOrUrl"
        else "https://www.youtube.com/channel/$idOrUrl"
        val info = ChannelInfo.getInfo(service, url)
        val ch = Channel(
            id = channelId(info.url) ?: info.id,
            name = info.name,
            avatar = bestImage(info.avatars, 176),
            subscribers = info.subscriberCount,
        )
        ChannelPage(info, ch, bestImage(info.banners, 1280), info.description.orEmpty(), info.tabs)
    }

    fun tabName(tab: ListLinkHandler): String? = tab.contentFilters.firstOrNull()

    suspend fun channelTab(page: ChannelPage, tabName: String): Paged<Item> = withContext(Dispatchers.IO) {
        val tab = page.tabs.firstOrNull { tabName(it) == tabName } ?: error("Tab not available")
        val info = ChannelTabInfo.getInfo(service, tab)
        Paged(info.relatedItems.mapNotNull { toItem(it, page.channel) }, tabNext(tab, info.nextPage, page.channel))
    }

    private fun tabNext(tab: ListLinkHandler, p: Page?, ch: Channel): (suspend () -> Paged<Item>)? {
        if (!Page.isValid(p)) return null
        return {
            withContext(Dispatchers.IO) {
                val more = ChannelTabInfo.getMoreItems(service, tab, p!!)
                Paged(more.items.mapNotNull { toItem(it, ch) }, tabNext(tab, more.nextPage, ch))
            }
        }
    }

    /** Resolves a @handle / custom URL / channel URL to a channel. */
    suspend fun resolveChannel(input: String): Channel = channel(input.trim()).channel

    // ───────── playlists ─────────
    /** Mixes ("RD…") are opened through a watch URL; normal playlists through /playlist. */
    private fun playlistUrl(id: String) =
        if (id.startsWith("RD") && id.length >= 13) "https://www.youtube.com/watch?v=${id.takeLast(11)}&list=$id"
        else "https://www.youtube.com/playlist?list=$id"

    /** "Radio" for a song: YouTube's automatic mix of similar music. */
    suspend fun radio(videoId: String, limit: Int = 40): List<Video> = withContext(Dispatchers.IO) {
        val url = "https://www.youtube.com/watch?v=$videoId&list=RD$videoId"
        val info = PlaylistInfo.getInfo(service, url)
        val out = info.relatedItems.mapNotNull { it.toVideo() }.toMutableList()
        var page = info.nextPage
        while (out.size < limit && Page.isValid(page)) {
            val more = PlaylistInfo.getMoreItems(service, url, page)
            out += more.items.mapNotNull { it.toVideo() }
            page = more.nextPage
        }
        out.distinctBy { it.id }.take(limit)
    }

    suspend fun playlist(id: String): Triple<PlaylistRef, String, Paged<Video>> = withContext(Dispatchers.IO) {
        val url = playlistUrl(id)
        val info = PlaylistInfo.getInfo(service, url)
        val ref = PlaylistRef(id, info.name, bestImage(info.thumbnails, 720), info.uploaderName.orEmpty(), info.streamCount)
        Triple(ref, htmlToText(info.description.content()), Paged(info.relatedItems.mapNotNull { it.toVideo() }, playlistNext(url, info.nextPage)))
    }

    private fun playlistNext(url: String, p: Page?): (suspend () -> Paged<Video>)? {
        if (!Page.isValid(p)) return null
        return {
            withContext(Dispatchers.IO) {
                val more = PlaylistInfo.getMoreItems(service, url, p)
                Paged(more.items.mapNotNull { it.toVideo() }, playlistNext(url, more.nextPage))
            }
        }
    }

    // ───────── explore ─────────
    val kiosks = listOf(
        "trending_music" to "Music",
        "trending_gaming" to "Gaming",
        "live" to "Live",
        "trending_podcasts_episodes" to "Podcasts",
        "trending_movies_and_shows" to "Movies & shows",
    )

    suspend fun kiosk(id: String): List<Video> = withContext(Dispatchers.IO) {
        val url = service.kioskList.getListLinkHandlerFactoryByType(id).fromId(id).url
        KioskInfo.getInfo(service, url).relatedItems.mapNotNull { it.toVideo() }
    }

    // ───────── subscription feed ─────────
    /** Latest uploads of one channel: the cheap RSS feed first, the channel's Videos tab as fallback. */
    suspend fun latestUploads(ch: Channel): List<Video> = withContext(Dispatchers.IO) {
        try {
            FeedInfo.getInfo(service, ch.url).relatedItems.mapNotNull { it.toVideo(ch) }
        } catch (e: Exception) {
            val page = channel(ch.id)
            channelTab(page, ChannelTabs.VIDEOS).items.filterIsInstance<Item.V>().map { it.video }.take(20)
        }
    }

    suspend fun subscriptionFeed(channels: List<Channel>, onProgress: (Float, List<Video>) -> Unit = { _, _ -> }): List<Video> = coroutineScope {
        val limit = Semaphore(8)
        val all = java.util.Collections.synchronizedList(mutableListOf<Video>())
        var done = 0
        channels.map { ch ->
            async {
                limit.withPermit {
                    runCatching { latestUploads(ch) }.getOrNull()?.let { all.addAll(it) }
                    synchronized(all) {
                        done++
                        onProgress(done.toFloat() / channels.size, sortFeed(all.toList()))
                    }
                }
            }
        }.awaitAll()
        sortFeed(all.toList())
    }

    private fun sortFeed(list: List<Video>) = list.distinctBy { it.id }.sortedByDescending { it.uploadedAt ?: 0L }
}

/** Very small HTML → text conversion for descriptions and comments. */
fun htmlToText(html: String?): String {
    if (html.isNullOrBlank()) return ""
    return androidx.core.text.HtmlCompat.fromHtml(html.replace("\n", "<br>"), androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()
}
