package com.wtube.app.data.account

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import com.wtube.app.data.Channel
import com.wtube.app.data.ShortVideo
import com.wtube.app.data.ShortsPage
import com.wtube.app.data.Video
import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.localization.TimeAgoPatternsManager
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

data class VideoPage(val videos: List<Video>, val next: String?)

/** What the account knows about the video being watched. */
data class WatchInfo(
    val related: List<Video>,
    val liked: Boolean?,
    val subscribed: Boolean?,
    val channelId: String?
)

/** Everything done with the account: its feeds, lists and buttons. */
class YouTubeAccount(private val api: InnerTube) {

    /** A new one for every answer: the parser of relative dates fixes "now" when it is made. */
    private val parser: AccountParser
        get() = AccountParser(requireNotNull(TimeAgoPatternsManager.getTimeAgoParserFor(Localization("en", "GB"))))

    /** A list such as the home page (`FEwhat_to_watch`) or a playlist (`VL…`). */
    suspend fun feed(browseId: String): VideoPage = io {
        page(api.post("browse") { put("browseId", browseId) })
    }

    suspend fun more(next: String): VideoPage = io {
        page(api.post("browse") { put("continuation", next) })
    }

    suspend fun channels(): List<Channel> = io {
        allPages("FEchannels") { parser.channels(it) }.distinctBy { it.url }
    }

    /** The ids in Watch later, to show which videos are saved. Very long lists are cut short. */
    suspend fun watchLaterIds(): Set<String> = io {
        allPages("VL$WATCH_LATER", WATCH_LATER_PAGES) { response -> parser.videos(response).map { it.id } }.toSet()
    }

    suspend fun playlists(): List<Playlist> = io {
        allPages("FEplaylist_aggregation") { parser.playlists(it) }
            .distinctBy { it.id }
            // Watch later and liked videos have their own entries.
            .filterNot { it.id == WATCH_LATER || it.id == LIKED }
    }

    suspend fun watch(videoId: String): WatchInfo = io {
        val response = api.post("next") { put("videoId", videoId) }
        val secondary = AccountParser.first(response, "secondaryResults")
        val (subscribed, channelId) = parser.subscription(response)
        WatchInfo(
            related = parser.videos(secondary).filterNot { it.id == videoId },
            liked = parser.liked(response),
            subscribed = subscribed,
            channelId = channelId
        )
    }

    /**
     * The Shorts feed, the account's or, without one, the general one: its start, or what follows
     * [next]. Asked for in Spanish, so that titles come as written.
     */
    suspend fun shorts(next: String? = null): ShortsPage = io {
        if (next != null) return@io shortsAfter(next)
        val first = api.post("reel/reel_item_watch", SHORTS_LANGUAGE) {
            put("disablePlayerResponse", true)
            put("inputType", "REEL_WATCH_INPUT_TYPE_SEEDLESS")
            put("params", "CA8%3D")
        }
        val token = first.getString("sequenceContinuation") ?: throw IOException("YouTube no dio la lista de Shorts")
        val page = shortsAfter(token)
        page.copy(shorts = listOfNotNull(ShortsParser.first(first)) + page.shorts)
    }

    /** The title, channel and "likes" of a Short the feed only named. */
    suspend fun shortDetails(short: ShortVideo): ShortVideo = io {
        val answer = api.post("reel/reel_item_watch", SHORTS_LANGUAGE) {
            put("disablePlayerResponse", true)
            put("playerRequest", JsonObject().also { it["videoId"] = short.id })
            // Without these the answer is four times as long.
            if (short.params.isNotEmpty()) put("params", short.params)
        }
        ShortsParser.details(answer, short)
    }

    private fun shortsAfter(token: String): ShortsPage =
        ShortsParser.page(api.post("reel/reel_watch_sequence", SHORTS_LANGUAGE) { put("sequenceParams", token) })

    suspend fun setLiked(videoId: String, liked: Boolean): Unit = io {
        api.post(if (liked) "like/like" else "like/removelike") {
            put("target", JsonObject().also { it["videoId"] = videoId })
        }
    }

    suspend fun setSubscribed(channelId: String, subscribed: Boolean): Unit = io {
        api.post(if (subscribed) "subscription/subscribe" else "subscription/unsubscribe") {
            put("channelIds", JsonArray().also { it.add(channelId) })
        }
    }

    suspend fun setWatchLater(videoId: String, saved: Boolean): Unit = io {
        val action = JsonObject().also {
            if (saved) {
                it["action"] = "ACTION_ADD_VIDEO"
                it["addedVideoId"] = videoId
            } else {
                it["action"] = "ACTION_REMOVE_VIDEO_BY_VIDEO_ID"
                it["removedVideoId"] = videoId
            }
        }
        val response = api.post("browse/edit_playlist") {
            put("playlistId", WATCH_LATER)
            put("actions", JsonArray().also { it.add(action) })
        }
        if (response.getString("status") != "STATUS_SUCCEEDED") throw IOException("YouTube no guardó el cambio")
    }

    suspend fun profile(): Profile = io {
        // Not being able to read it says nothing about the session: a dead one is noticed by the API.
        parser.profile(api.post("account/account_menu") {}) ?: throw IOException("No se pudo leer el perfil")
    }

    /** Starts recording a view of [videoId] in the account's history. */
    suspend fun tracker(videoId: String): WatchTracker = io {
        val cpn = YoutubeParsingHelper.generateContentPlaybackNonce()
        // The web player always says which version of itself is asking.
        val timestamp = runCatching { YoutubeJavaScriptPlayerManager.getSignatureTimestamp(videoId) }.getOrNull()
        val response = api.post("player") {
            put("videoId", videoId)
            put("cpn", cpn)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            if (timestamp != null) {
                put("playbackContext", JsonObject().also { context ->
                    context["contentPlaybackContext"] = JsonObject().also { it["signatureTimestamp"] = timestamp }
                })
            }
        }
        val tracking = response.getObject("playbackTracking")
        val playback = tracking.getObject("videostatsPlaybackUrl").getString("baseUrl")
        val watchtime = tracking.getObject("videostatsWatchtimeUrl").getString("baseUrl")
        if (playback == null || watchtime == null) throw IOException("YouTube no dio dónde registrar lo visto")
        WatchTracker(api::ping, playback, watchtime, cpn)
    }

    private fun page(response: JsonObject) = VideoPage(parser.videos(response), parser.continuation(response))

    private fun <T> allPages(browseId: String, limit: Int = MAX_PAGES, read: (Any?) -> List<T>): List<T> {
        var response = api.post("browse") { put("browseId", browseId) }
        val all = ArrayList(read(response))
        var next = parser.continuation(response)
        var pages = 1
        while (next != null && pages++ < limit) {
            val token: String = next
            response = api.post("browse") { put("continuation", token) }
            all += read(response)
            next = parser.continuation(response)
        }
        return all
    }

    private suspend fun <T> io(block: () -> T): T = runInterruptible(Dispatchers.IO, block)

    companion object {
        const val HOME = "FEwhat_to_watch"
        const val SUBSCRIPTIONS = "FEsubscriptions"
        const val HISTORY = "FEhistory"
        const val WATCH_LATER = "WL"
        const val LIKED = "LL"
        private const val MAX_PAGES = 12
        private const val WATCH_LATER_PAGES = 20
        private const val SHORTS_LANGUAGE = "es-419"
        private val CHANNEL_ID = Regex("channel/(UC[A-Za-z0-9_-]{22})")

        fun channelId(url: String): String? = CHANNEL_ID.find(url)?.groupValues?.get(1)
    }
}

/**
 * Tells YouTube what was watched, the way its own player does, so that history, resume points and
 * recommendations follow. Calls must not overlap.
 */
class WatchTracker(
    private val send: (String) -> Unit,
    private val playbackUrl: String,
    private val watchtimeUrl: String,
    private val cpn: String
) {
    private var reportedSec = 0.0
    private var reportedAtMs = 0L

    fun started(positionSec: Double, nowMs: Long = System.currentTimeMillis()) {
        send(address(playbackUrl, "cmt" to seconds(positionSec)))
        reportedSec = positionSec
        reportedAtMs = nowMs
    }

    /** What was played since the last report, and where it stands now. */
    fun progress(positionSec: Double, playing: Boolean, nowMs: Long = System.currentTimeMillis()) {
        // Further than twice the clock allows means a seek: the part jumped over was not watched.
        val reach = (nowMs - reportedAtMs) / 1000.0 * 2 + 5
        val from = if (positionSec < reportedSec || positionSec - reportedSec > reach) positionSec else reportedSec
        send(
            address(
                watchtimeUrl,
                "st" to seconds(from),
                "et" to seconds(positionSec),
                "cmt" to seconds(positionSec),
                "state" to if (playing) "playing" else "paused",
                "final" to "1"
            )
        )
        reportedSec = positionSec
        reportedAtMs = nowMs
    }

    /** The player jumped: reports what was played up to [fromSec] and carries on from [toSec]. */
    fun seeked(fromSec: Double, toSec: Double, playing: Boolean, nowMs: Long = System.currentTimeMillis()) {
        progress(fromSec, playing, nowMs)
        reportedSec = toSec
    }

    private fun seconds(value: Double) = String.format(java.util.Locale.ROOT, "%.3f", value)

    /** [base] with these query parameters added or replaced. */
    private fun address(base: String, vararg extra: Pair<String, String>): String {
        val added = linkedMapOf("ver" to "2", "cpn" to cpn, "el" to "detailpage", *extra)
        val kept = base.substringAfter('?', "").split('&')
            .filter { it.isNotEmpty() && it.substringBefore('=') !in added }
        val query = kept + added.map { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }
        return base.substringBefore('?') + "?" + query.joinToString("&")
    }
}
