package com.wtube.app

import android.app.Application
import com.wtube.app.account.Accounts
import com.wtube.app.data.Library
import com.wtube.app.data.YouTubeRepository
import com.wtube.app.player.PlayerEngine
import com.wtube.app.update.Updater
import java.io.File
import java.util.Locale

class WTubeApp : Application() {
    val youtube by lazy {
        val locale = Locale.getDefault()
        YouTubeRepository(locale.language.ifBlank { "es" }, locale.country.ifBlank { "CO" })
    }
    val library by lazy { Library(File(filesDir, "library")) }
    val settings by lazy { Settings(this) }
    val accounts by lazy {
        youtube // The extractor must be set up before the account uses its parsers.
        // Signing out also forgets the cached home screen, which held the account's recommendations.
        Accounts(this, Locale.getDefault().country.ifBlank { "CO" }) { library.cachedFeed = emptyList() }
    }
    val engine by lazy { PlayerEngine(this, youtube, library, settings, accounts) }

    /** Looks for a new version the first time the app is shown. */
    val updater by lazy { Updater(this).also { it.check() } }
}
