package com.vitube.music.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.vitube.music.MainActivity
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps music playing in the background, with notification and lock-screen controls. */
@OptIn(UnstableApi::class)
class MusicService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = kotlinx.coroutines.MainScope()

    override fun onCreate() {
        super.onCreate()
        MusicPlayer.init(this)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("nowPlaying", true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, MusicPlayer.sessionPlayer).setSessionActivity(open).build()
        // After a crossfade the other player carries the music: point the notification / lock screen at it.
        scope.launch { MusicPlayer.sessionPlayerFlow.collect { p -> if (p != null && session?.player !== p) session?.player = p } }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Swiping ViMusic away stops the music unless it is playing (then it keeps going in the notification). */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            MusicPlayer.stop()
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        session?.run { release(); session = null }
        super.onDestroy()
    }
}
