package com.vitube.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.security.MessageDigest

@Serializable
data class SponsorSegment(val start: Double, val end: Double, val category: String, val uuid: String)

@Serializable
private data class SbVideo(val videoID: String, val segments: List<SbSegment> = emptyList())

@Serializable
private data class SbSegment(val segment: List<Double>, val category: String, val UUID: String, val actionType: String = "skip")

@Serializable
data class Votes(val likes: Long = 0, val dislikes: Long = 0, val rating: Double = 0.0)

/** SponsorBlock and Return YouTube Dislike (community APIs, no Google involved). */
class Community(private val client: OkHttpClient) {

    suspend fun sponsorSegments(videoId: String, categories: Collection<String>): List<SponsorSegment> = withContext(Dispatchers.IO) {
        if (categories.isEmpty()) return@withContext emptyList()
        // Privacy: only a 4-character prefix of the hashed video id is sent.
        val prefix = MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray()).joinToString("") { "%02x".format(it) }.take(4)
        val cats = URLEncoder.encode(categories.joinToString(",", "[", "]") { "\"$it\"" }, "UTF-8")
        val req = Request.Builder().url("https://sponsor.ajay.app/api/skipSegments/$prefix?categories=$cats").build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList()
                json.decodeFromString<List<SbVideo>>(res.body.string())
                    .firstOrNull { it.videoID == videoId }?.segments.orEmpty()
                    .filter { it.actionType == "skip" && it.segment.size == 2 }
                    .map { SponsorSegment(it.segment[0], it.segment[1], it.category, it.UUID) }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun votes(videoId: String): Votes? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("https://returnyoutubedislikeapi.com/votes?videoId=$videoId").build()
        runCatching {
            client.newCall(req).execute().use { res -> if (res.isSuccessful) json.decodeFromString<Votes>(res.body.string()) else null }
        }.getOrNull()
    }
}
