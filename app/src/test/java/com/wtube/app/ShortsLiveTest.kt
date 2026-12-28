package com.wtube.app

import com.wtube.app.data.ExtractorDownloader
import com.wtube.app.data.Releases
import com.wtube.app.data.ShortVideo
import com.wtube.app.data.account.InnerTube
import com.wtube.app.data.account.YouTubeAccount
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

/** The Shorts feed and the latest release, for real. Runs only with `WTUBE_LIVE_TESTS=1`. */
class ShortsLiveTest {
    @Before
    fun setUp() {
        assumeTrue(System.getenv("WTUBE_LIVE_TESTS") == "1")
        NewPipe.init(ExtractorDownloader, Localization("es"), ContentCountry("CO"))
    }

    private fun report(what: String, shorts: List<ShortVideo>) {
        println("$what: ${shorts.size} shorts")
        shorts.take(3).forEach {
            println("   ${it.id} | ${it.title} | ${it.channel} | likes=${it.likes} | channel=${it.channelUrl.isNotEmpty()} avatar=${it.channelAvatar.isNotEmpty()} img=${it.picture}")
        }
    }

    @Test
    fun feedAndNextPage() = runBlocking {
        val account = YouTubeAccount(InnerTube(null, "CO"))
        val first = account.shorts()
        report("start", first.shorts)
        assertTrue(first.shorts.size >= 5)

        // Most come bare: their details are asked for one by one.
        val detailed = first.shorts.take(4).map { if (it.detailed) it else account.shortDetails(it) }
        report("detailed", detailed)
        assertTrue(detailed.all { it.title.isNotEmpty() || it.channel.isNotEmpty() })
        assertTrue(detailed.all { it.channelUrl.isNotEmpty() })

        val next = account.shorts(first.next)
        report("next", next.shorts)
        assertTrue(next.shorts.isNotEmpty())
        assertTrue(next.shorts.any { short -> first.shorts.none { it.id == short.id } })
    }

    @Test
    fun latestRelease() {
        val release = Releases.latest()!!
        println("latest release: ${release.version} ${release.size} ${release.sha256}\n${Releases.readable(release.notes)}")
        assertTrue(release.url.endsWith(".apk"))
    }
}
