package com.wtube.app.data

/** One vertical video of the Shorts feed, with what the feed itself says about it. */
data class ShortVideo(
    val id: String,
    val title: String = "",
    /** As YouTube names it on Shorts: the channel's handle. */
    val channel: String = "",
    val channelUrl: String = "",
    val channelAvatar: String = "",
    /** The vertical picture, shown until the video starts. */
    val picture: String = "",
    val likes: Long = -1,
    /** Only known with an account. */
    val liked: Boolean = false,
    /** The feed brings the title and channel of only some; the rest are asked for one by one. */
    val detailed: Boolean = false,
    /** What YouTube wants back when asked about this one. */
    val params: String = ""
) {
    /** The same video as the rest of the app knows it. */
    fun asVideo() = Video(
        id = id,
        title = title,
        channel = channel,
        channelUrl = channelUrl,
        channelAvatar = channelAvatar,
        thumbnail = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
    )
}

/** Some Shorts, and the token that asks for the ones after them. */
data class ShortsPage(val shorts: List<ShortVideo>, val next: String?)
