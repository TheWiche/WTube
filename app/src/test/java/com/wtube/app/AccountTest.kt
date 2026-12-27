package com.wtube.app

import com.grack.nanojson.JsonParser
import com.wtube.app.data.account.AccountParser
import com.wtube.app.data.account.Cookies
import com.wtube.app.data.account.SapisidAuth
import com.wtube.app.data.account.Session
import com.wtube.app.data.account.WatchTracker
import com.wtube.app.data.account.YouTubeAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.localization.TimeAgoPatternsManager

class AccountTest {
    private val parser = AccountParser(TimeAgoPatternsManager.getTimeAgoParserFor(Localization("en", "GB"))!!)

    private fun json(text: String) = JsonParser.`object`().from(text)

    @Test
    fun cookiesAreReadAndRefreshed() {
        val cookies = Cookies.parse("SAPISID=abc/def; LOGIN_INFO=x=y; YSC=1")
        assertTrue(cookies.signedIn)
        assertEquals("x=y", cookies["LOGIN_INFO"])

        assertTrue(cookies.update(listOf("SIDCC=fresh; Domain=.youtube.com; Path=/; Secure")))
        assertFalse(cookies.update(listOf("SIDCC=fresh; Domain=.youtube.com")))
        // Another site's cookies never get in.
        assertFalse(cookies.update(listOf("SAPISID=stolen; Domain=.google.com")))
        assertFalse(cookies.update(listOf("SAPISID=stolen; Domain=evilyoutube.com")))
        assertEquals("abc/def", cookies["SAPISID"])

        assertTrue(cookies.update(listOf("LOGIN_INFO=; Domain=.youtube.com; Expires=Thu, 01-Jan-1970 00:00:00 GMT")))
        assertFalse(cookies.signedIn)
    }

    @Test
    fun aRevokedSessionCannotBeUsedAgain() {
        val cookies = Cookies.parse("SAPISID=abc; LOGIN_INFO=x")
        cookies.revoke()
        assertFalse(cookies.signedIn)
        assertEquals("", cookies.header)
        assertNull(SapisidAuth.header(cookies, null, 1))
        // Nor can an answer that was still on its way bring it back.
        assertFalse(cookies.update(listOf("SAPISID=abc; Domain=.youtube.com")))
        assertNull(cookies["SAPISID"])
    }

    @Test
    fun pagingFollowsThePlaylistNotWhatIsRecommendedUnderIt() {
        val page = json(
            """
            {"contents": [
              {"playlistVideoListRenderer": {"contents": [
                {"continuationItemViewModel": {"continuationCommand": {"innertubeCommand":
                  {"continuationCommand": {"token": "VIDEOS"}}}}}
              ]}},
              {"continuationItemRenderer": {"continuationEndpoint": {"continuationCommand": {"token": "OTHER"}}}}
            ]}
            """
        )
        assertEquals("VIDEOS", parser.continuation(page))
    }

    @Test
    fun requestsAreSignedTheWayTheWebDoes() {
        val cookies = Cookies.parse("SAPISID=sapi")
        assertEquals(
            "SAPISIDHASH 1700000000_20dade8cc319413171e4af0b3f6ce3d8e10c469d_u",
            SapisidAuth.header(cookies, "uid123", 1_700_000_000)
        )
        assertEquals(
            "SAPISIDHASH 1700000000_9abbc3ca4a2ae7d8925d93595fd6490db07f919b",
            SapisidAuth.header(cookies, null, 1_700_000_000)
        )
        assertNull(SapisidAuth.header(Cookies.parse("YSC=1"), null, 1))
    }

    @Test
    fun brandAccountsAreToldApart() {
        val cookies = Cookies.parse("")
        Session.of(cookies, "user||").let {
            assertEquals("user", it.userSessionId)
            assertNull(it.pageId)
        }
        Session.of(cookies, "page||user").let {
            assertEquals("user", it.userSessionId)
            assertEquals("page", it.pageId)
        }
    }

    @Test
    fun findsVideosWhereverTheyAre() {
        val response = json(
            """
            {"contents": [
              {"richItemRenderer": {"content": {"videoRenderer": {
                "videoId": "aaaaaaaaaaa", "title": {"runs": [{"text": "Primero"}]},
                "lengthText": {"simpleText": "10:05"},
                "shortBylineText": {"runs": [{"text": "Canal"}]}}}}},
              {"shelfRenderer": {"items": [{"reelItemRenderer": {"videoId": "bbbbbbbbbbb"}}]}},
              {"gridVideoRenderer": {"videoId": "ccccccccccc", "title": {"simpleText": "Segundo"}}},
              {"videoRenderer": {"videoId": "aaaaaaaaaaa", "title": {"simpleText": "Repetido"}}},
              {"continuationItemRenderer": {"continuationEndpoint": {"continuationCommand": {"token": "MAS"}}}}
            ]}
            """
        )
        val videos = parser.videos(response)
        assertEquals(listOf("aaaaaaaaaaa", "ccccccccccc"), videos.map { it.id })
        assertEquals("Primero", videos[0].title)
        assertEquals("Canal", videos[0].channel)
        assertEquals(605L, videos[0].durationSec)
        assertEquals("MAS", parser.continuation(response))
    }

    @Test
    fun findsPlaylistsButNotMixes() {
        val response = json(
            """
            {"items": [
              {"gridPlaylistRenderer": {"playlistId": "PL1", "title": {"simpleText": "Para luego"},
                "videoCountText": {"simpleText": "1,204 videos"}}},
              {"lockupViewModel": {"contentType": "LOCKUP_CONTENT_TYPE_PLAYLIST", "contentId": "PL2",
                "metadata": {"lockupMetadataViewModel": {"title": {"content": "Cocina"}}}}},
              {"lockupViewModel": {"contentType": "LOCKUP_CONTENT_TYPE_PLAYLIST", "contentId": "RDabc",
                "metadata": {"lockupMetadataViewModel": {"title": {"content": "Mix"}}}}}
            ]}
            """
        )
        val playlists = parser.playlists(response)
        assertEquals(listOf("PL1", "PL2"), playlists.map { it.id })
        assertEquals("1.204 vídeos", playlists[0].detail)
    }

    @Test
    fun readsWhatTheAccountDidWithAVideo() {
        val response = json(
            """
            {"contents": {"videoSecondaryInfoRenderer": {"owner": {},
                "subscribeButton": {"subscribeButtonRenderer": {"channelId": "UCxyz", "subscribed": true}}}},
             "frameworkUpdates": {"mutations": [{"payload": {"likeStatusEntity": {"likeStatus": "LIKE"}}}]}}
            """
        )
        assertEquals(true, parser.liked(response))
        assertEquals(true to "UCxyz", parser.subscription(response))
    }

    @Test
    fun reportsOnlyWhatWasPlayed() {
        val sent = ArrayList<String>()
        val tracker = WatchTracker(sent::add, "https://s.youtube.com/a?docid=v&cpn=old", "https://s.youtube.com/w?docid=v", "new")
        tracker.started(0.0, nowMs = 0)
        tracker.progress(30.0, playing = true, nowMs = 30_000)
        // A jump of ten minutes in thirty seconds is a seek.
        tracker.progress(630.0, playing = false, nowMs = 60_000)

        assertEquals("https://s.youtube.com/a?docid=v&ver=2&cpn=new&el=detailpage&cmt=0.000", sent[0])
        assertTrue(sent[1].contains("st=0.000&et=30.000&cmt=30.000&state=playing&final=1"))
        assertTrue(sent[2].contains("st=630.000&et=630.000&cmt=630.000&state=paused"))

        tracker.seeked(660.0, 100.0, playing = true, nowMs = 90_000)
        tracker.progress(130.0, playing = true, nowMs = 120_000)
        assertTrue(sent[3].contains("st=630.000&et=660.000"))
        assertTrue(sent[4].contains("st=100.000&et=130.000"))
    }

    @Test
    fun channelIdsComeFromTheirAddress() {
        assertEquals("UCSMOQeBJ2RAnuFungnQOxLg", YouTubeAccount.channelId("https://www.youtube.com/channel/UCSMOQeBJ2RAnuFungnQOxLg"))
        assertNull(YouTubeAccount.channelId("https://www.youtube.com/@Blender"))
    }
}
