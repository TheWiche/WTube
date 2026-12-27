package com.wtube.app

import android.app.Application
import com.wtube.app.data.Library
import com.wtube.app.data.YouTubeRepository
import com.wtube.app.player.PlayerEngine
import java.io.File
import java.util.Locale

class WTubeApp : Application() {
    val youtube by lazy {
        val locale = Locale.getDefault()
        YouTubeRepository(locale.language.ifBlank { "es" }, locale.country.ifBlank { "CO" })
    }
    val library by lazy { Library(File(filesDir, "library")) }
    val settings by lazy { Settings(this) }
    val engine by lazy { PlayerEngine(this, youtube, library, settings) }
}
