package com.wtube.app.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import com.wtube.app.data.PlayableStream
import com.wtube.app.data.Track
import com.wtube.app.data.dashManifest
import com.wtube.app.data.ladder

/* How a video is handed to a player: shared by the main player and the one for Shorts. */

/**
 * The media item for [stream], or null if it has nothing this app can play. With [separate], its
 * separate picture and sound files are preferred, which reach every size the video has.
 */
internal fun mediaItem(stream: PlayableStream, separate: Boolean): MediaItem? {
    val video = stream.video
    val builder = MediaItem.Builder()
        .setMediaId(video.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(video.title)
                .setArtist(video.channel)
                .setArtworkUri(video.thumbnail.takeIf { it.isNotEmpty() }?.let(Uri::parse))
                .build()
        )
    val adaptive = stream.adaptive?.takeIf { separate }
    val sizes = adaptive?.let { ladder(it.video, ::decodesInHardware) }.orEmpty()
    return when {
        adaptive != null && sizes.isNotEmpty() -> {
            val manifest = dashManifest(adaptive.durationMs, sizes, adaptive.audio)
            builder.setUri(video.url).setMimeType(MimeTypes.APPLICATION_MPD).setTag(DashManifest(manifest)).build()
        }
        stream.hlsUrl != null ->
            builder.setUri(stream.hlsUrl).setMimeType(MimeTypes.APPLICATION_M3U8).build()
        stream.videoUrl != null && stream.audioUrl != null ->
            builder.setUri(stream.videoUrl).setTag(AudioSource(stream.audioUrl)).build()
        else -> null
    }
}

@OptIn(UnstableApi::class)
private fun decodesInHardware(track: Track): Boolean = runCatching {
    val mimeType = MimeTypes.getMediaMimeType(track.codecs) ?: return false
    MediaCodecUtil.getDecoderInfos(mimeType, false, false).any {
        it.hardwareAccelerated && it.isVideoSizeAndRateSupportedV21(track.width, track.height, track.fps.toDouble())
    }
}.getOrDefault(false)

private data class AudioSource(val url: String)

/** Marks an item whose DASH manifest was written here, from the video's separate files. */
internal data class DashManifest(val xml: String)

/**
 * Builds what each item needs: our own DASH manifest, or separate video and audio streams played
 * together, for videos with neither an index nor HLS.
 */
@OptIn(UnstableApi::class)
internal class SourceFactory private constructor(
    context: Context,
    private val default: DefaultMediaSourceFactory
) : MediaSource.Factory by default {
    constructor(context: Context) : this(context, DefaultMediaSourceFactory(context))

    private val dash = DashMediaSource.Factory(DefaultDataSource.Factory(context))

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val configuration = mediaItem.localConfiguration
        return when (val tag = configuration?.tag) {
            is DashManifest -> dash.createMediaSource(
                DashManifestParser().parse(configuration.uri, tag.xml.byteInputStream()),
                mediaItem
            )
            is AudioSource -> MergingMediaSource(
                default.createMediaSource(mediaItem),
                default.createMediaSource(MediaItem.fromUri(tag.url))
            )
            else -> default.createMediaSource(mediaItem)
        }
    }
}

/** What to tell the person when a video cannot be had. */
internal fun describe(error: Exception): String = when {
    error is java.io.IOException -> "Sin conexión. Revisa tu internet."
    error.javaClass.simpleName.contains("ReCaptcha") -> "YouTube pide un captcha. Prueba más tarde."
    error.javaClass.simpleName.contains("AgeRestricted") -> "Vídeo con restricción de edad: WTube no puede reproducirlo."
    // These two come after the second way of asking has been refused as well.
    error.javaClass.simpleName == "SignInConfirmNotBotException" ->
        "YouTube está bloqueando los vídeos en esta red por ahora. Prueba más tarde o cambia de Wi-Fi a datos."
    error.javaClass.simpleName == "ContentNotAvailableException" -> "YouTube no deja reproducir este vídeo aquí."
    else -> error.message ?: "No se pudo reproducir este vídeo"
}
