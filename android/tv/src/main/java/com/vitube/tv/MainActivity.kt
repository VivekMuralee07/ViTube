package com.vitube.tv

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.vitube.app.data.YouTube
import com.vitube.tv.player.TvPlayer
import com.vitube.tv.ui.TvUi
import com.vitube.tv.ui.openVideo

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent { TvUi() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** YouTube links opened from other apps play straight away. */
    private fun handle(intent: Intent?) {
        val url = intent?.dataString ?: return
        YouTube.videoId(url)?.let { openVideo.tryEmit(it) }
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app (Home button): pause and remember the position.
        TvPlayer.saveProgress()
        if (TvPlayer.player.isPlaying) TvPlayer.player.pause()
    }
}
