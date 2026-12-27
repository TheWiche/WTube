package com.wtube.app

import com.wtube.app.data.Track
import com.wtube.app.data.bestAudio
import com.wtube.app.data.dashManifest
import com.wtube.app.data.ladder
import com.wtube.app.data.qualityLabel
import com.wtube.app.data.qualityOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveTest {
    private fun video(codecs: String, height: Int, fps: Int = 30, width: Int = height * 16 / 9) = Track(
        "$codecs-$height-$fps", "https://example.invalid/v", "video/webm", codecs, height * 1000, "0-99",
        "100-199", width, height, fps
    )

    private fun audio(id: String, bitrate: Int, original: Boolean = true, evened: Boolean = false) = Track(
        id, "https://example.invalid/a?x=1&y=2", "audio/webm", "opus", bitrate, "0-99", "100-199",
        sampleRate = 48_000, original = original, evened = evened
    )

    @Test
    fun qualitiesAreNamedAsYouTubeNamesThem() {
        val sizes = listOf(
            256 to 144, 426 to 240, 640 to 360, 854 to 480, 1280 to 720, 1920 to 1080, 2560 to 1440,
            3840 to 2160, 4096 to 1744, 1920 to 818, 1080 to 1920, 720 to 1280, 1440 to 1080
        )
        assertEquals(
            listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 2160, 1080, 1080, 720, 1080),
            sizes.map { (width, height) -> qualityOf(width, height) }
        )
        assertEquals("2160p60", qualityLabel(3840, 2160, 59.94f))
        assertEquals("1080p", qualityLabel(1920, 1080, 29.97f))
        assertEquals("720p50", qualityLabel(1280, 720, 50f))
    }

    @Test
    fun takesTheCodecThatReachesHighestInHardware() {
        val tracks = listOf(
            video("avc1.640028", 1080), video("vp9", 1080), video("vp9", 2160), video("av01.0.12M.08", 2160)
        )
        fun chosen(hardware: (Track) -> Boolean) = ladder(tracks, hardware).map { it.codecs }.toSet()

        // Both reach 4K: VP9 goes first.
        assertEquals(setOf("vp9"), chosen { true })
        // VP9 hardware stops at 1080p, AV1's reaches 4K.
        assertEquals(setOf("av01.0.12M.08"), chosen { it.height <= 1080 || it.codecs.startsWith("av01") })
        // Only H.264 in hardware.
        assertEquals(setOf("avc1.640028"), chosen { it.codecs.startsWith("avc") })
        // Nothing in hardware: H.264, the lightest to decode.
        assertEquals(setOf("avc1.640028"), chosen { false })
        // On equal height, the codec with 60 frames a second.
        val smooth = listOf(video("vp9", 1080), video("avc1.64002a", 1080, fps = 60))
        assertEquals("avc1.64002a", ladder(smooth) { true }.single().codecs)
        assertTrue(ladder(emptyList()) { true }.isEmpty())
    }

    @Test
    fun keepsTheVideosOwnLanguage() {
        val dub = audio("251-es", 200_000, original = false)
        val evened = audio("251-drc", 170_000, evened = true)
        val plain = audio("251", 160_000)
        val small = audio("250", 70_000)
        assertEquals("251", bestAudio(listOf(dub, small, evened, plain))?.id)
        assertEquals("251-drc", bestAudio(listOf(dub, evened))?.id)
        assertEquals("251-es", bestAudio(listOf(dub))?.id)
        assertEquals(null, bestAudio(emptyList()))
    }

    @Test
    fun manifestListsEverySizeWithItsIndex() {
        val manifest = dashManifest(
            3_725_040, listOf(video("vp9", 144), video("vp9", 2160, fps = 60)), audio("251", 160_000)
        )
        assertTrue(manifest, "mediaPresentationDuration=\"PT3725.040S\"" in manifest)
        assertTrue(manifest, "width=\"3840\" height=\"2160\" frameRate=\"60\"" in manifest)
        assertTrue(manifest, "<SegmentBase indexRange=\"100-199\"><Initialization range=\"0-99\"/>" in manifest)
        assertTrue(manifest, "https://example.invalid/a?x=1&amp;y=2" in manifest)
        assertEquals(2, Regex("<AdaptationSet ").findAll(manifest).count())
        assertEquals(3, Regex("<Representation ").findAll(manifest).count())
        // The whole must be well-formed XML.
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(manifest.byteInputStream())
    }
}
