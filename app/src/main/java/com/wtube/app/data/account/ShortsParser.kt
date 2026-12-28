package com.wtube.app.data.account

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import com.wtube.app.data.ShortVideo
import com.wtube.app.data.ShortsPage

/**
 * Reads the Shorts feed: the Short that opens it, pages of the ones that follow, and what is known
 * about one of them. In a page, most bring only their picture. Ads are left out.
 */
object ShortsParser {

    /** The Short that opens the feed, or null if the answer brings none. */
    fun first(answer: JsonObject): ShortVideo? =
        short(answer.getObject("replacementEndpoint").getObject("reelWatchEndpoint"), answer.getObject("overlay"))

    /** [short] with what [answer], asked about it, says. */
    fun details(answer: JsonObject, short: ShortVideo): ShortVideo =
        read(short, answer.getObject("overlay")).copy(detailed = true)

    fun page(answer: JsonObject): ShortsPage = ShortsPage(
        shorts = answer.getArray("entries").filterIsInstance<JsonObject>().mapNotNull { entry ->
            val endpoint = entry.getObject("command").getObject("reelWatchEndpoint")
            short(endpoint, AccountParser.first(endpoint, "reelPlayerOverlayViewModel"))
        },
        next = answer.getObject("continuationEndpoint").getObject("continuationCommand").getString("token")
    )

    private fun short(endpoint: JsonObject, overlay: Any?): ShortVideo? {
        val id = endpoint.getString("videoId") ?: return null
        if ("adClientParams" in endpoint) return null
        val short = ShortVideo(
            id = id,
            picture = lastUrl(endpoint.getObject("thumbnail").getArray("thumbnails"))
                .ifEmpty { "https://i.ytimg.com/vi/$id/frame0.jpg" },
            params = endpoint.getString("params").orEmpty()
        )
        return if (AccountParser.first(overlay, "reelPlayerOverlayViewModel") == null &&
            AccountParser.first(overlay, "reelChannelBarViewModel") == null
        ) {
            short
        } else {
            read(short, overlay).copy(detailed = true)
        }
    }

    private fun read(short: ShortVideo, overlay: Any?): ShortVideo {
        val channelBar = AccountParser.first(overlay, "reelChannelBarViewModel") as? JsonObject ?: JsonObject()
        val name = channelBar.getObject("channelName")
        val channelId = (AccountParser.first(name, "browseEndpoint") as? JsonObject)?.getString("browseId")
        val title = (AccountParser.first(overlay, "shortsVideoTitleViewModel") as? JsonObject)
            ?.getObject("text")?.getString("content")
        val like = (AccountParser.first(overlay, "likeButtonViewModel") as? JsonObject) ?: JsonObject()
        val likes = like.getObject("toggleButtonViewModel").getObject("toggleButtonViewModel")
            .getObject("defaultButtonViewModel").getObject("buttonViewModel").getString("title")
        val status = (AccountParser.first(like, "likeStatusEntity") as? JsonObject)?.getString("likeStatus")
        return short.copy(
            title = title.orEmpty(),
            channel = name.getString("content").orEmpty(),
            channelUrl = channelId?.let { "https://www.youtube.com/channel/$it" }.orEmpty(),
            channelAvatar = lastUrl(AccountParser.first(channelBar, "sources")),
            likes = count(likes),
            liked = status == "LIKE"
        )
    }

    private fun lastUrl(pictures: Any?): String =
        ((pictures as? JsonArray)?.lastOrNull() as? JsonObject)?.getString("url").orEmpty()

    /** "834", "2.2k", "2,2 K", "1,5 M" or "12 mil" as a number; -1 when it says something else. */
    fun count(text: String?): Long {
        val match = COUNT.matchEntire(text.orEmpty().replace('\u00a0', ' ').trim()) ?: return -1
        val (digits, unit) = match.destructured
        val factor = when (unit.lowercase()) {
            "" -> 1L
            "k", "mil" -> 1_000L
            "m" -> 1_000_000L
            else -> 1_000_000_000L
        }
        // Without a unit, points and commas only group the thousands.
        val number = if (factor == 1L) digits.filter(Char::isDigit) else digits.replace(',', '.')
        return number.toDoubleOrNull()?.let { (it * factor).toLong() } ?: -1
    }

    private val COUNT = Regex("([0-9][0-9.,]*) ?([kKmMbB]|mil)?")
}
