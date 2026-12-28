package com.wtube.app

import com.wtube.app.data.Channel
import com.wtube.app.data.Feed
import com.wtube.app.data.Library
import com.wtube.app.data.Takeout
import com.wtube.app.data.Video
import com.wtube.app.data.YouTubeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataTest {
    @get:Rule val folder = TemporaryFolder()

    private fun video(id: String) = Video(id, "Video $id", durationSec = 100)

    @Test
    fun feedAlternatesSourcesAndSkipsWatchedAndRepeated() {
        val mixed = Feed.mix(
            listOf(listOf(video("a"), video("b"), video("c")), listOf(video("a"), video("d"))),
            watched = setOf("b")
        )
        assertEquals(listOf("a", "d", "c"), mixed.map { it.id })
    }

    @Test
    fun feedRespectsLimit() {
        assertEquals(2, Feed.mix(listOf(listOf(video("a"), video("b"), video("c"))), emptySet(), 2).size)
    }

    @Test
    fun pullingDownMovesWhatLedToTheBack() {
        val videos = (1..6).map { video("$it") }
        val seen = HashSet<String>()
        val first = Feed.turnOver(videos, videos, seen, front = 2)
        assertEquals(listOf("3", "4", "5", "6", "1", "2"), first.map { it.id })
        val second = Feed.turnOver(first, videos, seen, front = 2)
        assertEquals(listOf("5", "6", "1", "2", "3", "4"), second.map { it.id })
        // Too little left that has not led: it starts round again, behind what is on screen.
        val third = Feed.turnOver(second, videos, seen, front = 2)
        assertEquals(listOf("1", "2", "3", "4", "5", "6"), third.map { it.id })
    }

    @Test
    fun libraryPersistsAndResumes() {
        val library = Library(folder.root)
        library.recordWatch(video("a"), 40_000)
        library.recordWatch(video("b"), 99_000)
        library.toggleSaved(video("a"))
        library.toggleSubscription(Channel("url", "Canal"))
        library.flush()

        val reopened = Library(folder.root)
        assertEquals(listOf("b", "a"), reopened.history.value.map { it.video.id })
        assertEquals(40_000, reopened.resumePosition("a"))
        assertEquals(0, reopened.resumePosition("b")) // finished: starts over
        assertEquals(listOf("a"), reopened.saved.value.map { it.id })
        assertEquals("Canal", reopened.subscriptions.value.single().name)
    }

    @Test
    fun readsTakeoutSubscriptions() {
        val csv = """
            ID de canal,URL del canal,Título del canal
            UC_x5XG1OV2P6uZZ5FSM9Ttw,http://www.youtube.com/channel/UC_x5XG1OV2P6uZZ5FSM9Ttw,"Uno, dos"
            UC_x5XG1OV2P6uZZ5FSM9Ttw,http://www.youtube.com/channel/UC_x5XG1OV2P6uZZ5FSM9Ttw,"Uno, dos"

        """.trimIndent()
        assertEquals(
            listOf(Channel("https://www.youtube.com/channel/UC_x5XG1OV2P6uZZ5FSM9Ttw", "Uno, dos")),
            Takeout.parseSubscriptions(csv)
        )
    }

    @Test
    fun readsVideoIds() {
        assertEquals("jNQXAC9IVRw", YouTubeRepository.videoId("https://www.youtube.com/watch?v=jNQXAC9IVRw"))
        assertEquals("jNQXAC9IVRw", YouTubeRepository.videoId("https://youtu.be/jNQXAC9IVRw"))
        assertNull(YouTubeRepository.videoId("https://www.youtube.com/shorts/jNQXAC9IVRw"))
    }
}
