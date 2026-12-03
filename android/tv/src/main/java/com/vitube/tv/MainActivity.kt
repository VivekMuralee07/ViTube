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

    /** YouTube links play straight away; searches (Google Assistant) open Search. */
    private fun handle(intent: Intent?) {
        intent ?: return
        val query = intent.getStringExtra(android.app.SearchManager.QUERY) ?: intent.getStringExtra("query")
        if (!query.isNullOrBlank() && (intent.action == Intent.ACTION_SEARCH || intent.action == "com.google.android.gms.actions.SEARCH_ACTION")) {
            com.vitube.tv.ui.SearchRequests.query.value = query
            return
        }
        val url = intent.dataString ?: return
        YouTube.videoId(url)?.let { openVideo.tryEmit(it) }
    }

    /** The remote's search key: voice search inside ViTube TV. */
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_SEARCH) { com.vitube.tv.ui.SearchRequests.voice.value = true; return true }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStart() {
        super.onStart()
        // Listen for the phone (Play on TV, sync) while the app is open.
        com.vitube.tv.data.PhoneLink.start(this)
    }

    override fun onStop() {
        super.onStop()
        com.vitube.tv.data.PhoneLink.stop()
        // Leaving the app (Home button): pause and remember the position.
        TvPlayer.saveProgress()
        if (TvPlayer.player.isPlaying) TvPlayer.player.pause()
    }
}
