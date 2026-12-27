package com.wtube.app

import com.wtube.app.data.YouTubeRepository
import com.wtube.app.data.qualityOf
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * YouTube sometimes serves a video's first minute and then answers 403 (NewPipe issue 13824).
 * This downloads well past that point, then waits and asks again. `WTUBE_LIVE_TESTS=1`.
 *
 * Addresses are tied to the IP that asked for them, so this fails behind a proxy or NAT pool that
 * leaves through several public addresses.
 */
class LivePlaybackTest {
    private fun status(url: String, range: String? = null): Pair<Int, ByteArray> {
        val connection = URL(url).openConnection() as HttpURLConnection
        range?.let { connection.setRequestProperty("Range", it) }
        val code = connection.responseCode
        val body = if (code < 400) connection.inputStream.readBytes() else ByteArray(0)
        connection.disconnect()
        return code to body
    }

    /** Segment addresses of an HLS media playlist, with the second at which each starts. */
    private fun segments(playlist: String): List<Pair<Double, String>> {
        var time = 0.0
        var duration = 0.0
        return buildList {
            for (line in playlist.lineSequence()) {
                if (line.startsWith("#EXTINF:")) duration = line.substringAfter(':').substringBefore(',').toDouble()
                if (line.startsWith("http")) {
                    add(time to line)
                    time += duration
                }
            }
        }
    }

    /** The files the player asks for piece by piece, in every size the video has. */
    @Test
    fun separateFilesReachTheHighestQuality() = runBlocking {
        assumeTrue(System.getenv("WTUBE_LIVE_TESTS") == "1")
        // Big Buck Bunny: 4K at 60 frames a second.
        val adaptive = YouTubeRepository().stream("aqz-KE-bpKQ").adaptive!!
        println("sizes: " + adaptive.video.map { "${qualityOf(it.width, it.height)}p${it.fps} ${it.codecs}" })
        val best = adaptive.video.filter { it.codecs.startsWith("vp") }
            .maxBy { qualityOf(it.width, it.height) * 1000 + it.fps }
        assertEquals(2160, qualityOf(best.width, best.height))

        // The index, then pieces far into the file, now and again after a while.
        fun pieces() = listOf(
            status(best.url, "bytes=${best.indexRange}").first,
            status(best.url, "bytes=60000000-60100000").first,
            status(adaptive.audio.url, "bytes=${adaptive.audio.indexRange}").first,
            status(adaptive.audio.url, "bytes=5000000-5100000").first
        )
        val now = pieces()
        Thread.sleep(100_000)
        val later = pieces()
        println("now $now, after 100s $later")
        assertEquals(List(8) { 206 }, now + later)
    }

    @Test
    fun hlsStaysAvailablePastTheFirstMinutes() = runBlocking {
        assumeTrue(System.getenv("WTUBE_LIVE_TESTS") == "1")
        val stream = YouTubeRepository().stream("aqz-KE-bpKQ")
        val master = status(stream.hlsUrl!!).second.decodeToString().lines()
        val videoList = master.zipWithNext().first { it.first.contains("RESOLUTION=640x360") && it.first.contains("avc1") }.second
        val audioList = master.first { it.startsWith("#EXT-X-MEDIA") && it.contains("TYPE=AUDIO") }
            .substringAfter("URI=\"").substringBefore('"')

        val results = mutableListOf<Int>()
        for ((name, list) in listOf("video" to videoList, "audio" to audioList)) {
            val all = segments(status(list).second.decodeToString())
            val wanted = all.filter { it.first < 180 } + all.filter { it.first > 420 }.take(3)
            val codes = wanted.map { it.first to status(it.second).first }
            println("$name segments=${codes.size} failed=${codes.filter { it.second >= 400 }.take(5)}")
            results += codes.map { it.second }
        }
        Thread.sleep(100_000)
        for (list in listOf(videoList, audioList)) {
            val late = segments(status(list).second.decodeToString()).first { it.first > 300 }
            val code = status(late.second).first
            println("after 100s: $code")
            results += code
        }
        stream.audioUrl?.let { println("progressive audio beyond 3 MB: ${status(it, "bytes=3000000-3001000").first}") }
        assertEquals(emptyList<Int>(), results.filter { it >= 400 })
    }
}
