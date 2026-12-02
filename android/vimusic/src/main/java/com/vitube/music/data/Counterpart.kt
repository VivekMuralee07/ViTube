package com.vitube.music.data

import com.vitube.app.data.NetworkDownloader
import com.vitube.music.MusicApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * YouTube Music links every song to its official music video (the "Song / Video" switch in
 * its player). This asks YouTube Music for that link, so "Watch video in ViTube" opens exactly
 * the video YouTube Music would show.
 */
object Counterpart {
    /** The video's kind on YouTube Music: OMV = official music video, ATV = audio track, UGC = user video. */
    data class Track(val id: String, val type: String)

    sealed interface Result {
        /** The song is already the official music video. */
        data object IsVideo : Result
        data class Video(val id: String) : Result
        data object Unknown : Result
    }

    private const val FALLBACK_VERSION = "1.20250101.01.00"

    suspend fun find(videoId: String): Result = withContext(Dispatchers.IO) {
        runCatching {
            val version = runCatching { org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getYoutubeMusicClientVersion() }.getOrNull() ?: FALLBACK_VERSION
            val body = buildJsonObject {
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB_REMIX"); put("clientVersion", version); put("hl", "en"); put("gl", "US")
                    }
                }
                put("videoId", videoId)
                put("playlistId", "RDAMVM$videoId")
                put("enablePersistentPlaylistPanel", true)
                put("isAudioOnly", true)
            }.toString()
            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/next?prettyPrint=false")
                .post(body.toRequestBody("application/json".toMediaType()))
                .header("User-Agent", NetworkDownloader.USER_AGENT)
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .header("X-YouTube-Client-Name", "67")
                .header("X-YouTube-Client-Version", version)
                .build()
            val text = MusicApp.instance.http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body.string() else null } ?: return@runCatching Result.Unknown
            parse(Json.parseToJsonElement(text), videoId)
        }.getOrDefault(Result.Unknown)
    }

    private fun parse(root: JsonElement, videoId: String): Result {
        // The first queue entry is the song itself; a wrapper holds it plus its counterpart.
        val wrapper = first(root, "playlistPanelVideoWrapperRenderer") as? JsonObject
        if (wrapper != null) {
            val primary = (wrapper["primaryRenderer"] as? JsonObject)?.let { track(it) }
            val counter = (wrapper["counterpart"] as? JsonArray)?.mapNotNull { c -> ((c as? JsonObject)?.get("counterpartRenderer") as? JsonObject)?.let { track(it) } }.orEmpty()
            val all = listOfNotNull(primary) + counter
            if (all.none { it.id == videoId }) return Result.Unknown
            if (all.firstOrNull { it.id == videoId }?.type == "MUSIC_VIDEO_TYPE_OMV") return Result.IsVideo
            all.firstOrNull { it.id != videoId && it.type == "MUSIC_VIDEO_TYPE_OMV" }?.let { return Result.Video(it.id) }
            all.firstOrNull { it.id != videoId && it.type != "MUSIC_VIDEO_TYPE_ATV" }?.let { return Result.Video(it.id) }
            return Result.Unknown
        }
        val single = (first(root, "playlistPanelVideoRenderer") as? JsonObject)?.let { track(JsonObject(mapOf("playlistPanelVideoRenderer" to it))) }
        return if (single?.id == videoId && single.type == "MUSIC_VIDEO_TYPE_OMV") Result.IsVideo else Result.Unknown
    }

    private fun track(holder: JsonObject): Track? {
        val r = holder["playlistPanelVideoRenderer"] as? JsonObject ?: return null
        val id = (r["videoId"] as? JsonPrimitive)?.contentOrNull ?: return null
        val type = (first(r, "musicVideoType") as? JsonPrimitive)?.contentOrNull.orEmpty()
        return Track(id, type)
    }

    /** First value stored under [key] anywhere in the tree (depth-first). */
    private fun first(e: JsonElement, key: String): JsonElement? = when (e) {
        is JsonObject -> e[key] ?: e.values.firstNotNullOfOrNull { first(it, key) }
        is JsonArray -> e.firstNotNullOfOrNull { first(it, key) }
        else -> null
    }
}
