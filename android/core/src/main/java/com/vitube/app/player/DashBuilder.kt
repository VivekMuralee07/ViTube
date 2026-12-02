package com.vitube.app.player

import com.vitube.app.data.Codec
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.VideoStream

/**
 * Builds a DASH manifest on the device from the separate video/audio streams YouTube
 * offers. This gives ExoPlayer every quality (adaptive switching), every audio language
 * and the captions as a single source.
 */
/** Quality of a stream = its short side (so vertical Shorts count as 1080p, not 1920p). */
val VideoStream.shortSide get() = if (width > 0 && height > 0) minOf(width, height) else height

object DashBuilder {
    /** Special quality value: 1080p using the highest-bitrate encoding the phone decodes in hardware. */
    const val ENHANCED_1080 = 1081

    /** Video codecs this phone can decode in hardware (cached). Falls back to "any decoder" before Android 10. */
    private val hardwareMimes: Set<String> by lazy {
        runCatching {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos
                .filter { !it.isEncoder && (android.os.Build.VERSION.SDK_INT < 29 || it.isHardwareAccelerated) }
                .flatMap { it.supportedTypes.map { t -> t.lowercase() } }.toSet()
        }.getOrDefault(setOf("video/avc"))
    }

    private fun decodable(codec: String?): Boolean {
        val c = codec.orEmpty()
        val mime = when {
            c.startsWith("avc1") -> "video/avc"
            c.startsWith("vp09") || c.startsWith("vp9") -> "video/x-vnd.on2.vp9"
            c.startsWith("av01") -> "video/av01"
            else -> return false
        }
        return mime in hardwareMimes
    }

    /** The best-looking 1080p stream: highest bitrate among codecs decoded in hardware. */
    fun enhanced1080(info: StreamInfo): VideoStream? =
        info.videoOnlyStreams.filter { it.usable() && it.shortSide == 1080 && decodable(it.codec) }.maxByOrNull { it.bitrate }



    /** All video qualities offered for this video, highest first (e.g. 2160, 1440, 1080, 720 …). */
    fun qualities(info: StreamInfo): List<Int> =
        (info.videoOnlyStreams + info.videoStreams).filter { it.isUrl && it.shortSide > 0 }.map { it.shortSide }.distinct().sortedDescending()

    private fun byCodec(all: List<VideoStream>, codec: Codec): List<VideoStream> {
        val family = when (codec) {
            Codec.H264 -> "avc1"
            Codec.VP9 -> "vp09|vp9"
            Codec.AV1 -> "av01"
            Codec.AUTO -> null
        }
        if (family == null) return all
        val preferred = all.filter { Regex(family).containsMatchIn(it.codec.orEmpty()) }
        if (preferred.isEmpty()) return all
        // Higher resolutions (1440p/4K) often exist only as VP9/AV1: keep those so they stay selectable.
        val best = preferred.maxOf { it.shortSide }
        return preferred + all.filter { it.shortSide > best }
    }

    /** Best progressive video-only stream not above [maxQuality] (H.264 preferred in Auto: plays everywhere). */
    fun pickVideo(info: StreamInfo, codec: Codec, maxQuality: Int): VideoStream? {
        val all = info.videoOnlyStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.shortSide > 0 }
        val pool = byCodec(all, if (codec == Codec.AUTO) Codec.H264 else codec)
        return pool.filter { it.shortSide <= maxQuality }.maxWithOrNull(compareBy({ it.shortSide }, { it.bitrate }))
            ?: pool.minByOrNull { it.shortSide }
    }

    fun pickAudio(info: StreamInfo): AudioStream? = info.audioStreams
        .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && (it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL) }
        .sortedWith(compareByDescending<AudioStream> { it.format == MediaFormat.M4A }.thenByDescending { it.averageBitrate })
        .firstOrNull()

    /** The highest-bitrate audio of the original track (usually Opus ~160 kbps, else AAC 128 kbps). */
    fun bestAudio(streams: List<AudioStream>): AudioStream? = streams
        .filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
        .ifEmpty { streams }
        .maxWithOrNull(compareBy<AudioStream>({ if (it.averageBitrate > 0) it.averageBitrate else it.bitrate }, { it.format == MediaFormat.WEBMA_OPUS }))

    /** [bestAudioOnly]: put just the single best audio stream in the manifest (ViMusic: always top quality, no switching down). */
    fun build(info: StreamInfo, codec: Codec, audioOnly: Boolean, maxQuality: Int = Int.MAX_VALUE, bestAudioOnly: Boolean = false): String? {
        val enhanced = if (maxQuality == ENHANCED_1080 && !audioOnly) enhanced1080(info) else null
        val videos = if (audioOnly) emptyList() else if (enhanced != null) listOf(enhanced) else byCodec(info.videoOnlyStreams.filter { it.usable() }, codec).let { list ->
            // Keep only qualities up to the selected one (or the lowest if none qualifies).
            list.filter { it.shortSide <= maxQuality }.ifEmpty { list.filter { it.shortSide == list.minOf { s -> s.shortSide } } }
        }
        val audios = info.audioStreams.filter { it.usable() }.let { if (bestAudioOnly) listOfNotNull(bestAudio(it)) else it }
        if (audios.isEmpty() || (!audioOnly && videos.isEmpty())) return null

        val duration = info.duration.coerceAtLeast(1)
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" profiles="urn:mpeg:dash:profile:isoff-on-demand:2011" type="static" minBufferTime="PT1.5S" mediaPresentationDuration="PT${duration}S">""")
        sb.append("<Period>")
        var setId = 0

        videos.groupBy { it.format?.mimeType ?: "video/mp4" }.forEach { (mime, list) ->
            sb.append("""<AdaptationSet id="${setId++}" contentType="video" mimeType="$mime" subsegmentAlignment="true">""")
            list.sortedBy { it.height }.forEach { v ->
                val item = v.itagItem!!
                sb.append("""<Representation id="v${v.itag}" codecs="${esc(v.codec)}" bandwidth="${v.bitrate.coerceAtLeast(1)}" width="${v.width}" height="${v.height}"""")
                if (v.fps > 0) sb.append(""" frameRate="${v.fps}"""")
                sb.append(">")
                sb.append("<BaseURL>").append(esc(v.content)).append("</BaseURL>")
                sb.append("""<SegmentBase indexRange="${item.indexStart}-${item.indexEnd}"><Initialization range="${item.initStart}-${item.initEnd}"/></SegmentBase>""")
                sb.append("</Representation>")
            }
            sb.append("</AdaptationSet>")
        }

        // One adaptation set per audio language/track and container.
        audios.groupBy { (it.audioTrackId ?: "default") + "|" + (it.format?.mimeType ?: "audio/mp4") }.forEach { (key, list) ->
            val first = list.first()
            val mime = key.substringAfter('|')
            val lang = first.audioLocale?.toLanguageTag()
            val isMain = first.audioTrackType == null || first.audioTrackType == AudioTrackType.ORIGINAL
            sb.append("""<AdaptationSet id="${setId++}" contentType="audio" mimeType="$mime" subsegmentAlignment="true"""")
            if (lang != null) sb.append(""" lang="${esc(lang)}"""")
            sb.append(">")
            if (isMain) sb.append("""<Role schemeIdUri="urn:mpeg:dash:role:2011" value="main"/>""")
            first.audioTrackName?.let { sb.append("<Label>").append(esc(it)).append("</Label>") }
            list.sortedBy { it.bitrate }.forEach { a ->
                val item = a.itagItem!!
                sb.append("""<Representation id="a${a.itag}-${setId}" codecs="${esc(a.codec)}" bandwidth="${a.bitrate.coerceAtLeast(1)}" audioSamplingRate="${item.sampleRate.takeIf { it > 0 } ?: 44100}">""")
                sb.append("""<AudioChannelConfiguration schemeIdUri="urn:mpeg:dash:23003:3:audio_channel_configuration:2011" value="${item.audioChannels.takeIf { it > 0 } ?: 2}"/>""")
                sb.append("<BaseURL>").append(esc(a.content)).append("</BaseURL>")
                sb.append("""<SegmentBase indexRange="${item.indexStart}-${item.indexEnd}"><Initialization range="${item.initStart}-${item.initEnd}"/></SegmentBase>""")
                sb.append("</Representation>")
            }
            sb.append("</AdaptationSet>")
        }

        // Captions (WebVTT), including auto-generated ones.
        captions(info).forEach { c ->
            sb.append("""<AdaptationSet id="${setId++}" contentType="text" mimeType="text/vtt" lang="${esc(c.lang)}">""")
            sb.append("<Label>").append(esc(c.label)).append("</Label>")
            sb.append("""<Representation id="t${setId}" bandwidth="256"><BaseURL>${esc(c.url)}</BaseURL></Representation>""")
            sb.append("</AdaptationSet>")
        }

        sb.append("</Period></MPD>")
        return sb.toString()
    }

    data class Caption(val url: String, val lang: String, val label: String)

    /**
     * WebVTT caption tracks. English is always offered: when the video has no English
     * captions, YouTube translates the original ones (the `tlang=en` parameter).
     */
    fun captions(info: StreamInfo): List<Caption> {
        // NewPipe Extractor lists captions as TTML; YouTube serves any track as WebVTT with fmt=vtt.
        fun vttUrl(url: String): String {
            val clean = url.replace(Regex("[&?]fmt=[^&]*"), "").replace(Regex("[&?]tlang=[^&]*"), "")
            return clean + (if (clean.contains('?')) "&" else "?") + "fmt=vtt"
        }
        val subs = info.subtitles.filter { it.isUrl && it.content.isNotBlank() }.distinctBy { it.languageTag + it.isAutoGenerated }
        val tracks = subs
            .sortedBy { it.isAutoGenerated }
            .map { Caption(vttUrl(it.content), it.languageTag, it.displayLanguageName + if (it.isAutoGenerated) " (auto-generated)" else "") }
            .toMutableList()
        // Always offer English: YouTube translates the original captions on request (tlang=en).
        if (subs.none { it.languageTag.startsWith("en") }) {
            val source = subs.firstOrNull { !it.isAutoGenerated } ?: subs.firstOrNull()
            if (source != null) tracks.add(0, Caption(vttUrl(source.content) + "&tlang=en", "en", "English (auto-translated)"))
        }
        return tracks
    }

    private fun VideoStream.usable(): Boolean {
        val i = itagItem ?: return false
        return isUrl && deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && i.indexEnd > 0 && i.initEnd > 0 && height > 0
    }

    private fun AudioStream.usable(): Boolean {
        val i = itagItem ?: return false
        return isUrl && deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && i.indexEnd > 0 && i.initEnd > 0
    }

    private fun esc(s: String?) = (s ?: "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
