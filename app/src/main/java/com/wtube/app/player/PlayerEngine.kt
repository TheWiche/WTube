package com.wtube.app.player

import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaSession
import com.wtube.app.Settings
import com.wtube.app.account.Accounts
import com.wtube.app.data.Library
import com.wtube.app.data.PlayableStream
import com.wtube.app.data.Track
import com.wtube.app.data.Video
import com.wtube.app.data.YouTubeRepository
import com.wtube.app.data.account.WatchTracker
import com.wtube.app.data.dashManifest
import com.wtube.app.data.ladder
import com.wtube.app.data.qualityLabel
import com.wtube.app.data.qualityOf
import com.wtube.app.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NowPlaying(
    val video: Video,
    val stream: PlayableStream? = null,
    val error: String? = null,
    /** Its higher sizes exist but failed to play, so it plays without them. */
    val lowered: Boolean = false
) {
    val loading: Boolean get() = stream == null && error == null
}

data class PlaybackState(
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val ended: Boolean = false,
    val videoHeight: Int = 0
)

data class Quality(val label: String, val width: Int, val height: Int)

/**
 * The single player of the app. It owns the queue: the current video plus, once extracted, the
 * next one, which ExoPlayer starts buffering ahead of time.
 */
@OptIn(UnstableApi::class)
class PlayerEngine(
    context: Context,
    private val youtube: YouTubeRepository,
    private val library: Library,
    private val settings: Settings,
    private val accounts: Accounts
) {
    private val scope = MainScope()

    /** Read by the player's own thread. */
    @Volatile
    private var videoUnwatched = false
    private var unwatchedJob: Job? = null

    /** The quality asked for by hand, or [HIGHEST_LABEL]. Read by the player's own thread. */
    @Volatile
    private var wantedLabel: String? = null

    /** Highest quality the automatic choice may take. Read by the player's own thread. */
    @Volatile
    private var automaticLimit = Int.MAX_VALUE

    private val screenQuality = Util.getCurrentDisplayModeSize(context).let { qualityOf(it.x, it.y) }

    /** Videos whose separate files failed: they play from the HLS playlist, which stops at 1080p. */
    private val noSeparateFiles = HashSet<String>()

    val player: ExoPlayer = ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setTrackSelector(
            DefaultTrackSelector(
                context,
                VideoSelectionFactory({ videoUnwatched }, { wantedLabel }, { automaticLimit })
            )
        )
        .setMediaSourceFactory(SourceFactory(context, DefaultMediaSourceFactory(context)))
        .setLoadControl(DefaultLoadControl.Builder().setTargetBufferBytes(bufferBytes(context)).build())
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setSeekBackIncrementMs(SEEK_STEP_MS)
        .setSeekForwardIncrementMs(SEEK_STEP_MS)
        .build()

    val session: MediaSession = MediaSession.Builder(context, player)
        .setSessionActivity(
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        )
        .build()

    private val _now = MutableStateFlow<NowPlaying?>(null)
    val now = _now.asStateFlow()

    private val _upNext = MutableStateFlow<List<Video>>(emptyList())
    val upNext = _upNext.asStateFlow()

    /** Id of the video already queued in the player, ready to start without waiting. */
    private val _preloadedId = MutableStateFlow<String?>(null)
    val preloadedId = _preloadedId.asStateFlow()

    private val _state = MutableStateFlow(PlaybackState())
    val state = _state.asStateFlow()

    private val _qualities = MutableStateFlow<List<Quality>>(emptyList())
    val qualities = _qualities.asStateFlow()

    /** The quality chosen by hand for this video, or null for automatic. */
    private val _quality = MutableStateFlow<Quality?>(null)
    val quality = _quality.asStateFlow()

    private val _sleepAtMs = MutableStateFlow<Long?>(null)
    val sleepAtMs = _sleepAtMs.asStateFlow()

    private var loadJob: Job? = null
    private var nextJob: Job? = null
    private var sleepJob: Job? = null
    private val previous = ArrayDeque<Video>()
    private val played = HashSet<String>()
    private val queued = HashMap<String, PlayableStream>()
    private var retriedId: String? = null
    private var retriedAtMs = 0L

    private class Tracking(val videoId: String, val tracker: WatchTracker)

    private var accountJob: Job? = null
    private var tracking: Tracking? = null

    /** One at a time, so that reports reach YouTube in order. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val reporting = Dispatchers.IO.limitedParallelism(1)

    init {
        player.preloadConfiguration = ExoPlayer.PreloadConfiguration(PRELOAD_US)
        // Otherwise sizes above the screen's are never selected, not even by hand.
        player.trackSelectionParameters =
            player.trackSelectionParameters.buildUpon().clearViewportSizeConstraints().build()
        applyQuality()
        player.addListener(Listener())
        scope.launch {
            while (isActive) {
                delay(SAVE_EVERY_MS)
                if (player.isPlaying) saveProgress()
            }
        }
        scope.launch {
            accounts.current.map { it?.api }.distinctUntilChanged().drop(1).collect { onAccountChanged() }
        }
    }

    fun play(video: Video, rememberCurrent: Boolean = true) {
        val current = _now.value
        if (current?.video?.id == video.id && current.error == null) {
            player.play()
            return
        }
        saveProgress()
        if (rememberCurrent && current != null) previous.addLast(current.video)
        load(video, library.resumePosition(video.id))
    }

    private fun load(video: Video, startMs: Long) {
        loadJob?.cancel()
        nextJob?.cancel()
        endTracking()
        player.stop()
        player.clearMediaItems()
        queued.clear()
        played.add(video.id)
        _preloadedId.value = null
        _upNext.value = emptyList()
        resetQuality()
        _now.value = NowPlaying(video)
        player.playWhenReady = true
        loadJob = scope.launch {
            try {
                val stream = youtube.stream(video.id)
                val item = mediaItem(stream) ?: error("Este vídeo no tiene un formato compatible")
                queued[video.id] = stream
                _now.value = NowPlaying(merge(video, stream.video), stream, lowered = lowered(stream))
                player.setMediaItem(item, startMs)
                player.setPlaybackSpeed(if (stream.video.live) 1f else settings.speed)
                player.prepare()
                saveProgress(startMs)
                _upNext.value = candidates(stream)
                prepareNext()
                followAccount(video.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Cannot load ${video.id}", e)
                youtube.forget(video.id)
                _now.value = NowPlaying(video, error = describe(e))
            } catch (e: LinkageError) {
                Log.e(TAG, "Extractor cannot run on this device", e)
                _now.value = NowPlaying(video, error = "Este Android no puede ejecutar el extractor")
            }
        }
    }

    fun retry() {
        val current = _now.value ?: return
        youtube.forget(current.video.id)
        load(current.video, library.resumePosition(current.video.id))
    }

    fun next() {
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.play()
        } else {
            _upNext.value.firstOrNull()?.let { play(it) }
        }
    }

    val hasPrevious: Boolean get() = previous.isNotEmpty()

    /** Restarts the video, or goes back to the one before if it has only just started. */
    fun previous() {
        if (player.currentPosition > RESTART_AFTER_MS || previous.isEmpty()) {
            player.seekTo(0)
            player.play()
        } else {
            saveProgress()
            load(previous.removeLast(), 0)
        }
    }

    fun togglePlay() {
        when {
            player.playbackState == Player.STATE_ENDED -> {
                player.seekTo(0)
                player.play()
            }
            player.playWhenReady -> player.pause()
            else -> player.play()
        }
    }

    fun close() {
        saveProgress()
        endTracking()
        loadJob?.cancel()
        nextJob?.cancel()
        setSleepTimer(null)
        player.stop()
        player.clearMediaItems()
        previous.clear()
        queued.clear()
        _now.value = null
        _upNext.value = emptyList()
        _preloadedId.value = null
    }

    fun setSpeed(speed: Float) {
        settings.speed = speed
        player.setPlaybackSpeed(speed)
    }

    fun setAutoplay(enabled: Boolean) {
        settings.autoplay = enabled
        if (enabled) {
            prepareNext()
        } else if (player.mediaItemCount > player.currentMediaItemIndex + 1) {
            player.removeMediaItems(player.currentMediaItemIndex + 1, player.mediaItemCount)
            _preloadedId.value = null
        }
    }

    /** Pauses after [minutes], or cancels the timer when null. */
    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        _sleepAtMs.value = minutes?.let { System.currentTimeMillis() + it * 60_000L }
        if (minutes == null) return
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            player.pause()
            _sleepAtMs.value = null
        }
    }

    /**
     * Called as the app leaves and returns to the screen. After a while out of sight the video
     * drops to its smallest size to save data. The sound is never touched.
     */
    fun setOnScreen(onScreen: Boolean) {
        unwatchedJob?.cancel()
        if (onScreen) {
            videoUnwatched = false
        } else {
            unwatchedJob = scope.launch {
                delay(UNWATCHED_AFTER_MS)
                videoUnwatched = true
            }
        }
    }

    fun selectQuality(quality: Quality?) {
        _quality.value = quality
        applyQuality()
    }

    private fun resetQuality() {
        _quality.value = null
        _qualities.value = emptyList()
        applyQuality()
    }

    /** Hands the current choice to the track selection, which reads it for every piece it loads. */
    private fun applyQuality() {
        val setting = settings.maxQuality
        wantedLabel = _quality.value?.label ?: HIGHEST_LABEL.takeIf { setting == Settings.HIGHEST_QUALITY }
        automaticLimit = if (setting > 0) minOf(setting, screenQuality) else screenQuality
    }

    fun onMaxQualityChanged() = applyQuality()

    private fun candidates(stream: PlayableStream): List<Video> =
        stream.related.filterNot { it.id in played }

    /**
     * Signing in or out in the middle of a video: the previous account is not used again, and the
     * videos it suggested go.
     */
    private fun onAccountChanged() {
        accountJob?.cancel()
        tracking = null
        val current = _now.value ?: return
        if (player.mediaItemCount > player.currentMediaItemIndex + 1) {
            player.removeMediaItems(player.currentMediaItemIndex + 1, player.mediaItemCount)
        }
        _preloadedId.value = null
        // A video that failed, or is still loading, has nothing of its own to offer.
        _upNext.value = current.stream?.let(::candidates).orEmpty()
        if (current.stream == null) return
        prepareNext()
        followAccount(current.video.id)
    }

    /**
     * With an account: offers the related videos YouTube would offer that account, learns whether
     * this one is liked, and keeps its place in the account's history.
     */
    private fun followAccount(id: String) {
        accountJob?.cancel()
        tracking = null
        if (accounts.current.value == null) return
        accountJob = scope.launch {
            launch {
                val since = accounts.mark()
                val info = quietly { accounts.use { it.watch(id) } } ?: return@launch
                accounts.noteWatch(id, info, since)
                if (_now.value?.video?.id == id) applyRelated(info.related)
            }
            if (!settings.syncHistory) return@launch
            val tracker = quietly { accounts.use { it.tracker(id) } } ?: return@launch
            if (_now.value?.video?.id != id) return@launch
            val start = player.currentPosition / 1000.0
            quietly { withContext(reporting) { tracker.started(start) } } ?: return@launch
            // A live stream has no position worth keeping: being in the history is enough.
            if (_now.value?.video?.live != false) return@launch
            tracking = Tracking(id, tracker)
            while (isActive) {
                delay(REPORT_EVERY_MS)
                if (player.isPlaying) report()
            }
        }
    }

    private fun applyRelated(related: List<Video>) {
        val fresh = related.filterNot { it.id in played }
        if (fresh.isEmpty()) return
        // The one already queued stays first: it starts without waiting.
        val queuedNext = _preloadedId.value
        val kept = _upNext.value.firstOrNull { it.id == queuedNext }
        _upNext.value = listOfNotNull(kept) + fresh.filterNot { it.id == queuedNext }
        if (queuedNext == null) prepareNext()
    }

    /** Sends the tracked video's position; [positionMs] when the player has already moved on. */
    private fun report(positionMs: Long? = null) {
        val current = tracking ?: return
        if (!settings.syncHistory) return
        val position = positionMs ?: player.currentPosition.takeIf { player.currentMediaItem?.mediaId == current.videoId } ?: return
        val playing = player.isPlaying
        scope.launch(reporting) {
            runCatching { current.tracker.progress(position / 1000.0, playing) }
                .onFailure { Log.w(TAG, "Cannot report progress", it) }
        }
    }

    /** Keeps the parts jumped over out of the watched time. */
    private fun reportSeek(fromMs: Long, toMs: Long) {
        val current = tracking ?: return
        if (!settings.syncHistory) return
        val playing = player.isPlaying
        scope.launch(reporting) {
            runCatching { current.tracker.seeked(fromMs / 1000.0, toMs / 1000.0, playing) }
                .onFailure { Log.w(TAG, "Cannot report progress", it) }
        }
    }

    private fun endTracking(positionMs: Long? = null) {
        report(positionMs)
        tracking = null
        accountJob?.cancel()
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Account request failed", e)
        null
    }

    /** Extracts the next video early and queues it, skipping any that cannot be played. */
    private fun prepareNext() {
        nextJob?.cancel()
        nextJob = scope.launch {
            // Let the current video start first: it needs the bandwidth.
            delay(PREPARE_NEXT_AFTER_MS)
            var attempts = 0
            while (attempts++ < 3) {
                val candidate = _upNext.value.firstOrNull() ?: return@launch
                try {
                    val stream = youtube.stream(candidate.id)
                    val item = mediaItem(stream)
                    if (item != null) {
                        if (settings.autoplay && player.mediaItemCount == player.currentMediaItemIndex + 1) {
                            queued[candidate.id] = stream
                            player.addMediaItem(item)
                            _preloadedId.value = candidate.id
                        }
                        return@launch
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Cannot preload ${candidate.id}", e)
                }
                _upNext.update { list -> list.filterNot { it.id == candidate.id } }
            }
        }
    }

    private fun mediaItem(stream: PlayableStream): MediaItem? {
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
        val adaptive = stream.adaptive?.takeUnless { lowered(stream) }
        val sizes = adaptive?.let { ladder(it.video, ::decodesInHardware) }.orEmpty()
        return when {
            adaptive != null && sizes.isNotEmpty() -> {
                val manifest = dashManifest(adaptive.durationMs, sizes, adaptive.audio)
                builder.setUri(video.url).setMimeType(MimeTypes.APPLICATION_MPD).setTag(Manifest(manifest)).build()
            }
            stream.hlsUrl != null ->
                builder.setUri(stream.hlsUrl).setMimeType(MimeTypes.APPLICATION_M3U8).build()
            stream.videoUrl != null && stream.audioUrl != null ->
                builder.setUri(stream.videoUrl).setTag(AudioSource(stream.audioUrl)).build()
            else -> null
        }
    }

    /**
     * Whether this video's separate files are left alone: they failed for it, or for so many videos
     * that something is wrong with all of them.
     */
    private fun lowered(stream: PlayableStream): Boolean =
        stream.adaptive != null && (stream.video.id in noSeparateFiles || noSeparateFiles.size >= MAX_FAILED_VIDEOS)

    private fun decodesInHardware(track: Track): Boolean = runCatching {
        val mimeType = MimeTypes.getMediaMimeType(track.codecs) ?: return false
        MediaCodecUtil.getDecoderInfos(mimeType, false, false).any {
            it.hardwareAccelerated && it.isVideoSizeAndRateSupportedV21(track.width, track.height, track.fps.toDouble())
        }
    }.getOrDefault(false)

    /** Keeps what the list already knew when the extraction does not report it. */
    private fun merge(listed: Video, extracted: Video) = extracted.copy(
        thumbnail = extracted.thumbnail.ifEmpty { listed.thumbnail },
        uploaded = extracted.uploaded.ifEmpty { listed.uploaded },
        uploadedAtMs = extracted.uploadedAtMs.takeIf { it > 0 } ?: listed.uploadedAtMs
    )

    private fun saveProgress(position: Long = player.currentPosition) {
        val current = _now.value ?: return
        if (current.stream == null) return
        library.recordWatch(current.video, if (current.video.live) 0 else position)
    }

    private fun describe(error: Exception): String = when {
        error is java.io.IOException -> "Sin conexión. Revisa tu internet."
        error.javaClass.simpleName.contains("ReCaptcha") -> "YouTube pide un captcha. Prueba más tarde."
        error.javaClass.simpleName.contains("AgeRestricted") -> "Vídeo con restricción de edad: WTube no puede reproducirlo."
        // The extractor's client gets nothing for some public videos, "made for kids" ones among them.
        error.javaClass.simpleName == "ContentNotAvailableException" ->
            "YouTube no deja reproducir este vídeo aquí (pasa con algunos vídeos para niños)."
        else -> error.message ?: "No se pudo reproducir este vídeo"
    }

    private inner class Listener : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            _state.value = PlaybackState(
                playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
                buffering = player.playbackState == Player.STATE_BUFFERING,
                ended = player.playbackState == Player.STATE_ENDED,
                videoHeight = qualityShown(player.videoSize)
            )
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            val old = oldPosition.mediaItem?.mediaId ?: return
            val new = newPosition.mediaItem?.mediaId ?: return
            if (old == new && reason == Player.DISCONTINUITY_REASON_SEEK && old == tracking?.videoId) {
                reportSeek(oldPosition.positionMs, newPosition.positionMs)
            }
            val current = _now.value ?: return
            if (old != new && current.video.id == old) {
                library.recordWatch(current.video, oldPosition.positionMs)
                previous.addLast(current.video)
                endTracking(oldPosition.positionMs)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.mediaId ?: return
            if (id == _now.value?.video?.id) return
            val stream = queued[id] ?: return
            played.add(id)
            resetQuality()
            _preloadedId.value = null
            _now.value = NowPlaying(stream.video, stream, lowered = lowered(stream))
            _upNext.value = candidates(stream)
            saveProgress(0)
            followAccount(id)
            // Posted: the playlist must not change in the middle of the player's own callback.
            scope.launch {
                if (player.currentMediaItemIndex > 0) player.removeMediaItems(0, player.currentMediaItemIndex)
                prepareNext()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) report()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) report()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _state.update { it.copy(videoHeight = qualityShown(videoSize)) }
        }

        private fun qualityShown(size: VideoSize) =
            if (size.width > 0 && size.height > 0) qualityOf(size.width, size.height) else 0

        override fun onTracksChanged(tracks: Tracks) {
            val found = tracks.groups
                .filter { it.type == C.TRACK_TYPE_VIDEO }
                .flatMap { group ->
                    // The ones the player can move between, which is what the menu offers.
                    (0 until group.length)
                        .filter { group.isTrackSelected(it) }
                        .map { group.getTrackFormat(it) }
                }
                .filter { it.width > 0 && it.height > 0 }
                .sortedByDescending { qualityOf(it.width, it.height) * 1000 + it.frameRate.toInt() }
                .map(::quality)
                .distinctBy { it.label }
            if (found.isNotEmpty()) _qualities.value = found
        }

        private fun quality(format: Format) =
            Quality(qualityLabel(format.width, format.height, format.frameRate), format.width, format.height)

        override fun onPlayerError(error: PlaybackException) {
            val current = _now.value ?: return
            Log.w(TAG, "Playback failed for ${current.video.id}", error)
            val position = player.currentPosition
            youtube.forget(current.video.id)
            val separate = player.currentMediaItem?.localConfiguration?.tag is Manifest
            if (separate && error.errorCode !in NO_CONNECTION) {
                noSeparateFiles.add(current.video.id)
                load(current.video, position)
                return
            }
            // YouTube can stop accepting addresses mid-video (NewPipe issue 13824), and they also
            // expire. New ones usually work, so keep asking as long as playback keeps advancing.
            if (retriedId != current.video.id || position > retriedAtMs + RETRY_PROGRESS_MS) {
                retriedId = current.video.id
                retriedAtMs = position
                load(current.video, position)
            } else {
                _now.value = NowPlaying(current.video, error = "Error de reproducción (${error.errorCodeName})")
            }
        }
    }

    private data class AudioSource(val url: String)

    private data class Manifest(val xml: String)

    /**
     * Builds what each item needs: our own DASH manifest, or separate video and audio streams played
     * together, for videos with neither an index nor HLS.
     */
    private class SourceFactory(context: Context, private val default: DefaultMediaSourceFactory) :
        MediaSource.Factory by default {
        private val dash = DashMediaSource.Factory(DefaultDataSource.Factory(context))

        override fun createMediaSource(mediaItem: MediaItem): MediaSource {
            val configuration = mediaItem.localConfiguration
            return when (val tag = configuration?.tag) {
                is Manifest -> dash.createMediaSource(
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

    /** A third of the app's memory at most: 4K fills the player's usual buffer with 130 MB. */
    private fun bufferBytes(context: Context): Int {
        val third = context.getSystemService(ActivityManager::class.java).memoryClass / 3 * 1024 * 1024
        return minOf(third, DefaultLoadControl.DEFAULT_VIDEO_BUFFER_SIZE + DefaultLoadControl.DEFAULT_AUDIO_BUFFER_SIZE)
    }

    private companion object {
        const val TAG = "WTubePlayer"
        const val SEEK_STEP_MS = 10_000L
        const val PRELOAD_US = 10_000_000L
        const val PREPARE_NEXT_AFTER_MS = 2_000L
        const val SAVE_EVERY_MS = 5_000L
        const val RESTART_AFTER_MS = 5_000L
        const val RETRY_PROGRESS_MS = 10_000L
        const val UNWATCHED_AFTER_MS = 20_000L
        const val REPORT_EVERY_MS = 30_000L
        const val MAX_FAILED_VIDEOS = 3
        val NO_CONNECTION = setOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        )
    }
}
