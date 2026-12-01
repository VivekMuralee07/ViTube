package com.vitube.app.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.ByteArrayInputStream
import java.time.Instant
import java.time.OffsetDateTime
import java.util.zip.ZipInputStream

/**
 * Parses subscription / history / playlist exports from:
 *  • Google Takeout (subscriptions.csv, watch-history.json/.html, playlist CSVs, or the whole .zip)
 *  • NewPipe, Piped, LibreTube JSON  • FreeTube .db  • Invidious JSON  • OPML
 *  • ViTube backups  • plain text lists of channel URLs / @handles / channel IDs
 * Pure Kotlin (no Android APIs) so it is unit-testable on the JVM.
 */
object Importer {

    data class ImportedPlaylist(val title: String, val description: String = "", val videos: List<Video>)

    data class Result(
        val kind: String,
        val subscriptions: List<Channel> = emptyList(),
        val unresolved: List<String> = emptyList(),
        val history: List<HistoryEntry> = emptyList(),
        val playlists: List<ImportedPlaylist> = emptyList(),
        val watchLater: List<String> = emptyList(),
        val liked: List<String> = emptyList(),
        val backup: LibraryData? = null,
    ) {
        val isEmpty get() = subscriptions.isEmpty() && unresolved.isEmpty() && history.isEmpty() && playlists.isEmpty() &&
            watchLater.isEmpty() && liked.isEmpty() && backup == null
    }

    private val CHANNEL_ID = Regex("""UC[\w-]{22}""")
    private val VIDEO_ID = Regex("""^[\w-]{11}$""")

    private fun channelFrom(s: String?): String? = s?.let { CHANNEL_ID.find(it)?.value }

    // ───────── CSV ─────────
    fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        val s = text.removePrefix("﻿")
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < s.length && s[i + 1] == '"') { field.append('"'); i++ } else quoted = false
                } else field.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { row.add(field.toString()); field.clear() }
                '\n', '\r' -> {
                    if (c == '\r' && i + 1 < s.length && s[i + 1] == '\n') i++
                    row.add(field.toString()); field.clear(); rows.add(row); row = mutableListOf()
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row.add(field.toString()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    fun takeoutSubscriptionsCsv(text: String): Result {
        val subs = parseCsv(text).mapNotNull { r ->
            val id = r.firstNotNullOfOrNull { channelFrom(it) } ?: return@mapNotNull null
            val name = if (r.size >= 3) r[2].trim() else r.firstOrNull { !CHANNEL_ID.containsMatchIn(it) && !it.startsWith("http") }.orEmpty()
            Channel(id, name)
        }
        return Result("Google Takeout", subscriptions = subs)
    }

    // Takeout names Watch later / Liked videos in the account's language.
    private val WATCH_LATER = listOf("watch later", "ver más tarde", "ver mais tarde", "assistir mais tarde", "à regarder plus tard", "später ansehen",
        "guarda più tardi", "बाद में देखें", "tonton nanti", "daha sonra izle", "смотреть позже", "後で見る", "나중에 볼 동영상", "xem sau", "ดูภายหลัง")
    private val LIKED = listOf("liked videos", "videos que me gustan", "vídeos que me gustan", "vídeos marcados com", "vídeos que gostei", "vidéos j'aime",
        "mag ich", "video piaciuti", "पसंद किए गए वीडियो", "video yang disukai", "beğenilen videolar", "понравившиеся", "高く評価した動画",
        "좋아요 표시한 동영상", "video đã thích", "วิดีโอที่ชอบ")

    /**
     * A CSV whose first column holds video IDs: a Takeout playlist, Watch later, Liked videos,
     * or the YouTube Music library (which also has song/artist columns).
     */
    fun takeoutPlaylistCsv(text: String, fileName: String): Result {
        val rows = parseCsv(text)
        val header = rows.firstOrNull()?.map { it.lowercase() }.orEmpty()
        val dataRows = rows.filter { r -> r.firstOrNull()?.trim()?.let { VIDEO_ID.matches(it) } == true }
        val isMusic = header.any { "song" in it } || header.any { "artist" in it }
        val titleCol = header.indexOfFirst { "song title" in it || it == "title" }
        val artistCol = header.indexOfFirst { "artist" in it }
        val videos = dataRows.map { r ->
            Video(
                r[0].trim(),
                title = if (titleCol > 0) r.getOrNull(titleCol).orEmpty() else "",
                channelName = if (artistCol > 0) r.getOrNull(artistCol).orEmpty() else "",
            )
        }
        val ids = videos.map { it.id }
        val base = fileName.substringAfterLast('/').substringBeforeLast('.')
            .replace(Regex("""-(videos|vídeos|vidéos|video|videolar|видео|動画|동영상)$""", RegexOption.IGNORE_CASE), "")
        val lower = base.lowercase()
        return when {
            isMusic -> Result("Google Takeout", playlists = listOf(ImportedPlaylist("YouTube Music library", videos = videos)))
            WATCH_LATER.any { lower.startsWith(it) || lower == it } -> Result("Google Takeout", watchLater = ids)
            LIKED.any { lower.startsWith(it) || lower.contains(it) } -> Result("Google Takeout", liked = ids)
            ids.isNotEmpty() -> Result("Google Takeout", playlists = listOf(ImportedPlaylist(base, videos = videos)))
            else -> Result("Google Takeout")
        }
    }

    /** Classifies a CSV found inside a Takeout archive by its contents (works in every language). */
    private fun takeoutCsvByContent(text: String, fileName: String): Result {
        val rows = parseCsv(text)
        if (rows.isEmpty()) return Result("")
        val header = rows.first().map { it.lowercase() }
        val subs = rows.filter { r -> r.size >= 2 && CHANNEL_ID.matches(r[0].trim()) && r.any { "/channel/" in it } }
        if (subs.isNotEmpty()) return takeoutSubscriptionsCsv(text)
        val hasVideoIds = rows.any { r -> r.firstOrNull()?.trim()?.let { VIDEO_ID.matches(it) } == true }
        val isMusic = header.any { "song" in it || "artist" in it }
        // Playlists have 2 columns (id + time added); wide video tables are your own uploads' metadata.
        if (hasVideoIds && (isMusic || header.size <= 3)) return takeoutPlaylistCsv(text, fileName)
        return Result("")
    }

    fun takeoutHistoryJson(arr: JsonArray): Result {
        val entries = arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val url = o.str("titleUrl") ?: return@mapNotNull null
            val id = Regex("""[?&]v=([\w-]{11})""").find(url)?.groupValues?.get(1) ?: return@mapNotNull null
            val sub = (o["subtitles"] as? JsonArray)?.firstOrNull() as? JsonObject
            val time = o.str("time")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: System.currentTimeMillis()
            HistoryEntry(
                Video(id, title = o.str("title").orEmpty().removePrefix("Watched "), channelId = channelFrom(sub?.str("url")).orEmpty(), channelName = sub?.str("name").orEmpty()),
                time,
            )
        }
        return Result("Google Takeout (watch history)", history = entries)
    }

    fun takeoutHistoryHtml(html: String): Result {
        val re = Regex("""href="https://www\.youtube\.com/watch\?v=([\w-]{11})"[^>]*>([^<]*)</a>(?:<br>\s*<a href="https://www\.youtube\.com/channel/(UC[\w-]{22})"[^>]*>([^<]*)</a>)?""")
        val now = System.currentTimeMillis()
        val entries = re.findAll(html).mapIndexed { i, m ->
            HistoryEntry(Video(m.groupValues[1], title = unescape(m.groupValues[2]), channelId = m.groupValues[3], channelName = unescape(m.groupValues[4])), now - i * 1000L)
        }.toList()
        return Result("Google Takeout (watch history)", history = entries)
    }

    // ───────── OPML ─────────
    fun opml(text: String): Result {
        val subs = Regex("""<outline\b([^>]*)/?>""").findAll(text).mapNotNull { m ->
            val attrs = Regex("""([\w:-]+)\s*=\s*"([^"]*)"""").findAll(m.groupValues[1]).associate { it.groupValues[1].lowercase() to unescape(it.groupValues[2]) }
            val id = channelFrom(attrs["xmlurl"] ?: attrs["htmlurl"] ?: attrs["url"]) ?: return@mapNotNull null
            Channel(id, attrs["title"] ?: attrs["text"] ?: "")
        }.toList()
        return Result("OPML", subscriptions = subs)
    }

    // ───────── FreeTube (.db = newline-delimited JSON) ─────────
    fun freeTubeDb(text: String): Result {
        val subs = mutableListOf<Channel>()
        val history = mutableListOf<HistoryEntry>()
        val playlists = mutableListOf<ImportedPlaylist>()
        val wl = mutableListOf<String>()
        val liked = mutableListOf<String>()
        for (line in text.lineSequence()) {
            val o = runCatching { json.parseToJsonElement(line) }.getOrNull() as? JsonObject ?: continue
            (o["subscriptions"] as? JsonArray)?.forEach { s ->
                val so = s as? JsonObject ?: return@forEach
                val id = channelFrom(so.str("id")) ?: channelFrom(so.str("url")) ?: return@forEach
                subs += Channel(id, so.str("name").orEmpty(), so.str("thumbnail"))
            }
            val plName = o.str("playlistName")
            val vids = o["videos"] as? JsonArray
            if (plName != null && vids != null) {
                val videos = vids.mapNotNull { v ->
                    val vo = v as? JsonObject ?: return@mapNotNull null
                    val vid = vo.str("videoId")?.takeIf { VIDEO_ID.matches(it) } ?: return@mapNotNull null
                    Video(vid, vo.str("title").orEmpty(), vo.str("authorId").orEmpty(), vo.str("author").orEmpty(), duration = vo.long("lengthSeconds") ?: 0)
                }
                when {
                    plName.equals("Watch later", true) -> wl += videos.map { it.id }
                    plName.equals("Favorites", true) -> liked += videos.map { it.id }
                    videos.isNotEmpty() -> playlists += ImportedPlaylist(plName, videos = videos)
                }
            }
            val vid = o.str("videoId")
            val watched = o.long("timeWatched")
            if (vid != null && watched != null) {
                history += HistoryEntry(Video(vid, o.str("title").orEmpty(), o.str("authorId").orEmpty(), o.str("author").orEmpty(), duration = o.long("lengthSeconds") ?: 0), watched)
            }
        }
        return Result("FreeTube", subs, history = history, playlists = playlists, watchLater = wl, liked = liked)
    }

    // ───────── JSON exports ─────────
    fun jsonExport(el: JsonElement): Result {
        if (el is JsonArray) return takeoutHistoryJson(el)
        val o = el as? JsonObject ?: return Result("JSON")
        if (o.str("app") == "ViTube") {
            val backup = runCatching { json.decodeFromJsonElement(LibraryData.serializer(), o) }.getOrNull()
            return Result("ViTube backup", subscriptions = backup?.subscriptions.orEmpty(), backup = backup)
        }
        val subs = mutableListOf<Channel>()
        val unresolved = mutableListOf<String>()
        (o["subscriptions"] as? JsonArray)?.forEach { s ->
            when (s) {
                is JsonPrimitive -> channelFrom(s.contentOrNull)?.let { subs += Channel(it) } ?: s.contentOrNull?.let { unresolved += it }
                is JsonObject -> {
                    val service = s["service_id"]?.jsonPrimitive?.intOrNull
                    if (service != null && service != 0) return@forEach // NewPipe: non-YouTube service
                    val id = channelFrom(s.str("url")) ?: channelFrom(s.str("id")) ?: channelFrom(s.str("channelId"))
                    if (id != null) subs += Channel(id, s.str("name") ?: s.str("title") ?: "", s.str("avatar") ?: s.str("thumbnail"))
                    else s.str("url")?.let { unresolved += it }
                }
                else -> {}
            }
        }
        (o["localSubscriptions"] as? JsonArray)?.forEach { s ->
            val so = s as? JsonObject ?: return@forEach
            channelFrom(so.str("channelId"))?.let { subs += Channel(it, so.str("name").orEmpty()) }
        }
        val kind = when {
            o.containsKey("app_version") -> "NewPipe"
            o.str("format") == "Piped" -> "Piped"
            o.containsKey("localSubscriptions") -> "LibreTube"
            (o["subscriptions"] as? JsonArray)?.all { it is JsonPrimitive } == true -> "Invidious"
            else -> "JSON"
        }
        val now = System.currentTimeMillis()
        val history = (o["watch_history"] as? JsonArray)?.mapIndexedNotNull { i, v ->
            (v as? JsonPrimitive)?.contentOrNull?.takeIf { VIDEO_ID.matches(it) }?.let { HistoryEntry(Video(it), now - i * 1000L) }
        }.orEmpty()
        val playlists = (o["playlists"] as? JsonArray)?.mapNotNull { p ->
            val po = p as? JsonObject ?: return@mapNotNull null
            val ids = (po["videos"] as? JsonArray)?.mapNotNull { v ->
                when (v) {
                    is JsonPrimitive -> v.contentOrNull
                    is JsonObject -> v.str("videoId") ?: v.str("id") ?: v.str("url")?.let { Regex("""v=([\w-]{11})""").find(it)?.groupValues?.get(1) }
                    else -> null
                }?.takeIf { VIDEO_ID.matches(it) }
            }.orEmpty()
            if (ids.isEmpty()) null else ImportedPlaylist(po.str("title") ?: po.str("name") ?: "Imported playlist", po.str("description").orEmpty(), ids.map { Video(it) })
        }.orEmpty()
        return Result(kind, subs, unresolved, history, playlists)
    }

    fun plainText(text: String): Result {
        val subs = mutableListOf<Channel>()
        val unresolved = mutableListOf<String>()
        for (raw in text.split('\n', ',')) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val id = channelFrom(line)
            if (id != null) subs += Channel(id)
            else if (Regex("""^@[\w.-]+$""").matches(line) || Regex("""youtube\.com/(@|c/|user/)""").containsMatchIn(line)) unresolved += line
        }
        return Result("Text list", subs, unresolved)
    }

    // ───────── zip & dispatch ─────────
    private fun wantedInZip(name: String): Boolean =
        Regex("""\.(csv|json|html|opml|xml|db)$""").containsMatchIn(name.lowercase())

    fun merge(results: List<Result>, kind: String): Result = Result(
        kind = kind,
        subscriptions = results.flatMap { it.subscriptions }.distinctBy { it.id },
        unresolved = results.flatMap { it.unresolved }.distinct(),
        history = results.flatMap { it.history },
        playlists = results.flatMap { it.playlists },
        watchLater = results.flatMap { it.watchLater }.distinct(),
        liked = results.flatMap { it.liked }.distinct(),
        backup = results.firstNotNullOfOrNull { it.backup },
    )

    fun parse(fileName: String, bytes: ByteArray): Result {
        val lower = fileName.lowercase()
        val isZip = bytes.size > 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte() && bytes[2] == 3.toByte() && bytes[3] == 4.toByte()
        if (lower.endsWith(".zip") || isZip) {
            val parts = mutableListOf<Result>()
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory && wantedInZip(entry.name)) {
                        val bytes = zip.readBytes()
                        parts += runCatching {
                            if (entry.name.lowercase().endsWith(".csv")) takeoutCsvByContent(bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF"), entry.name)
                            else parse(entry.name, bytes)
                        }.getOrDefault(Result(""))
                    }
                }
            }
            if (parts.isEmpty()) error("No YouTube data found in this archive")
            return merge(parts, "Google Takeout (zip)")
        }
        return parseText(fileName, bytes.toString(Charsets.UTF_8))
    }

    fun parseText(fileName: String, content: String): Result {
        val lower = fileName.lowercase()
        val text = content.removePrefix("﻿")
        val t = text.trim()
        if (lower.endsWith(".opml") || lower.endsWith(".xml") || t.startsWith("<?xml") || t.startsWith("<opml")) return opml(text)
        if (lower.endsWith(".html") || t.startsWith("<!DOCTYPE html", true) || t.startsWith("<html", true)) return takeoutHistoryHtml(text)
        if (lower.endsWith(".db") || (t.startsWith("{") && Regex("""\}\s*\n\s*\{""").containsMatchIn(t))) return freeTubeDb(text)
        if (t.startsWith("{") || t.startsWith("[")) {
            return runCatching { jsonExport(json.parseToJsonElement(t)) }.getOrElse { freeTubeDb(text) }
        }
        if (lower.endsWith(".csv") || t.lineSequence().firstOrNull()?.contains(',') == true) {
            val header = t.lineSequence().first().lowercase()
            if (Regex("""video id|time added|playlist video""").containsMatchIn(header) || lower.contains("playlists/") || lower.endsWith("-videos.csv")) {
                return takeoutPlaylistCsv(text, fileName)
            }
            val r = takeoutSubscriptionsCsv(text)
            if (r.subscriptions.isNotEmpty()) return r
        }
        return plainText(text)
    }

    // ───────── exporters ─────────
    fun toNewPipeJson(subs: List<Channel>): String {
        val items = subs.joinToString(",\n") { """    {"service_id": 0, "url": "https://www.youtube.com/channel/${it.id}", "name": ${JsonPrimitive(it.name)}}""" }
        return "{\n  \"app_version\": \"0.27.0\",\n  \"app_version_int\": 999,\n  \"subscriptions\": [\n$items\n  ]\n}\n"
    }

    fun toOpml(subs: List<Channel>): String {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
        val lines = subs.joinToString("\n") { """<outline text="${esc(it.name)}" title="${esc(it.name)}" type="rss" xmlUrl="https://www.youtube.com/feeds/videos.xml?channel_id=${it.id}"/>""" }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"1.1\">\n<head><title>ViTube subscriptions</title></head>\n<body>\n<outline text=\"YouTube Subscriptions\" title=\"YouTube Subscriptions\">\n$lines\n</outline>\n</body>\n</opml>\n"
    }

    fun toTakeoutCsv(subs: List<Channel>): String {
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        return "Channel Id,Channel Url,Channel Title\n" + subs.joinToString("\n") { "${it.id},${q("http://www.youtube.com/channel/${it.id}")},${q(it.name)}" } + "\n"
    }

    // ───────── helpers ─────────
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }
    private fun unescape(s: String) = s.replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

    @Suppress("unused")
    private fun parseDate(s: String) = runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
}
