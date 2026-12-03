package com.synrg.pierr.player

import android.content.Intent
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.synrg.pierr.R

/**
 * Hands the player's session to Android's media controls: the media notification, and from it the
 * lock screen and the quick settings player. The player and its session live in [PlayerActivity],
 * which sets [current] and starts this service; Media3 posts the notification and keeps the
 * service in the foreground while the video plays.
 */
class PlaybackService : MediaSessionService() {
    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_stat_pierr) },
        )
        current?.let(::addSession)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        current?.let { if (it !in sessions) addSession(it) }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = current

    companion object {
        /** The open player's session, or null: [PlayerActivity] sets it and clears it. */
        @Volatile var current: MediaSession? = null
    }
}
