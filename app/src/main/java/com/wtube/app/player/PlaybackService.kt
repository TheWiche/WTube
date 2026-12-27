package com.wtube.app.player

import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.wtube.app.R
import com.wtube.app.WTubeApp

/** Keeps playback alive in the background and shows its notification. */
class PlaybackService : MediaSessionService() {
    private val session: MediaSession
        get() = (application as WTubeApp).engine.session

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_mark) }
        )
        addSession(session)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    @OptIn(UnstableApi::class)
    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away means "stop", even while something is playing.
        pauseAllPlayersAndStopSelf()
    }

    override fun onDestroy() {
        // The session belongs to the app, which may start this service again.
        removeSession(session)
        super.onDestroy()
    }
}
