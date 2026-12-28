package com.wtube.app

import com.grack.nanojson.JsonParser
import com.wtube.app.data.account.ShortsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Shorts feed, with answers cut down to what is read from them. */
class ShortsTest {
    private fun json(text: String) = JsonParser.`object`().from(text)

    private fun overlay(title: String, channel: String, likes: String, status: String) = """
        {"reelPlayerOverlayViewModel": {
          "metapanel": {"reelMetapanelViewModel": {"metadataItems": [
            {"reelChannelBarViewModel": {
              "channelName": {"content": "$channel", "commandRuns": [{"onTap": {"innertubeCommand":
                {"browseEndpoint": {"browseId": "UCabcdefghijklmnopqrstuv"}}}}]},
              "decoratedAvatarViewModel": {"avatarViewModel": {"image": {"sources": [
                {"url": "https://example.com/small.jpg"}, {"url": "https://example.com/big.jpg"}]}}}
            }},
            {"shortsVideoTitleViewModel": {"text": {"content": "$title"}}}
          ]}},
          "actionBar": {"reelActionBarViewModel": {"buttonViewModels": [
            {"likeButtonViewModel": {
              "likeStatusEntity": {"likeStatus": "$status"},
              "toggleButtonViewModel": {"toggleButtonViewModel": {"defaultButtonViewModel":
                {"buttonViewModel": {"title": "$likes"}}}}
            }}
          ]}}
        }}
    """

    private fun entry(id: String, extra: String = "") = """
        {"command": {"reelWatchEndpoint": {"videoId": "$id", $extra
          "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/$id/frame0.jpg"}]},
          "unserializedPrefetchData": {"reelItemWatchResponse": {"overlay": {"reelPlayerOverlayRenderer":
            {"playerOverlay": ${overlay("Título de $id", "@canal", "2,2 K", "LIKE")}}}}}
        }}}
    """

    @Test
    fun readsAPageAndLeavesAdsOut() {
        val page = ShortsParser.page(
            json(
                """{"entries": [${entry("uno")}, ${entry("anuncio", "\"adClientParams\": {},")}, ${entry("dos")}],
                    "continuationEndpoint": {"continuationCommand": {"token": "siguiente"}}}"""
            )
        )
        assertEquals(listOf("uno", "dos"), page.shorts.map { it.id })
        assertEquals("siguiente", page.next)
        val short = page.shorts.first()
        assertEquals("Título de uno", short.title)
        assertEquals("@canal", short.channel)
        assertEquals("https://www.youtube.com/channel/UCabcdefghijklmnopqrstuv", short.channelUrl)
        assertEquals("https://example.com/big.jpg", short.channelAvatar)
        assertEquals("https://i.ytimg.com/vi/uno/frame0.jpg", short.picture)
        assertEquals(2200, short.likes)
        assertTrue(short.liked)
        assertTrue(short.detailed)
    }

    @Test
    fun asksLaterAboutTheOnesThatComeBare() {
        val bare = ShortsParser.page(
            json(
                """{"entries": [{"command": {"reelWatchEndpoint": {"videoId": "solo", "params": "abc",
                    "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/solo/frame0.jpg"}]}}}}]}"""
            )
        ).shorts.single()
        assertEquals("solo", bare.id)
        assertEquals("abc", bare.params)
        assertEquals("", bare.title)
        assertFalse(bare.detailed)

        val full = ShortsParser.details(
            json(
                """{"overlay": {"reelPlayerOverlayRenderer": {"playerOverlay":
                    ${overlay("Luego", "@tarde", "12 mil", "INDIFFERENT")}}}}"""
            ),
            bare
        )
        assertEquals("Luego", full.title)
        assertEquals("@tarde", full.channel)
        assertEquals(12_000, full.likes)
        assertEquals(bare.picture, full.picture)
        assertTrue(full.detailed)
    }

    @Test
    fun readsTheFirstOne() {
        val short = ShortsParser.first(
            json(
                """{"replacementEndpoint": {"reelWatchEndpoint": {"videoId": "primero"}},
                    "overlay": {"reelPlayerOverlayRenderer": {"playerOverlay":
                      ${overlay("Hola", "@otro", "834", "INDIFFERENT")}}}}"""
            )
        )!!
        assertEquals("primero", short.id)
        assertEquals("Hola", short.title)
        assertEquals(834, short.likes)
        assertFalse(short.liked)
        // Without a picture of its own, YouTube's first frame stands in.
        assertEquals("https://i.ytimg.com/vi/primero/frame0.jpg", short.picture)
    }

    @Test
    fun anAnswerWithoutShortsGivesNone() {
        assertNull(ShortsParser.first(json("{}")))
        val page = ShortsParser.page(json("{}"))
        assertTrue(page.shorts.isEmpty())
        assertNull(page.next)
    }

    @Test
    fun readsLikeCountsAsWritten() {
        assertEquals(834, ShortsParser.count("834"))
        assertEquals(1234, ShortsParser.count("1.234"))
        assertEquals(2200, ShortsParser.count("2.2k"))
        assertEquals(2200, ShortsParser.count("2,2 K"))
        assertEquals(1_500_000, ShortsParser.count("1,5 M"))
        assertEquals(12_000, ShortsParser.count("12 mil"))
        assertEquals(2_000_000_000, ShortsParser.count("2 B"))
        assertEquals(-1, ShortsParser.count("Me gusta"))
        assertEquals(-1, ShortsParser.count(null))
    }
}
