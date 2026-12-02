package com.vitube.music

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.data.json
import com.vitube.music.data.Music
import com.vitube.music.player.MusicPlayer
import com.vitube.music.player.MusicService
import com.vitube.music.ui.MusicUi
import com.vitube.music.ui.UiEvents
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** What ViTube sends with "Send my music playlists to ViMusic". */
@Serializable
data class SharedPlaylist(val name: String, val songs: List<Video>)

class MainActivity : ComponentActivity() {
    private var controller: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MusicUi() }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        val app = application as MusicApp
        when (intent.action) {
            // ViTube → Play as music
            ACTION_PLAY -> {
                val songs = runCatching { json.decodeFromString(ListSerializer(Video.serializer()), intent.getStringExtra("songs")!!) }.getOrNull().orEmpty()
                if (songs.isNotEmpty()) {
                    MusicPlayer.playList(songs, intent.getIntExtra("index", 0), intent.getStringExtra("title").orEmpty())
                    UiEvents.openNowPlaying()
                }
            }
            // ViTube → send music playlists
            ACTION_IMPORT -> intent.data?.let { uri ->
                lifecycleScope.launch {
                    val lists = runCatching {
                        contentResolver.openInputStream(uri)!!.use { json.decodeFromString(ListSerializer(SharedPlaylist.serializer()), it.readBytes().decodeToString()) }
                    }.getOrNull().orEmpty()
                    val existing = app.store.data.playlists.map { it.name }.toSet()
                    lists.filter { it.name !in existing && it.songs.isNotEmpty() }.forEach { app.store.createPlaylist(it.name, it.songs) }
                    UiEvents.message(if (lists.isEmpty()) "Nothing to import" else "Imported ${lists.size} playlists from ViTube")
                }
            }
            Intent.ACTION_VIEW, Intent.ACTION_SEND -> {
                val text = intent.dataString ?: intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
                val url = Regex("""https?://\S+""").find(text)?.value ?: text
                lifecycleScope.launch {
                    if (url.contains("list=") && !url.contains("watch?")) {
                        runCatching { Music.importPlaylist(url) }
                            .onSuccess { (name, songs) -> app.store.createPlaylist(name, songs); UiEvents.message("Saved playlist “$name” (${songs.size} songs)") }
                            .onFailure { UiEvents.message(it.message ?: "Couldn't open that playlist") }
                    } else {
                        YouTube.videoId(url)?.let { id ->
                            MusicPlayer.playList(listOf(Video(id)), 0, "")
                            UiEvents.openNowPlaying()
                        }
                    }
                }
            }
        }
        if (intent.getBooleanExtra("nowPlaying", false)) UiEvents.openNowPlaying()
    }

    override fun onStart() {
        super.onStart()
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, MusicService::class.java))).buildAsync()
    }

    override fun onStop() {
        super.onStop()
        controller?.let { MediaController.releaseFuture(it) }
        controller = null
    }

    companion object {
        const val ACTION_PLAY = "com.vitube.music.action.PLAY"
        const val ACTION_IMPORT = "com.vitube.music.action.IMPORT"
    }
}
