package com.wtube.app.data

import kotlin.math.roundToInt

/*
 * YouTube also serves each video as separate picture and sound files, in every size it has. Its HLS
 * playlists stop short of that: at 1080p, and at 720p for 60 frames a second.
 */

/** One of those files, described well enough to ask for it piece by piece. */
data class Track(
    val id: String,
    val url: String,
    val mimeType: String,
    val codecs: String,
    val bitrate: Int,
    /** Byte ranges, as "first-last", of the file's header and of its index of pieces. */
    val initRange: String,
    val indexRange: String,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val sampleRate: Int = 0,
    val channels: Int = 2,
    /** For sound: the video's own language rather than a dub. */
    val original: Boolean = true,
    /** For sound: a copy with its loud and quiet parts brought together. */
    val evened: Boolean = false
)

/** The files that can play one video in any of its sizes. */
data class Adaptive(val durationMs: Long, val video: List<Track>, val audio: Track)

/** The heights YouTube names its qualities after. */
private val SIZES = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)

/** YouTube's name for a picture size: a wide 4096x1744 film is still 2160p. */
fun qualityOf(width: Int, height: Int): Int {
    val side = maxOf(minOf(width, height), maxOf(width, height) * 9 / 16)
    return SIZES.lastOrNull { it <= side * 21 / 20 } ?: SIZES.first()
}

fun qualityLabel(width: Int, height: Int, fps: Float): String =
    "${qualityOf(width, height)}p" + if (fps > 30.5f) fps.roundToInt().toString() else ""

/** Codec families, the preferred first. H.264 goes last: every device plays it. */
private val FAMILIES = listOf(listOf("vp9", "vp09"), listOf("av01"), listOf("avc"))

/**
 * The video tracks of one codec, for the player to move between sizes: the codec that reaches highest
 * on this device's [hardware], and on equal terms the one listed first in [FAMILIES].
 */
fun ladder(video: List<Track>, hardware: (Track) -> Boolean): List<Track> {
    val families = FAMILIES
        .map { names -> video.filter { track -> names.any { track.codecs.startsWith(it) } } }
        .filter { it.isNotEmpty() }
    val reached = families.mapNotNull { family ->
        family.filter(hardware).maxOfOrNull { qualityOf(it.width, it.height) * 1000 + it.fps }?.let { family to it }
    }
    return reached.maxByOrNull { it.second }?.first ?: families.lastOrNull().orEmpty()
}

/** The original sound before any dub, untouched before evened out, then the richest. */
fun bestAudio(audio: List<Track>): Track? =
    audio.minWithOrNull(compareBy<Track>({ !it.original }, { it.evened }, { -it.bitrate }))

/** A DASH manifest that plays [video] and [audio] piece by piece. */
fun dashManifest(durationMs: Long, video: List<Track>, audio: Track): String {
    fun String.xml() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun representation(track: Track, attributes: String, inside: String = "") =
        "<Representation id=\"${track.id.xml()}\" codecs=\"${track.codecs.xml()}\" bandwidth=\"${track.bitrate}\"" +
            "$attributes>$inside<BaseURL>${track.url.xml()}</BaseURL>" +
            "<SegmentBase indexRange=\"${track.indexRange}\"><Initialization range=\"${track.initRange}\"/>" +
            "</SegmentBase></Representation>"

    fun set(mimeType: String, representations: String) =
        "<AdaptationSet mimeType=\"${mimeType.xml()}\" subsegmentAlignment=\"true\">$representations</AdaptationSet>"

    val pictures = video.groupBy { it.mimeType }.entries.joinToString("") { (mimeType, tracks) ->
        set(mimeType, tracks.joinToString("") {
            val rate = if (it.fps > 0) " frameRate=\"${it.fps}\"" else ""
            representation(it, " width=\"${it.width}\" height=\"${it.height}\"$rate")
        })
    }
    val sound = set(
        audio.mimeType,
        representation(
            audio,
            " audioSamplingRate=\"${audio.sampleRate}\"",
            "<AudioChannelConfiguration schemeIdUri=\"urn:mpeg:dash:23003:3:audio_channel_configuration:2011\"" +
                " value=\"${audio.channels}\"/>"
        )
    )
    val seconds = "${durationMs / 1000}.${(durationMs % 1000).toString().padStart(3, '0')}"
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
        "<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" profiles=\"urn:mpeg:dash:profile:isoff-on-demand:2011\"" +
        " type=\"static\" minBufferTime=\"PT1.5S\" mediaPresentationDuration=\"PT${seconds}S\">" +
        "<Period>$pictures$sound</Period></MPD>"
}
