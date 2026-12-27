package com.wtube.app.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.chunk.MediaChunk
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.upstream.BandwidthMeter
import com.google.common.collect.ImmutableList
import com.wtube.app.data.qualityLabel
import com.wtube.app.data.qualityOf

/** The choice of [VideoSelectionFactory]'s wanted label that means the video's best. */
internal const val HIGHEST_LABEL = "max"

/**
 * Picks the video's size: the automatic one, up to [limit]; the one named by [wanted]; or a small one
 * while [quiet] says nobody is watching.
 *
 * The set of selected tracks never changes. Changing it, or turning the video off, makes HLS throw
 * away the audio already buffered, which is heard as a cut when coming back to the app.
 */
@OptIn(UnstableApi::class)
internal class VideoSelectionFactory(
    private val quiet: () -> Boolean,
    private val wanted: () -> String?,
    private val limit: () -> Int
) : AdaptiveTrackSelection.Factory(
    BUFFER_TO_SWITCH_UP_MS,
    AdaptiveTrackSelection.DEFAULT_MAX_DURATION_FOR_QUALITY_DECREASE_MS,
    KEPT_ON_SWITCH_UP_MS,
    AdaptiveTrackSelection.DEFAULT_BANDWIDTH_FRACTION
) {
    override fun createAdaptiveTrackSelection(
        group: TrackGroup,
        tracks: IntArray,
        type: Int,
        bandwidthMeter: BandwidthMeter,
        adaptationCheckpoints: ImmutableList<AdaptiveTrackSelection.AdaptationCheckpoint>
    ): AdaptiveTrackSelection =
        Selection(group, tracks, type, bandwidthMeter, adaptationCheckpoints, quiet, wanted, limit)

    private class Selection(
        group: TrackGroup,
        tracks: IntArray,
        type: Int,
        bandwidthMeter: BandwidthMeter,
        adaptationCheckpoints: ImmutableList<AdaptiveTrackSelection.AdaptationCheckpoint>,
        private val quiet: () -> Boolean,
        private val wanted: () -> String?,
        private val limit: () -> Int
    ) : AdaptiveTrackSelection(
        group,
        tracks,
        type,
        bandwidthMeter,
        BUFFER_TO_SWITCH_UP_MS.toLong(),
        AdaptiveTrackSelection.DEFAULT_MAX_DURATION_FOR_QUALITY_DECREASE_MS.toLong(),
        KEPT_ON_SWITCH_UP_MS.toLong(),
        AdaptiveTrackSelection.DEFAULT_MAX_WIDTH_TO_DISCARD,
        AdaptiveTrackSelection.DEFAULT_MAX_HEIGHT_TO_DISCARD,
        AdaptiveTrackSelection.DEFAULT_BANDWIDTH_FRACTION,
        AdaptiveTrackSelection.DEFAULT_BUFFERED_FRACTION_TO_LIVE_EDGE_FOR_QUALITY_INCREASE,
        adaptationCheckpoints,
        Clock.DEFAULT
    ) {
        private val isVideo = group.type == C.TRACK_TYPE_VIDEO
        private val small: Boolean get() = isVideo && quiet()

        // Tracks are ordered by falling bitrate: the first small one is the best of the small ones.
        override fun getSelectedIndex(): Int =
            if (small) (0 until length).firstOrNull { getFormat(it).isSmall() } ?: (length - 1)
            else chosen() ?: super.getSelectedIndex()

        /** The track asked for by hand, unless this video lacks it or its address just failed. */
        private fun chosen(): Int? {
            val label = wanted()?.takeIf { isVideo } ?: return null
            val index = if (label == HIGHEST_LABEL) 0 else (0 until length).firstOrNull { getFormat(it).label() == label }
            return index?.takeUnless { isTrackExcluded(it, SystemClock.elapsedRealtime()) }
        }

        // Without this the buffer check would drop the small segments to fetch large ones again.
        override fun canSelectFormat(format: Format, trackBitrate: Int, effectiveBitrate: Long): Boolean =
            (!small || format.isSmall()) && (!isVideo || qualityOf(format.width, format.height) <= limit()) &&
                super.canSelectFormat(format, trackBitrate, effectiveBitrate)

        /** After a choice by hand, what is buffered at another size is dropped, so it shows at once. */
        override fun evaluateQueueSize(playbackPositionUs: Long, queue: List<MediaChunk>): Int {
            val index = chosen()?.takeUnless { small }
                ?: return super.evaluateQueueSize(playbackPositionUs, queue)
            val label = getFormat(index).label()
            val first = queue.indexOfFirst {
                it.startTimeUs - playbackPositionUs >= KEPT_ON_CHOICE_US && it.trackFormat.label() != label
            }
            return if (first < 0) queue.size else first
        }

        private fun Format.isSmall() = minOf(width, height) <= UNWATCHED_SIDE_PX

        private fun Format.label() = qualityLabel(width, height, frameRate)
    }

    private companion object {
        const val UNWATCHED_SIDE_PX = 240

        /**
         * Lower than the defaults, so the picture sharpens soon after coming back. What is kept must
         * exceed what a switch needs by more than a segment: without independent segments the player
         * discounts one, and it would download the small ones again and again.
         */
        const val BUFFER_TO_SWITCH_UP_MS = 4_000
        const val KEPT_ON_SWITCH_UP_MS = 14_000

        /** Enough to play while the newly chosen size arrives. */
        const val KEPT_ON_CHOICE_US = 4_000_000L
    }
}
