package com.wtube.app

import com.grack.nanojson.JsonParser
import com.wtube.app.data.BackupPlayer
import com.wtube.app.data.YouTubeRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The second way of getting a video, for the ones refused to the first. */
class BackupTest {
    private fun json(text: String) = JsonParser.`object`().from(text.replace('\'', '"'))

    private val answer = """{
        'playabilityStatus': {'status': 'OK'},
        'videoDetails': {'videoId': 'abcdefghijk', 'title': 'Canción', 'author': 'Canal', 'channelId': 'UC123',
            'lengthSeconds': '136', 'viewCount': '1200', 'shortDescription': 'Uno <dos>\nTres & cuatro',
            'thumbnail': {'thumbnails': [{'url': 'small', 'width': 120}, {'url': 'large', 'width': 640}]}},
        'streamingData': {'hlsManifestUrl': 'https://example.com/hls', 'adaptiveFormats': [
            {'itag': 137, 'url': 'https://example.com/v', 'mimeType': 'video/mp4; codecs=\"avc1.640028\"',
             'bitrate': 4000, 'width': 1920, 'height': 1080, 'fps': 30,
             'initRange': {'start': '0', 'end': '740'}, 'indexRange': {'start': '741', 'end': '1096'}},
            {'itag': 140, 'url': 'https://example.com/a?xtags=acont%3Ddubbed', 'mimeType': 'audio/mp4; codecs=\"mp4a.40.2\"',
             'bitrate': 130000, 'audioSampleRate': '44100', 'audioChannels': 2,
             'audioTrack': {'id': 'en.4'},
             'initRange': {'start': '0', 'end': '631'}, 'indexRange': {'start': '632', 'end': '900'}},
            {'itag': 140, 'url': 'https://example.com/o?xtags=acont%3Doriginal', 'mimeType': 'audio/mp4; codecs=\"mp4a.40.2\"',
             'bitrate': 130000, 'audioSampleRate': '44100', 'audioChannels': 2,
             'audioTrack': {'id': 'es.3'},
             'initRange': {'start': '0', 'end': '631'}, 'indexRange': {'start': '632', 'end': '900'}}
        ]}
    }"""

    @Test
    fun readsThePlayerAnswer() {
        val stream = BackupPlayer.parse("abcdefghijk", json(answer), null)
        assertNotNull(stream)
        stream!!
        assertEquals("Canción", stream.video.title)
        assertEquals("https://www.youtube.com/channel/UC123", stream.video.channelUrl)
        assertEquals("large", stream.video.thumbnail)
        assertEquals(136, stream.video.durationSec)
        assertEquals(1200, stream.video.views)
        assertEquals("Uno &lt;dos><br>Tres &amp; cuatro", stream.description)
        assertEquals("https://example.com/hls", stream.hlsUrl)
        assertEquals(136_000, stream.adaptive!!.durationMs)
        assertEquals(listOf("137"), stream.adaptive!!.video.map { it.id })
        // The video's own language before the dub.
        assertEquals("140-es.3", stream.adaptive!!.audio.id)
        assertEquals("741-1096", stream.adaptive!!.video.single().indexRange)
    }

    @Test
    fun readsTheShortenedSpanishNumbers() {
        assertEquals(29_000_000, BackupPlayer.amount("29\u00a0M"))
        assertEquals(2_400_000, BackupPlayer.amount("2.4 M"))
        assertEquals(751_000, BackupPlayer.amount("751 k"))
        assertEquals(1234, BackupPlayer.amount("1.234 vistas"))
        assertEquals(-1, BackupPlayer.amount("Sin vistas"))
        val now = 1_000_000_000_000L
        val day = 86_400_000L
        assertEquals(now - 180 * day, BackupPlayer.moment("hace 6 m", now))
        assertEquals(now - 730 * day, BackupPlayer.moment("hace 2 a", now))
        assertEquals(now - 10 * 365 * day, BackupPlayer.moment("hace 10 años", now))
        assertEquals(now - 14 * day, BackupPlayer.moment("hace 2 sem.", now))
        assertEquals(now - 5 * day, BackupPlayer.moment("hace 5 días", now))
        assertEquals(now - 3 * 60_000, BackupPlayer.moment("hace 3 min", now))
        assertEquals(now - 9 * 3_600_000, BackupPlayer.moment("Emitido hace 9 h", now))
        assertEquals(0, BackupPlayer.moment("17 jun 2016", now))
    }

    @Test
    fun givesUpOnARefusalOrAnotherVideo() {
        assertNull(BackupPlayer.parse("abcdefghijk", json("{'playabilityStatus': {'status': 'LOGIN_REQUIRED'}}"), null))
        assertNull(BackupPlayer.parse("zzzzzzzzzzz", json(answer), null))
    }

    /** Talks to the real YouTube. Runs only with `WTUBE_LIVE_TESTS=1`. */
    @Test
    fun getsAVideoMadeForKids() = runBlocking {
        assumeTrue(System.getenv("WTUBE_LIVE_TESTS") == "1")
        val youtube = YouTubeRepository()
        // "Baby Shark Dance": refused to the extractor's client.
        val stream = youtube.stream("XqZsoesa55w")
        val video = stream.video
        println("title=${video.title} channel=${video.channel} avatar=${video.channelAvatar.isNotEmpty()}")
        println("views=${video.views} uploaded=${video.uploaded} ago=${video.uploadedAtMs > 0}")
        println("hls=${stream.hlsUrl != null} sizes=${stream.adaptive?.video?.map { it.height }?.distinct()}")
        println("related=${stream.related.size} dated=${stream.related.count { it.uploadedAtMs > 0 }} subs=${stream.subscribers}")
        stream.related.take(3).forEach { println("  ${it.title} | ${it.channel} | ${it.views} | ${it.uploaded} | ${it.durationSec}") }
        assertNotNull(stream.adaptive)
        assertTrue(stream.related.isNotEmpty())
        val first = java.net.URL(stream.adaptive!!.video.first().url).openConnection() as java.net.HttpURLConnection
        first.setRequestProperty("Range", "bytes=0-999")
        assertEquals(206, first.responseCode)
    }
}
