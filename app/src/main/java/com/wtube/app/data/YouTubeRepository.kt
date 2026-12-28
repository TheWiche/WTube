package com.wtube.app.data

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

/** The only class that talks to YouTube. Plain Kotlin, so it also runs in JVM tests. */
class YouTubeRepository(private val language: String = "es", private val country: String = "CO") {

    private val youtube = ServiceList.YouTube
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private class Cached(val request: Deferred<PlayableStream>, val createdAt: Long)

    private val streams = ConcurrentHashMap<String, Cached>()

    init {
        NewPipe.init(ExtractorDownloader, Localization(language), ContentCountry(country))
    }

    /**
     * Stream addresses of a video. Calls for the same video share one request, so a prefetch and
     * the tap that follows it cost a single extraction.
     */
    suspend fun stream(id: String): PlayableStream = request(id).await()

    /** Starts extracting [id] so that playing it later begins sooner. */
    fun prefetch(id: String) {
        request(id)
    }

    fun forget(id: String) {
        streams.remove(id)
    }

    @Synchronized
    private fun request(id: String): Deferred<PlayableStream> {
        val now = System.currentTimeMillis()
        streams[id]?.let { cached ->
            @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
            val failed = cached.request.isCompleted && cached.request.getCompletionExceptionOrNull() != null
            if (!failed && now - cached.createdAt < STREAM_TTL_MS) return cached.request
        }
        if (streams.size >= MAX_CACHED_STREAMS) {
            streams.entries.minByOrNull { it.value.createdAt }?.let { streams.remove(it.key) }
        }
        val request = scope.async { extract(id) }
        streams[id] = Cached(request, now)
        return request
    }

    private fun extract(id: String): PlayableStream {
        val refused = try {
            return fromExtractor(id)
        } catch (e: ParsingException) {
            e
        }
        return runCatching { BackupPlayer.stream(id, language, country) }.getOrNull() ?: throw refused
    }

    private fun fromExtractor(id: String): PlayableStream {
        val info = StreamInfo.getInfo(youtube, "https://www.youtube.com/watch?v=$id")
        val live = info.streamType == StreamType.LIVE_STREAM
        val video = Video(
            id = id,
            title = info.name,
            channel = info.uploaderName.orEmpty(),
            channelUrl = info.uploaderUrl.orEmpty(),
            channelAvatar = info.uploaderAvatars.best(AVATAR_WIDTH),
            thumbnail = info.thumbnails.best(THUMBNAIL_WIDTH),
            durationSec = info.duration,
            views = info.viewCount,
            uploaded = info.textualUploadDate.orEmpty(),
            uploadedAtMs = info.uploadDate?.instant?.toEpochMilli() ?: 0,
            live = live
        )
        // Fallback pair for videos without HLS: H.264 up to 1080p plays on every device.
        val videoOnly = info.videoOnlyStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }
            .filter { it.height <= 1080 }
            .sortedWith(compareByDescending<org.schabi.newpipe.extractor.stream.VideoStream> {
                it.codec.orEmpty().startsWith("avc")
            }.thenByDescending { it.height })
            .firstOrNull()
        val audio = info.audioStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }
            // The video's own language before any dub.
            .minWithOrNull(compareBy<AudioStream>({ !it.isOriginal() }, { -it.averageBitrate }))
        return PlayableStream(
            video = video,
            hlsUrl = info.hlsUrl?.takeIf { it.isNotBlank() },
            videoUrl = videoOnly?.content,
            audioUrl = audio?.content,
            related = info.relatedItems.videos(),
            subscribers = info.uploaderSubscriberCount,
            likes = info.likeCount,
            description = info.description?.content.orEmpty(),
            adaptive = if (live) null else adaptive(info)
        )
    }

    /** The files with an index, the ones that can be asked for piece by piece. */
    private fun adaptive(info: StreamInfo): Adaptive? {
        val video = info.videoOnlyStreams.mapNotNull {
            val mimeType = it.format?.mimeType
            val indexed = it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl &&
                it.initEnd > 0 && it.indexEnd > it.indexStart && it.indexStart > 0
            if (!indexed || mimeType == null || it.codec.isNullOrEmpty() || it.width <= 0 || it.height <= 0) null
            else Track(
                id = it.itag.toString(),
                url = it.content,
                mimeType = mimeType,
                codecs = it.codec.orEmpty(),
                bitrate = it.bitrate,
                initRange = "${it.initStart}-${it.initEnd}",
                indexRange = "${it.indexStart}-${it.indexEnd}",
                width = it.width,
                height = it.height,
                fps = it.fps
            )
        }
        val audio = info.audioStreams.mapNotNull {
            val mimeType = it.format?.mimeType
            val indexed = it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl &&
                it.initEnd > 0 && it.indexEnd > it.indexStart && it.indexStart > 0
            if (!indexed || mimeType == null || it.codec.isNullOrEmpty()) null
            else Track(
                id = "${it.itag}-${it.audioTrackId.orEmpty()}",
                url = it.content,
                mimeType = mimeType,
                codecs = it.codec.orEmpty(),
                bitrate = it.bitrate,
                initRange = "${it.initStart}-${it.initEnd}",
                indexRange = "${it.indexStart}-${it.indexEnd}",
                sampleRate = it.itagItem?.sampleRate?.takeIf { rate -> rate > 0 } ?: 48_000,
                channels = it.itagItem?.audioChannels?.takeIf { count -> count > 0 } ?: 2,
                original = it.isOriginal(),
                evened = it.itagItem?.isDrc == true
            )
        }
        val sound = bestAudio(audio) ?: return null
        val durationMs = info.duration * 1000
        return if (video.isEmpty() || durationMs <= 0) null else Adaptive(durationMs, video, sound)
    }

    private fun AudioStream.isOriginal() = audioTrackType == null || audioTrackType == AudioTrackType.ORIGINAL

    suspend fun suggestions(query: String): List<String> = io {
        youtube.suggestionExtractor.suggestionList(query)
    }

    suspend fun search(query: String): SearchPage = io {
        val handler = youtube.searchQHFactory.fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.ALL), "")
        val info = SearchInfo.getInfo(youtube, handler)
        searchPage(info.relatedItems, info.nextPage)
    }

    suspend fun searchMore(query: String, next: Any): SearchPage = io {
        val handler = youtube.searchQHFactory.fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.ALL), "")
        val page = SearchInfo.getMoreItems(youtube, handler, next as Page)
        searchPage(page.items, page.nextPage)
    }

    private fun searchPage(items: List<InfoItem>, next: Page?) = SearchPage(
        videos = items.videos(),
        channels = items.filterIsInstance<ChannelInfoItem>().map {
            Channel(it.url, it.name, it.thumbnails.best(AVATAR_WIDTH), it.subscriberCount)
        },
        next = next
    )

    private class ChannelCursor(val tab: ListLinkHandler, val page: Page, val channel: Channel)

    suspend fun channel(url: String): ChannelPage = io {
        val info = ChannelInfo.getInfo(youtube, url)
        val channel = Channel(info.url, info.name, info.avatars.best(AVATAR_WIDTH), info.subscriberCount)
        val tab = info.tabs.firstOrNull { it.contentFilters.contains(ChannelTabs.VIDEOS) }
        val videos = tab?.let { ChannelTabInfo.getInfo(youtube, it) }
        ChannelPage(
            channel = channel,
            banner = info.banners.best(BANNER_WIDTH),
            videos = videos?.relatedItems?.videos().orEmpty().map { it.from(channel) },
            next = videos?.nextPage?.let { ChannelCursor(tab, it, channel) }
        )
    }

    suspend fun channelMore(next: Any): Pair<List<Video>, Any?> = io {
        val cursor = next as ChannelCursor
        val page = ChannelTabInfo.getMoreItems(youtube, cursor.tab, cursor.page)
        page.items.videos().map { it.from(cursor.channel) } to
            page.nextPage?.let { ChannelCursor(cursor.tab, it, cursor.channel) }
    }

    /** Popular videos for a user with no history yet. Sections that fail are skipped. */
    suspend fun trending(): List<List<Video>> = coroutineScope {
        listOf("trending_gaming", "live", "trending_podcasts_episodes")
            .map { id ->
                async(Dispatchers.IO) {
                    runCatching { KioskInfo.getInfo(youtube, kioskUrl(id)).relatedItems.videos() }
                        .getOrDefault(emptyList())
                }
            }
            .awaitAll()
    }

    private fun kioskUrl(id: String): String =
        youtube.kioskList.getListLinkHandlerFactoryByType(id).fromId(id).url

    private fun Video.from(channel: Channel) = copy(
        channel = channel.name,
        channelUrl = channel.url,
        channelAvatar = channel.avatar
    )

    private fun List<InfoItem>.videos(): List<Video> =
        filterIsInstance<StreamInfoItem>()
            .filterNot { it.isShortFormContent }
            .mapNotNull { item ->
                val id = videoId(item.url) ?: return@mapNotNull null
                Video(
                    id = id,
                    title = item.name,
                    channel = item.uploaderName.orEmpty(),
                    channelUrl = item.uploaderUrl.orEmpty(),
                    channelAvatar = item.uploaderAvatars.best(AVATAR_WIDTH),
                    thumbnail = item.thumbnails.best(THUMBNAIL_WIDTH),
                    durationSec = item.duration.coerceAtLeast(0),
                    views = item.viewCount,
                    uploaded = item.textualUploadDate.orEmpty(),
                    uploadedAtMs = item.uploadDate?.instant?.toEpochMilli() ?: 0,
                    live = item.streamType == StreamType.LIVE_STREAM
                )
            }

    private suspend fun <T> io(block: () -> T): T = runInterruptible(Dispatchers.IO, block)

    companion object {
        private const val STREAM_TTL_MS = 2 * 60 * 60 * 1000L
        private const val MAX_CACHED_STREAMS = 24
        private const val THUMBNAIL_WIDTH = 720
        private const val AVATAR_WIDTH = 176
        private const val BANNER_WIDTH = 1280
        private val VIDEO_ID = Regex("(?:[?&]v=|youtu\\.be/)([A-Za-z0-9_-]{11})")

        fun videoId(url: String): String? = VIDEO_ID.find(url)?.groupValues?.get(1)

        /** The smallest image at least [width] wide, or the largest there is. */
        private fun List<Image>.best(width: Int): String =
            (filter { it.width >= width }.minByOrNull { it.width } ?: maxByOrNull { it.width })
                ?.url.orEmpty()
    }
}
