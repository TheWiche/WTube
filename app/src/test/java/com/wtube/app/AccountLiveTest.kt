package com.wtube.app

import com.grack.nanojson.JsonObject
import com.wtube.app.data.ExtractorDownloader
import com.wtube.app.data.account.AccountParser
import com.wtube.app.data.account.Cookies
import com.wtube.app.data.account.InnerTube
import com.wtube.app.data.account.Session
import com.wtube.app.data.account.SignedOutException
import com.wtube.app.data.account.YouTubeAccount
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.localization.TimeAgoPatternsManager
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager

/**
 * The account's requests without an account, against the real YouTube, to notice when its answers
 * change shape. Runs only with `WTUBE_LIVE_TESTS=1`.
 */
class AccountLiveTest {
    private val parser by lazy { AccountParser(TimeAgoPatternsManager.getTimeAgoParserFor(Localization("en", "GB"))!!) }
    private val api by lazy { InnerTube(null) }

    @Before
    fun setUp() {
        assumeTrue(System.getenv("WTUBE_LIVE_TESTS") == "1")
        NewPipe.init(ExtractorDownloader, Localization("es"), ContentCountry("CO"))
    }

    private fun report(what: String, videos: List<com.wtube.app.data.Video>) {
        println("$what: ${videos.size} videos")
        videos.take(2).forEach {
            println("   ${it.title} | ${it.channel} | ${it.durationSec}s | ${it.views} | ${it.uploaded} | at=${it.uploadedAtMs > 0} | img=${it.thumbnail.isNotEmpty()} avatar=${it.channelAvatar.isNotEmpty()}")
        }
    }

    @Test
    fun searchAndNextPage() {
        val first = api.post("search") { put("query", "blender open movie") }
        val videos = parser.videos(first)
        report("search", videos)
        println("search channels: " + parser.channels(first).map { it.name })
        assertTrue(videos.size >= 5)
        val token = parser.continuation(first)
        assertTrue(token != null)
        val second = api.post("search") { put("continuation", token) }
        report("search page 2", parser.videos(second))
        assertTrue(parser.videos(second).isNotEmpty())
    }

    @Test
    fun relatedVideos() {
        val response = api.post("next") { put("videoId", "aqz-KE-bpKQ") }
        val related = parser.videos(AccountParser.first(response, "secondaryResults"))
        report("related", related)
        println("liked=${parser.liked(response)} subscription=${parser.subscription(response)}")
        assertTrue(related.size >= 5)
        assertTrue(parser.subscription(response).second?.startsWith("UC") == true)
    }

    @Test
    fun aPlaylistAndAChannel() {
        val uploads = api.post("browse") { put("browseId", "VLUUSMOQeBJ2RAnuFungnQOxLg") }
        report("playlist", parser.videos(uploads))
        println("playlist has more: ${parser.continuation(uploads) != null}")
        assertTrue(parser.videos(uploads).size >= 10)

        val channel = api.post("browse") { put("browseId", "UCSMOQeBJ2RAnuFungnQOxLg") }
        report("channel home", parser.videos(channel))
        println("channel playlists: " + parser.playlists(channel).map { "${it.title} (${it.detail})" }.take(5))
        assertTrue(parser.videos(channel).isNotEmpty())
    }

    @Test
    fun watchStatisticsAddresses() {
        // Without the player's signature timestamp YouTube answers UNPLAYABLE and gives none.
        val timestamp = YoutubeJavaScriptPlayerManager.getSignatureTimestamp("aqz-KE-bpKQ")
        val response = api.post("player") {
            put("videoId", "aqz-KE-bpKQ")
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            put("playbackContext", JsonObject().also { context ->
                context["contentPlaybackContext"] = JsonObject().also { it["signatureTimestamp"] = timestamp }
            })
        }
        val tracking = response.getObject("playbackTracking")
        println("playability=" + response.getObject("playabilityStatus").getString("status") + " tracking=" + tracking.keys.sorted().take(4))
        assertTrue(tracking.getObject("videostatsPlaybackUrl").getString("baseUrl")?.startsWith("https://") == true)
    }

    @Test
    fun aDeadSessionIsNoticed() {
        val dead = InnerTube(Session.of(Cookies.parse("SAPISID=invalid; LOGIN_INFO=invalid"), "0||"))
        val outcome = runCatching { dead.post("browse") { put("browseId", "FEchannels") } }
        println("dead session: " + (outcome.exceptionOrNull()?.javaClass?.simpleName ?: "answered"))
        assertTrue(outcome.exceptionOrNull() is SignedOutException)
    }

    /** The same functions the app calls, as far as they work without an account. */
    @Test
    fun theAccountsOwnCalls() = runBlocking {
        val youtube = YouTubeAccount(api)
        val info = youtube.watch("aqz-KE-bpKQ")
        report("watch related", info.related)
        println("channel=${info.channelId} subscribed=${info.subscribed} liked=${info.liked}")
        assertTrue(info.related.size >= 5)

        val playlist = youtube.feed("VLUUSMOQeBJ2RAnuFungnQOxLg")
        report("feed", playlist.videos)
        assertTrue(playlist.videos.size >= 10)

        val tracker = youtube.tracker("aqz-KE-bpKQ")
        tracker.started(0.0)
        tracker.progress(5.0, playing = true)
        println("statistics accepted")
    }
}
