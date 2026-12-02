package com.vitube.app.data

import kotlinx.serialization.Serializable

@Serializable
data class Video(
    val id: String,
    val title: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val channelAvatar: String? = null,
    val thumbnail: String? = null,
    val duration: Long = 0,
    val views: Long = -1,
    val uploaded: String? = null,
    val uploadedAt: Long? = null,
    val isShort: Boolean = false,
    val isLive: Boolean = false,
) {
    val url get() = "https://www.youtube.com/watch?v=$id"
    val thumb get() = thumbnail ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"

    /**
     * Thumbnail URLs to try, best first. YouTube's largest is maxresdefault (1280×720), which
     * not every video has, so we fall back to hq720 (1280×720, newer videos), then whatever
     * YouTube gave us, then hqdefault (480×360, always exists).
     */
    fun thumbCandidates(highRes: Boolean): List<String> {
        val base = "https://i.ytimg.com/vi/$id"
        if (isShort && thumbnail != null) return listOf(thumbnail, "$base/hqdefault.jpg").distinct()
        return buildList {
            if (highRes) { add("$base/maxresdefault.jpg"); add("$base/hq720.jpg") }
            thumbnail?.let { add(it) }
            add("$base/hqdefault.jpg")
        }.distinct()
    }
}

@Serializable
data class Channel(
    val id: String,
    val name: String = "",
    val avatar: String? = null,
    val subscribers: Long = -1,
    val handle: String? = null,
    val addedAt: Long = 0,
    /** Bell: notify about new uploads. */
    val notify: Boolean = false,
) {
    val url get() = "https://www.youtube.com/channel/$id"
}

@Serializable
data class PlaylistRef(
    val id: String,
    val title: String = "",
    val thumbnail: String? = null,
    val uploader: String = "",
    val count: Long = -1,
)

/** Anything that can appear in a list of results. */
sealed interface Item {
    data class V(val video: Video) : Item
    data class C(val channel: Channel) : Item
    data class P(val playlist: PlaylistRef) : Item
}

@Serializable
data class HistoryEntry(val video: Video, val watchedAt: Long)

@Serializable
data class Progress(val positionMs: Long, val durationMs: Long, val at: Long)

@Serializable
data class LocalPlaylist(
    val id: String,
    val title: String,
    val description: String = "",
    val videos: List<Video> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** Music playlist: lives in the Music tab and plays as audio. */
    val music: Boolean = false,
)

data class Chapter(val title: String, val startSec: Int, val thumbnail: String?)

data class Comment(
    val id: String,
    val author: String,
    val authorAvatar: String?,
    val authorChannelId: String,
    val text: String,
    val likes: String,
    val published: String,
    val replyCount: Int,
    val pinned: Boolean,
    val hearted: Boolean,
    val isOwner: Boolean,
    val repliesPage: org.schabi.newpipe.extractor.Page?,
)
