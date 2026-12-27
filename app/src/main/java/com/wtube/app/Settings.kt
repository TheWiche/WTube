package com.wtube.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** User preferences, observable from Compose. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private var autoplayState by mutableStateOf(prefs.getBoolean("autoplay", true))
    var autoplay: Boolean
        get() = autoplayState
        set(value) {
            autoplayState = value
            prefs.edit().putBoolean("autoplay", value).apply()
        }

    private val television = context.isTelevision()

    /** On a television, leaving the app is expected to silence it, so there it starts off. */
    private var backgroundState by mutableStateOf(prefs.getBoolean("background", !television))
    var backgroundPlayback: Boolean
        get() = backgroundState
        set(value) {
            backgroundState = value
            prefs.edit().putBoolean("background", value).apply()
        }

    /** Highest quality picked automatically; 0 means the screen's, [HIGHEST_QUALITY] always the video's best. */
    private var maxQualityState by mutableStateOf(prefs.getInt("maxQuality", 0))
    var maxQuality: Int
        get() = maxQualityState
        set(value) {
            maxQualityState = value
            prefs.edit().putInt("maxQuality", value).apply()
        }

    private var speedState by mutableStateOf(prefs.getFloat("speed", 1f))
    var speed: Float
        get() = speedState
        set(value) {
            speedState = value
            prefs.edit().putFloat("speed", value).apply()
        }

    /** With an account, whether what is watched is recorded in its history. */
    private var syncHistoryState by mutableStateOf(prefs.getBoolean("syncHistory", true))
    var syncHistory: Boolean
        get() = syncHistoryState
        set(value) {
            syncHistoryState = value
            prefs.edit().putBoolean("syncHistory", value).apply()
        }

    /** The interface for a television and its remote. On by itself on one. */
    private var tvState by mutableStateOf(prefs.getBoolean("tvMode", television))
    var tvMode: Boolean
        get() = tvState
        set(value) {
            tvState = value
            prefs.edit().putBoolean("tvMode", value).apply()
        }

    var askedNotifications: Boolean
        get() = prefs.getBoolean("askedNotifications", false)
        set(value) = prefs.edit().putBoolean("askedNotifications", value).apply()

    companion object {
        const val HIGHEST_QUALITY = -1
    }
}
