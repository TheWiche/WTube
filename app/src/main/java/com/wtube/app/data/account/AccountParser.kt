package com.wtube.app.data.account

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import com.wtube.app.data.Channel
import com.wtube.app.data.Video
import com.wtube.app.data.YouTubeRepository
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.localization.TimeAgoParser
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper.getTextFromObject
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeChannelInfoItemExtractor
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamInfoItemExtractor
import org.schabi.newpipe.extractor.services.youtube.extractors.YoutubeStreamInfoItemLockupExtractor
import org.schabi.newpipe.extractor.stream.StreamInfoItemExtractor
import org.schabi.newpipe.extractor.stream.StreamType

data class Playlist(val id: String, val title: String, val thumbnail: String = "", val detail: String = "")

data class Profile(val name: String, val handle: String = "", val avatar: String = "")

/**
 * Reads answers of YouTube's API. YouTube moves things around often, so instead of following fixed
 * paths this looks for the known kinds of item wherever they are, in the order they come. Shorts
 * are left out.
 */
class AccountParser(private val timeAgo: TimeAgoParser) {

    fun videos(root: Any?): List<Video> {
        val found = LinkedHashMap<String, Video>()
        walk(root) { key, value ->
            val extractor: StreamInfoItemExtractor? = when (key) {
                "videoRenderer", "gridVideoRenderer", "compactVideoRenderer", "playlistVideoRenderer" ->
                    YoutubeStreamInfoItemExtractor(value, timeAgo)
                "lockupViewModel" ->
                    if (value.getString("contentType") == "LOCKUP_CONTENT_TYPE_VIDEO") {
                        YoutubeStreamInfoItemLockupExtractor(value, timeAgo)
                    } else null
                else -> null
            }
            if (extractor == null) return@walk key in SKIPPED
            video(extractor)?.let { found.putIfAbsent(it.id, it) }
            true
        }
        return found.values.toList()
    }

    fun channels(root: Any?): List<Channel> {
        val found = LinkedHashMap<String, Channel>()
        walk(root) { key, value ->
            if (key != "channelRenderer" && key != "gridChannelRenderer") return@walk false
            val extractor = YoutubeChannelInfoItemExtractor(value)
            val url = read { extractor.getUrl() }
            val name = read { extractor.getName() }
            if (url != null && name != null) {
                found.putIfAbsent(
                    url,
                    Channel(url, name, read { extractor.getThumbnails() }.best(AVATAR_WIDTH), read { extractor.subscriberCount } ?: -1)
                )
            }
            true
        }
        return found.values.toList()
    }

    fun playlists(root: Any?): List<Playlist> {
        val found = LinkedHashMap<String, Playlist>()
        walk(root) { key, value ->
            val playlist = when (key) {
                "lockupViewModel" -> if (value.getString("contentType") in PLAYLIST_TYPES) {
                    val title = value.getObject("metadata").getObject("lockupMetadataViewModel")
                        .getObject("title").getString("content")
                    val sources = first(value.getObject("contentImage"), "sources") as? JsonArray
                    val badge = first(value.getObject("contentImage"), "thumbnailBadgeViewModel") as? JsonObject
                    title?.let {
                        Playlist(
                            value.getString("contentId").orEmpty(), it,
                            absolute((sources?.lastOrNull() as? JsonObject)?.getString("url")),
                            videoCount(badge?.getString("text"))
                        )
                    }
                } else null
                "gridPlaylistRenderer", "playlistRenderer" -> getTextFromObject(value.getObject("title"))?.let {
                    val thumbnails = first(value, "thumbnails") as? JsonArray
                    Playlist(
                        value.getString("playlistId").orEmpty(), it,
                        absolute((thumbnails?.lastOrNull() as? JsonObject)?.getString("url")),
                        videoCount(getTextFromObject(value.getObject("videoCountText")))
                    )
                }
                else -> return@walk false
            }
            // Mixes are endless lists YouTube makes up as you go: they cannot be browsed.
            if (playlist != null && playlist.id.isNotEmpty() && !playlist.id.startsWith("RD")) {
                found.putIfAbsent(playlist.id, playlist)
            }
            true
        }
        return found.values.toList()
    }

    /**
     * The token that asks for the next page. A playlist's own comes first, since its page may carry
     * another one for recommendations. Elsewhere it is the last one: shelves may have theirs.
     */
    fun continuation(root: Any?): String? =
        first(root, "playlistVideoListRenderer")?.let(::lastToken) ?: lastToken(root)

    private fun lastToken(root: Any?): String? {
        var token: String? = null
        walk(root) { key, value ->
            val command = when (key) {
                "continuationItemRenderer" -> first(value, "continuationCommand")
                // The newer shape wraps the command in another of the same name.
                "continuationItemViewModel" -> first(first(value, "innertubeCommand"), "continuationCommand")
                else -> return@walk false
            }
            (command as? JsonObject)?.getString("token")?.let { token = it }
            true
        }
        return token
    }

    fun liked(next: JsonObject): Boolean? {
        val status = (first(next, "likeStatusEntity") as? JsonObject)?.getString("likeStatus")
            ?: first(next, "likeStatus") as? String
        return status?.let { it == "LIKE" }
    }

    /** Whether the channel of the video is subscribed, and that channel's id. */
    fun subscription(next: JsonObject): Pair<Boolean?, String?> {
        val owner = first(next, "videoSecondaryInfoRenderer") as? JsonObject ?: next
        val button = first(owner, "subscribeButtonRenderer") as? JsonObject
        val subscribed = button?.takeIf { "subscribed" in it }?.getBoolean("subscribed")
            ?: (first(next, "subscriptionStateEntity") as? JsonObject)?.getBoolean("subscribed")
        val channelId = button?.getString("channelId")
            ?: (first(owner, "browseEndpoint") as? JsonObject)?.getString("browseId")?.takeIf { it.startsWith("UC") }
        return subscribed to channelId
    }

    fun profile(menu: JsonObject): Profile? {
        val header = first(menu, "activeAccountHeaderRenderer") as? JsonObject ?: return null
        val name = getTextFromObject(header.getObject("accountName")) ?: return null
        val photos = header.getObject("accountPhoto").getArray("thumbnails")
        return Profile(
            name,
            getTextFromObject(header.getObject("channelHandle")).orEmpty(),
            absolute((photos.lastOrNull() as? JsonObject)?.getString("url"))
        )
    }

    private fun video(item: StreamInfoItemExtractor): Video? {
        if (read { item.isAd } == true || read { item.isShortFormContent } == true) return null
        val id = read { item.getUrl() }?.let(YouTubeRepository::videoId) ?: return null
        val type = read { item.streamType }
        return Video(
            id = id,
            title = read { item.getName() } ?: return null,
            channel = read { item.uploaderName }.orEmpty(),
            channelUrl = read { item.uploaderUrl }.orEmpty(),
            channelAvatar = read { item.uploaderAvatars }.best(AVATAR_WIDTH),
            thumbnail = read { item.getThumbnails() }.best(THUMBNAIL_WIDTH),
            durationSec = (read { item.duration } ?: 0).coerceAtLeast(0),
            views = read { item.viewCount } ?: -1,
            uploaded = read { item.textualUploadDate }.orEmpty(),
            uploadedAtMs = read { item.uploadDate?.instant?.toEpochMilli() } ?: 0,
            live = type == StreamType.LIVE_STREAM || type == StreamType.AUDIO_LIVE_STREAM
        )
    }

    /** "12 videos" in the app's language; anything else as it comes. */
    private fun videoCount(text: String?): String {
        val count = VIDEO_COUNT.matchEntire(text.orEmpty())?.groupValues?.get(1) ?: return text.orEmpty()
        return if (count == "1") "1 vídeo" else "${count.replace(',', '.')} vídeos"
    }

    /** YouTube writes some picture addresses without their `https:`. */
    private fun absolute(url: String?) = url.orEmpty().let { if (it.startsWith("//")) "https:$it" else it }

    private inline fun <T> read(field: () -> T): T? = try {
        field()
    } catch (e: Exception) {
        null
    }

    private fun List<Image>?.best(width: Int): String = this?.let { images ->
        (images.filter { it.width >= width }.minByOrNull { it.width } ?: images.maxByOrNull { it.width })?.url
    }.orEmpty()

    companion object {
        private const val THUMBNAIL_WIDTH = 720
        private const val AVATAR_WIDTH = 120
        private val SKIPPED = setOf("reelItemRenderer", "shortsLockupViewModel", "adSlotRenderer")
        private val PLAYLIST_TYPES = setOf(
            "LOCKUP_CONTENT_TYPE_PLAYLIST", "LOCKUP_CONTENT_TYPE_PODCAST",
            "LOCKUP_CONTENT_TYPE_SHOW", "LOCKUP_CONTENT_TYPE_COURSE"
        )
        private val VIDEO_COUNT = Regex("([0-9][0-9,]*) videos?")

        /** Calls [visit] on every object under [node]; a true answer stops it going further in. */
        fun walk(node: Any?, visit: (String, JsonObject) -> Boolean) {
            when (node) {
                is JsonObject -> for ((key, value) in node) {
                    if (value is JsonObject && visit(key, value)) continue
                    walk(value, visit)
                }
                is JsonArray -> for (value in node) walk(value, visit)
            }
        }

        /** The first value stored under [name] anywhere below [node]. */
        fun first(node: Any?, name: String): Any? {
            when (node) {
                is JsonObject -> {
                    node[name]?.let { return it }
                    for (value in node.values) first(value, name)?.let { return it }
                }
                is JsonArray -> for (value in node) first(value, name)?.let { return it }
            }
            return null
        }
    }
}
