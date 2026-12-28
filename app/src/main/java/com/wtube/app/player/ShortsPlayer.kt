package com.wtube.app.player

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.wtube.app.data.PlayableStream
import com.wtube.app.data.YouTubeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Plays the Shorts feed: the one on screen and, ready behind it, the ones next to it. A few players
 * are reused as the feed moves, so that swiping starts the next one at once. Used from the main
 * thread, and only while the feed is on screen: [release] gives the decoders back.
 */
@Stable
@OptIn(UnstableApi::class)
class ShortsPlayer(
    private val context: Context,
    private val youtube: YouTubeRepository,
    /** How many videos are kept ready, the one on screen included. */
    private val size: Int,
    private val scope: CoroutineScope,
    /** Told when a Short is left behind, with how much of it was watched. */
    private val onLeft: (id: String, watchedMs: Long) -> Unit
) {
    /** One player and what it holds. */
    @Stable
    class Slot(val player: ExoPlayer) {
        var videoId by mutableStateOf<String?>(null)
            internal set
        var stream by mutableStateOf<PlayableStream?>(null)
            internal set
        var error by mutableStateOf<String?>(null)
            internal set
        /** A picture of the video is on its surface. */
        var rendered by mutableStateOf(false)
            internal set
        var videoSize by mutableStateOf(VideoSize.UNKNOWN)
            internal set
        var buffering by mutableStateOf(false)
            internal set
        internal var job: Job? = null
        internal var triedPlain = false
        /** It played to the end at least once. */
        internal var completed = false
    }

    private val slots = mutableStateListOf<Slot>()
    private var current: String? = null
    private var visible = true

    /** The person paused the video on screen. */
    var paused by mutableStateOf(false)
        private set

    fun slot(id: String): Slot? = slots.firstOrNull { it.videoId == id }

    /** Plays [id], keeping [neighbours] ready, the likeliest next first. */
    fun show(id: String, neighbours: List<String>) {
        val wanted = (listOf(id) + neighbours).distinct().take(size)
        if (current != id) {
            reportLeft()
            current = id
            paused = false
        }
        wanted.forEach { want -> if (slot(want) == null) load(freeSlot(wanted), want) }
        apply()
    }

    /** No Short is on screen: nothing sounds. */
    fun leave() {
        reportLeft()
        current = null
        apply()
    }

    private fun reportLeft() {
        val id = current ?: return
        val slot = slot(id) ?: return
        val player = slot.player
        val watched = if (slot.completed) player.duration else player.currentPosition
        slot.completed = false
        if (watched > 0) onLeft(id, watched)
    }

    fun toggle() {
        val slot = current?.let(::slot) ?: return
        if (slot.error != null) return retry()
        paused = !paused
        apply()
    }

    fun pause() {
        paused = true
        apply()
    }

    fun resume() {
        paused = false
        apply()
    }

    fun retry() {
        val slot = current?.let(::slot) ?: return
        val id = slot.videoId ?: return
        youtube.forget(id)
        load(slot, id)
        apply()
    }

    /** Off screen, for instance with the app in the background, nothing sounds. */
    fun setVisible(value: Boolean) {
        visible = value
        apply()
    }

    fun release() {
        reportLeft()
        slots.forEach {
            it.job?.cancel()
            it.player.release()
        }
        slots.clear()
        current = null
    }

    private fun apply() {
        slots.forEach { slot ->
            val onScreen = slot.videoId == current
            slot.player.playWhenReady = onScreen && visible && !paused
            // Each one starts from the beginning when its turn comes.
            if (!onScreen && slot.player.currentPosition > 0) slot.player.seekTo(0)
        }
    }

    private fun freeSlot(wanted: List<String>): Slot =
        slots.firstOrNull { it.videoId !in wanted }
            ?: newSlot().also { slots.add(it) }

    private fun newSlot(): Slot {
        val player = ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setTrackSelector(DefaultTrackSelector(context).apply {
                // Shorts are made for phones: more than 1080p would only fill memory.
                setParameters(buildUponParameters().setMaxVideoSize(1920, 1920))
            })
            .setMediaSourceFactory(SourceFactory(context))
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(MIN_BUFFER_MS, MAX_BUFFER_MS, START_BUFFER_MS, REBUFFER_MS)
                    // What was played stays in memory, so that looping asks for nothing again.
                    .setBackBuffer(BACK_BUFFER_MS, true)
                    .build()
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val slot = Slot(player)
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                slot.buffering = playbackState == Player.STATE_BUFFERING
                // A Short repeats until the next swipe. Seeking, not repeat mode, uses what is in memory.
                if (playbackState == Player.STATE_ENDED) {
                    slot.completed = true
                    player.seekTo(0)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // A call, or headphones pulled out: it stays paused until the person says otherwise.
                val stopped = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
                if (!playWhenReady && stopped && slot.videoId == current) paused = true
            }

            override fun onRenderedFirstFrame() {
                slot.rendered = true
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                slot.videoSize = videoSize
            }

            override fun onPlayerError(error: PlaybackException) {
                val id = slot.videoId ?: return
                Log.w(TAG, "Playback failed for $id", error)
                youtube.forget(id)
                // The separate files can fail on their own: the playlist usually still works.
                if (!slot.triedPlain) {
                    load(slot, id, separate = false)
                    apply()
                } else {
                    slot.error = "No se pudo reproducir este Short"
                }
            }
        })
        return slot
    }

    private fun load(slot: Slot, id: String, separate: Boolean = true) {
        slot.job?.cancel()
        slot.player.stop()
        slot.player.clearMediaItems()
        slot.videoId = id
        slot.stream = null
        slot.error = null
        slot.rendered = false
        slot.videoSize = VideoSize.UNKNOWN
        slot.buffering = true
        slot.triedPlain = !separate
        slot.completed = false
        slot.job = scope.launch {
            try {
                val stream = youtube.stream(id)
                val item = mediaItem(stream, separate) ?: error("Este vídeo no tiene un formato compatible")
                slot.stream = stream
                slot.player.setMediaItem(item)
                slot.player.prepare()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot load $id", e)
                youtube.forget(id)
                slot.error = describe(e)
                slot.buffering = false
            } catch (e: LinkageError) {
                Log.e(TAG, "Extractor cannot run on this device", e)
                slot.error = "Este Android no puede ejecutar el extractor"
                slot.buffering = false
            }
        }
    }

    private companion object {
        const val TAG = "WTubeShorts"
        const val MIN_BUFFER_MS = 5_000
        const val MAX_BUFFER_MS = 20_000
        const val START_BUFFER_MS = 500
        const val REBUFFER_MS = 1_500
        const val BACK_BUFFER_MS = 60_000
    }
}
