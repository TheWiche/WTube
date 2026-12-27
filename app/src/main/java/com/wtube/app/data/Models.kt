package com.wtube.app.data

/** A video as shown in any list. Only [id] and [title] are guaranteed. */
data class Video(
    val id: String,
    val title: String,
    val channel: String = "",
    val channelUrl: String = "",
    val channelAvatar: String = "",
    val thumbnail: String = "",
    val durationSec: Long = 0,
    val views: Long = -1,
    val uploaded: String = "",
    val uploadedAtMs: Long = 0,
    val live: Boolean = false
) {
    val url: String get() = "https://www.youtube.com/watch?v=$id"
}

data class Channel(
    val url: String,
    val name: String,
    val avatar: String = "",
    val subscribers: Long = -1
)

/** Everything needed to play one video, plus what the player screen shows below it. */
data class PlayableStream(
    val video: Video,
    val hlsUrl: String?,
    /** Used together with [audioUrl] when there is no HLS playlist. */
    val videoUrl: String?,
    val audioUrl: String?,
    val related: List<Video>,
    val subscribers: Long,
    val likes: Long,
    val description: String,
    /** Every size the video has, as separate files. Null for live videos. */
    val adaptive: Adaptive? = null
)

data class SearchPage(val videos: List<Video>, val channels: List<Channel>, val next: Any?)

data class ChannelPage(
    val channel: Channel,
    val banner: String,
    val videos: List<Video>,
    val next: Any?
)
