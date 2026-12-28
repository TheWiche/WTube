package com.wtube.app.data

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonWriter
import com.wtube.app.data.account.AccountParser
import com.wtube.app.data.account.InnerTube
import java.net.URLDecoder
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.localization.TimeAgoPatternsManager

/**
 * A second way of getting a video, for when the first one is refused: YouTube does not give the
 * extractor's client the videos "made for kids", and now and then asks it to prove that it is not
 * a bot. The client of its app for creators often gets them, in H.264 up to 1080p.
 */
internal object BackupPlayer {
    private const val CLIENT_NAME = "IOS_PRODUCER"
    private const val CLIENT_ID = "92"
    private const val CLIENT_VERSION = "0.147.945"
    private const val USER_AGENT =
        "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
    private const val PLAYER = "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false"
    /** For titles as their authors wrote them or in Spanish, not translated into English. */
    private const val PAGE_LANGUAGE = "es-419"
    private val AMOUNT = Regex("^(\\d[\\d.,]*)\\s*(k|K|mil|M|B)?")
    private val SINCE = Regex("hace (\\d+) (años?|a\\b|meses|mes|min|m\\b|sem|días?|d\\b|h|s)")

    /** Null when this way is refused too. */
    fun stream(id: String, language: String, country: String): PlayableStream? {
        // What the watch page shows around the video. It also hands out the visitor id to ask with.
        val page = runCatching {
            InnerTube(null, country).post("next", PAGE_LANGUAGE) { put("videoId", id) }
        }.getOrNull()
        val visitor = page?.visitor() ?: runCatching {
            InnerTube(null, country).post("visitor_id", PAGE_LANGUAGE) {}.visitor()
        }.getOrNull()
        return parse(id, player(id, language, country, visitor), page)
    }

    private fun JsonObject.visitor(): String? = getObject("responseContext").getString("visitorData")

    private fun player(id: String, language: String, country: String, visitor: String?): JsonObject {
        val client = JsonObject().apply {
            put("clientName", CLIENT_NAME)
            put("clientVersion", CLIENT_VERSION)
            put("deviceMake", "Apple")
            put("deviceModel", "iPhone16,2")
            put("osName", "iPhone")
            put("osVersion", "18.3.2.22D82")
            put("hl", language)
            put("gl", country)
            visitor?.let { put("visitorData", it) }
        }
        val request = JsonObject().apply {
            put("context", JsonObject().apply { put("client", client) })
            put("videoId", id)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val headers = buildMap {
            put("Content-Type", listOf("application/json"))
            put("User-Agent", listOf(USER_AGENT))
            put("X-Youtube-Client-Name", listOf(CLIENT_ID))
            put("X-Youtube-Client-Version", listOf(CLIENT_VERSION))
            visitor?.let { put("X-Goog-Visitor-Id", listOf(it)) }
        }
        val answer = ExtractorDownloader.post(PLAYER, headers, JsonWriter.string(request).toByteArray())
        return JsonParser.`object`().from(answer.responseBody())
    }

    /** The video out of the player's [answer] and what its watch [page] adds, if it could be read. */
    fun parse(id: String, answer: JsonObject, page: JsonObject?): PlayableStream? {
        if (answer.getObject("playabilityStatus").getString("status") != "OK") return null
        val details = answer.getObject("videoDetails")
        // YouTube can answer with another video, a notice, instead of refusing outright.
        if (details.getString("videoId") != id) return null
        val data = answer.getObject("streamingData")
        val files = data.getArray("adaptiveFormats").filterIsInstance<JsonObject>().filter { it.has("url") }
        val tracks = files.mapNotNull(::track)
        val pictures = tracks.filter { it.height > 0 }
        val sound = bestAudio(tracks.filter { it.height == 0 })
        val live = details.getBoolean("isLive", false)
        val seconds = details.getString("lengthSeconds")?.toLongOrNull() ?: 0
        val hls = data.getString("hlsManifestUrl")
        val picture = pictures.filter { it.height <= 1080 }.maxByOrNull { it.height }
        if (hls == null && (picture == null || sound == null)) return null

        val around = Page(id, page)
        return PlayableStream(
            video = Video(
                id = id,
                title = details.getString("title") ?: return null,
                channel = details.getString("author").orEmpty(),
                channelUrl = details.getString("channelId")?.let { "https://www.youtube.com/channel/$it" }.orEmpty(),
                channelAvatar = around.avatar,
                thumbnail = details.getObject("thumbnail").getArray("thumbnails").filterIsInstance<JsonObject>()
                    .maxByOrNull { it.getInt("width") }?.getString("url").orEmpty(),
                durationSec = seconds,
                views = details.getString("viewCount")?.toLongOrNull() ?: -1,
                uploaded = around.uploaded,
                uploadedAtMs = around.uploadedAtMs,
                live = live
            ),
            hlsUrl = hls,
            videoUrl = picture?.url,
            audioUrl = sound?.url,
            related = around.related,
            subscribers = around.subscribers,
            likes = -1,
            description = details.getString("shortDescription").orEmpty()
                .replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>"),
            adaptive = if (live || sound == null || pictures.isEmpty() || seconds <= 0) null
            else Adaptive(seconds * 1000, pictures, sound)
        )
    }

    /** One of the separate files, if it says enough to be asked for piece by piece. */
    private fun track(file: JsonObject): Track? {
        val type = file.getString("mimeType") ?: return null
        val codecs = type.substringAfter("codecs=\"", "").substringBefore('"')
        val header = file.getObject("initRange")
        val index = file.getObject("indexRange")
        if (codecs.isEmpty() || header.isEmpty() || index.isEmpty()) return null
        val url = file.getString("url")
        val itag = file.getInt("itag").toString()
        val width = file.getInt("width")
        val height = file.getInt("height")
        val dub = file.getObject("audioTrack").getString("id")
        return Track(
            id = if (height > 0) itag else "$itag-${dub.orEmpty()}",
            url = url,
            mimeType = type.substringBefore(';'),
            codecs = codecs,
            bitrate = file.getInt("bitrate"),
            initRange = "${header.getString("start")}-${header.getString("end")}",
            indexRange = "${index.getString("start")}-${index.getString("end")}",
            width = width,
            height = height,
            fps = file.getInt("fps"),
            sampleRate = file.getString("audioSampleRate")?.toIntOrNull() ?: 48_000,
            channels = file.getInt("audioChannels", 2),
            original = dub == null || "acont=original" in URLDecoder.decode(url, "UTF-8"),
            evened = file.getBoolean("isDrc", false)
        )
    }

    /** A count as the Spanish pages shorten it, "29 M" or "751 k"; -1 if it is not one. */
    internal fun amount(text: String): Long {
        val (number, unit) = AMOUNT.find(text.replace('\u00a0', ' '))?.destructured ?: return -1
        if (unit.isEmpty()) return number.filter { it.isDigit() }.toLongOrNull() ?: -1
        val times = when (unit) {
            "M" -> 1_000_000
            "B" -> 1_000_000_000
            else -> 1_000
        }
        return number.replace(',', '.').toDoubleOrNull()?.let { (it * times).toLong() } ?: -1
    }

    /** When "hace 6 m" or "hace 2 años" was, seen from [now]; 0 if it says something else. */
    internal fun moment(text: String, now: Long = System.currentTimeMillis()): Long {
        val (number, unit) = SINCE.find(text.replace('\u00a0', ' '))?.destructured ?: return 0
        val seconds = when {
            unit.startsWith("a") -> 365 * 86_400L
            unit == "min" -> 60L
            unit.startsWith("m") -> 30 * 86_400L
            unit == "sem" -> 7 * 86_400L
            unit.startsWith("d") -> 86_400L
            unit == "h" -> 3_600L
            else -> 1L
        }
        return now - number.toLong() * seconds * 1000
    }

    private class Page(id: String, page: JsonObject?) {
        private val owner = AccountParser.first(page, "videoOwnerRenderer") as? JsonObject

        val avatar: String = owner?.getObject("thumbnail")?.getArray("thumbnails")
            ?.filterIsInstance<JsonObject>()?.lastOrNull()?.getString("url").orEmpty()

        val subscribers: Long = amount(owner?.getObject("subscriberCountText")?.getString("simpleText").orEmpty())

        val uploaded: String = (AccountParser.first(page, "videoPrimaryInfoRenderer") as? JsonObject)
            ?.getObject("relativeDateText")?.getString("simpleText").orEmpty()

        val uploadedAtMs: Long = moment(uploaded)

        val related: List<Video> = runCatching {
            val list = AccountParser.first(page, "secondaryResults")
            // The parsers do not know these shortened numbers: they are read here, from the same texts.
            val facts = HashMap<String, List<String>>()
            AccountParser.walk(list) { key, value ->
                if (key != "lockupViewModel") return@walk false
                // The first row is the channel; a last one may hold nothing but badges.
                val rows = AccountParser.first(value, "metadataRows") as? JsonArray
                facts[value.getString("contentId").orEmpty()] = rows.orEmpty()
                    .filterIsInstance<JsonObject>()
                    .drop(1)
                    .flatMap { it.getArray("metadataParts").filterIsInstance<JsonObject>() }
                    .mapNotNull { it.getObject("text").getString("content") }
                true
            }
            val timeAgo = requireNotNull(TimeAgoPatternsManager.getTimeAgoParserFor(Localization("es")))
            AccountParser(timeAgo).videos(list).filter { it.id != id }.map { video ->
                val said = facts[video.id] ?: return@map video
                val date = said.firstOrNull { it.startsWith("hace ") }.orEmpty()
                video.copy(
                    views = said.firstNotNullOfOrNull { amount(it).takeIf { count -> count >= 0 } } ?: -1,
                    uploaded = date,
                    uploadedAtMs = moment(date)
                )
            }
        }.getOrDefault(emptyList())
    }
}
