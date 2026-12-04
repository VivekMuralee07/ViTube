package com.vitube.app.data

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonWriter
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import org.schabi.newpipe.extractor.stream.VideoStream
import java.net.URLDecoder
import java.util.Locale

/**
 * Second route to a video's streams, used when YouTube answers the normal request with
 * "Sign in to confirm that you're not a bot". That check is tied to the client YouTube thinks is
 * asking, so the same video is requested again as other YouTube apps (iOS Producer, then a
 * Samsung TV), which are usually still allowed.
 */
object PlayerFallback {
    private class Client(
        val name: String, val id: Int, val version: String, val userAgent: String,
        val host: String, val extra: Map<String, Any>, val needsJsPlayer: Boolean,
    )

    private val IOS_PRODUCER = Client(
        "IOS_PRODUCER", 92, "0.147.945",
        "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
        "https://youtubei.googleapis.com",
        mapOf("deviceMake" to "Apple", "deviceModel" to "iPhone16,2", "osName" to "iPhone", "osVersion" to "18.3.2.22D82"),
        needsJsPlayer = false,
    )
    private val TV = Client(
        "TVHTML5", 7, "5.20260707",
        "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/2.4.0 TV Safari/538.1",
        "https://www.youtube.com",
        mapOf("deviceMake" to "Samsung", "deviceModel" to "UKS9800", "osName" to "Tizen", "osVersion" to "2.4.0"),
        needsJsPlayer = true,
    )
    private val clients = listOf(IOS_PRODUCER, TV)

    /** True when [e] (or its cause) is YouTube's "confirm you're not a bot" refusal. */
    fun isBotCheck(e: Throwable): Boolean {
        var t: Throwable? = e
        while (t != null) {
            val m = t.message.orEmpty()
            if (t.javaClass.simpleName == "SignInConfirmNotBotException" || m.contains("not a bot") || m.contains("LOGIN_REQUIRED")) return true
            t = t.cause
        }
        return false
    }

    /** Media requests must carry the user agent of the client the URL was issued to. */
    fun userAgentFor(url: String): String? = when {
        url.contains("c=IOS_PRODUCER") -> IOS_PRODUCER.userAgent
        url.contains("c=TVHTML5") -> TV.userAgent
        else -> null
    }

    fun stream(id: String): StreamInfo {
        var last: Throwable? = null
        for (c in clients) {
            try {
                return fetch(c, id)
            } catch (e: Throwable) {
                last = e
            }
        }
        throw last ?: IllegalStateException("No player response")
    }

    private fun post(c: Client, url: String, body: JsonObject, visitor: String?): JsonObject {
        val headers = buildMap<String, List<String>> {
            put("User-Agent", listOf(c.userAgent))
            put("X-YouTube-Client-Name", listOf(c.id.toString()))
            put("X-YouTube-Client-Version", listOf(c.version))
            put("Origin", listOf("https://www.youtube.com"))
            if (visitor != null) put("X-Goog-Visitor-Id", listOf(visitor))
        }
        val bytes = JsonWriter.string(body).toByteArray()
        val res = NewPipe.getDownloader().postWithContentTypeJson(url, headers, bytes)
        if (res.responseCode() !in 200..299) error("Player request failed (${res.responseCode()})")
        return JsonParser.`object`().from(res.responseBody())
    }

    private fun context(c: Client, visitor: String?): JsonObject {
        val loc = NewPipe.getPreferredLocalization()
        val country = NewPipe.getPreferredContentCountry()
        val client = JsonObject().apply {
            put("clientName", c.name); put("clientVersion", c.version); put("userAgent", c.userAgent)
            put("hl", loc.localizationCode); put("gl", country.countryCode)
            c.extra.forEach { (k, v) -> put(k, v) }
            if (visitor != null) put("visitorData", visitor)
        }
        return JsonObject().apply { put("client", client) }
    }

    private fun fetch(c: Client, id: String): StreamInfo {
        val visitor = runCatching {
            post(c, "${c.host}/youtubei/v1/visitor_id?prettyPrint=false", JsonObject().apply { put("context", context(c, null)) }, null)
                .getObject("responseContext").getString("visitorData")
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val body = JsonObject().apply {
            put("context", context(c, visitor))
            put("videoId", id)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            val playback = JsonObject().apply { put("html5Preference", "HTML5_PREF_WANTS") }
            if (c.needsJsPlayer) playback.put("signatureTimestamp", YoutubeJavaScriptPlayerManager.getSignatureTimestamp(id))
            put("playbackContext", JsonObject().apply { put("contentPlaybackContext", playback) })
        }
        val player = post(c, "${c.host}/youtubei/v1/player?prettyPrint=false", body, visitor)
        val status = player.getObject("playabilityStatus")
        if (!status.getString("status", "").equals("OK", true)) {
            error("${c.name}: ${status.getString("status")} ${status.getString("reason").orEmpty()}")
        }
        val details = player.getObject("videoDetails")
        if (details.getString("videoId") != id) error("${c.name}: wrong video returned")
        val data = player.getObject("streamingData")

        val live = details.getBoolean("isLive", false) || details.getBoolean("isLiveContent", false) && data.has("hlsManifestUrl")
        val info = StreamInfo(
            ServiceList.YouTube.serviceId, "https://www.youtube.com/watch?v=$id", "https://www.youtube.com/watch?v=$id",
            if (live) StreamType.LIVE_STREAM else StreamType.VIDEO_STREAM, id, details.getString("title").orEmpty(), 0,
        )
        info.duration = details.getString("lengthSeconds")?.toLongOrNull() ?: 0L
        info.viewCount = details.getString("viewCount")?.toLongOrNull() ?: -1L
        info.uploaderName = details.getString("author").orEmpty()
        details.getString("channelId")?.let { info.uploaderUrl = "https://www.youtube.com/channel/$it" }
        info.description = Description(details.getString("shortDescription").orEmpty(), Description.PLAIN_TEXT)
        info.thumbnails = details.getObject("thumbnail").getArray("thumbnails").objects().mapNotNull { t ->
            val url = t.getString("url") ?: return@mapNotNull null
            val h = t.getInt("height", -1)
            Image(url, h, t.getInt("width", -1), Image.ResolutionLevel.fromHeight(h))
        }
        data.getString("hlsManifestUrl")?.let { info.hlsUrl = it }

        val muxed = mutableListOf<VideoStream>()
        val videoOnly = mutableListOf<VideoStream>()
        val audio = mutableListOf<AudioStream>()
        (data.getArray("formats").objects().map { it to false } + data.getArray("adaptiveFormats").objects().map { it to true })
            .forEach { (f, adaptive) ->
                runCatching {
                    val itag = f.getInt("itag")
                    if (!ItagItem.isSupported(itag)) return@runCatching
                    val url = streamUrl(f, id, c.needsJsPlayer) ?: return@runCatching
                    val item = itemFor(f, itag)
                    val mime = f.getString("mimeType").orEmpty()
                    if (mime.startsWith("audio")) {
                        val track = f.getObject("audioTrack")
                        audio += AudioStream.Builder()
                            .setId(itag.toString()).setContent(url, true).setMediaFormat(item.mediaFormat)
                            .setAverageBitrate(f.getInt("averageBitrate", f.getInt("bitrate", 0)) / 1000)
                            .setAudioTrackId(track.getString("id")).setAudioTrackName(track.getString("displayName"))
                            .setAudioLocale(track.getString("id")?.substringBefore('.')?.let { Locale.forLanguageTag(it) })
                            .setAudioTrackType(if (track.getBoolean("audioIsDefault", true)) AudioTrackType.ORIGINAL else null)
                            .setItagItem(item).build()
                    } else {
                        val stream = VideoStream.Builder()
                            .setId(itag.toString()).setContent(url, true).setMediaFormat(item.mediaFormat)
                            .setIsVideoOnly(adaptive).setResolution(f.getString("qualityLabel") ?: "${item.height}p")
                            .setItagItem(item).build()
                        if (adaptive) videoOnly += stream else muxed += stream
                    }
                }
            }
        if (muxed.isEmpty() && videoOnly.isEmpty() && audio.isEmpty() && info.hlsUrl.isNullOrBlank()) error("${c.name}: no playable streams")
        info.videoStreams = muxed
        info.videoOnlyStreams = videoOnly
        info.audioStreams = audio

        info.subtitles = player.getObject("captions").getObject("playerCaptionsTracklistRenderer").getArray("captionTracks")
            .objects().mapNotNull { t ->
                runCatching {
                    val base = t.getString("baseUrl") ?: return@runCatching null
                    val lang = t.getString("languageCode") ?: return@runCatching null
                    val auto = t.getString("kind") == "asr"
                    SubtitlesStream.Builder()
                        .setId("$lang${if (auto) "-auto" else ""}")
                        .setContent(base.replace(Regex("&fmt=[^&]*"), "") + "&fmt=ttml", true)
                        .setMediaFormat(MediaFormat.TTML).setLanguageCode(lang).setAutoGenerated(auto).build()
                }.getOrNull()
            }
        return info
    }

    private fun itemFor(f: JsonObject, itag: Int): ItagItem {
        val item = ItagItem(ItagItem.getItag(itag))
        f.getInt("bitrate", 0).takeIf { it > 0 }?.let { item.bitrate = it }
        f.getInt("width", 0).takeIf { it > 0 }?.let { item.width = it }
        f.getInt("height", 0).takeIf { it > 0 }?.let { item.height = it }
        f.getInt("fps", 0).takeIf { it > 0 }?.let { item.fps = it }
        f.getObject("initRange").let { r -> r.getString("start")?.toIntOrNull()?.let { item.initStart = it }; r.getString("end")?.toIntOrNull()?.let { item.initEnd = it } }
        f.getObject("indexRange").let { r -> r.getString("start")?.toIntOrNull()?.let { item.indexStart = it }; r.getString("end")?.toIntOrNull()?.let { item.indexEnd = it } }
        f.getString("quality")?.let { item.quality = it }
        Regex("codecs=\"([^\"]+)\"").find(f.getString("mimeType").orEmpty())?.let { item.codec = it.groupValues[1] }
        f.getString("audioSampleRate")?.toIntOrNull()?.let { item.sampleRate = it }
        f.getInt("audioChannels", 0).takeIf { it > 0 }?.let { item.audioChannels = it }
        f.getString("contentLength")?.toLongOrNull()?.let { item.contentLength = it }
        f.getString("approxDurationMs")?.toLongOrNull()?.let { item.approxDurationMs = it }
        f.getObject("audioTrack").let { t ->
            t.getString("id")?.let { item.audioTrackId = it }
            t.getString("displayName")?.let { item.audioTrackName = it }
        }
        return item
    }

    /** The format's URL, deciphering the signature first for clients that need it. */
    private fun streamUrl(f: JsonObject, id: String, jsPlayer: Boolean): String? {
        var url = f.getString("url")
        if (url == null) {
            val cipher = f.getString("signatureCipher") ?: f.getString("cipher") ?: return null
            val params = cipher.split('&').associate { p -> p.substringBefore('=') to URLDecoder.decode(p.substringAfter('=', ""), "UTF-8") }
            val base = params["url"] ?: return null
            val s = params["s"] ?: return null
            url = base + "&" + (params["sp"] ?: "signature") + "=" + YoutubeJavaScriptPlayerManager.deobfuscateSignature(id, s)
        }
        if (!jsPlayer) return url
        return runCatching { YoutubeJavaScriptPlayerManager.getUrlWithThrottlingParameterDeobfuscated(id, url) }.getOrDefault(url)
    }

    private fun JsonArray.objects(): List<JsonObject> = filterIsInstance<JsonObject>()
}
