package com.wtube.app

import com.wtube.app.data.YouTubeRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Talks to the real YouTube. Runs only with `WTUBE_LIVE_TESTS=1`. */
class LiveTest {
    @Test
    fun everyScreenGetsData() = runBlocking {
        assumeTrue(System.getenv("WTUBE_LIVE_TESTS") == "1")
        val youtube = YouTubeRepository()

        val search = youtube.search("Blender Foundation")
        println("search videos=${search.videos.size} channels=${search.channels.size} more=${search.next != null}")
        assertTrue(search.videos.isNotEmpty())
        search.next?.let { println("search page 2 videos=${youtube.searchMore("Blender Foundation", it).videos.size}") }

        println("suggestions=${youtube.suggestions("blen").take(3)}")

        val start = System.currentTimeMillis()
        val stream = youtube.stream("aqz-KE-bpKQ")
        println("stream ${System.currentTimeMillis() - start}ms hls=${stream.hlsUrl != null} fallback=${stream.videoUrl != null && stream.audioUrl != null} related=${stream.related.size} subs=${stream.subscribers} avatar=${stream.video.channelAvatar.isNotEmpty()}")
        assertTrue(stream.hlsUrl != null)
        val cached = System.currentTimeMillis()
        youtube.stream("aqz-KE-bpKQ")
        println("cached ${System.currentTimeMillis() - cached}ms")

        val channel = youtube.channel(stream.video.channelUrl)
        println("channel ${channel.channel.name} videos=${channel.videos.size} more=${channel.next != null}")
        assertTrue(channel.videos.isNotEmpty())
        channel.next?.let { println("channel page 2 videos=${youtube.channelMore(it).first.size}") }
        println("first upload date ms=${channel.videos.first().uploadedAtMs}")

        println("trending sections=${youtube.trending().map { it.size }}")
    }
}
