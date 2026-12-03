package com.vitube.app

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.launch
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.vitube.app.player.PlaybackService
import com.vitube.app.player.PlayerManager
import com.vitube.app.ui.ViTubeAppUi
import com.vitube.app.ui.deepLinks
import com.vitube.app.ui.theme.ViTubeTheme

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var inPip by mutableStateOf(false)

    /** True while the watch screen is visible (enables picture-in-picture on leave). */
    var watchVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as ViTubeApp
        setContent {
            val settings by app.settings.state.collectAsStateWithLifecycle()
            ViTubeTheme(settings) { ViTubeAppUi(inPip) }
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val link = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        deepLinks.tryEmit(link)
    }

    override fun onStart() {
        super.onStart()
        // Keep the library in sync with ViTube TV (quietly; only if a TV is paired and reachable).
        kotlinx.coroutines.MainScope().launch { runCatching { com.vitube.app.data.TvLink.autoSync() } }
        // Connecting a controller lets the playback service run in the foreground
        // (background play + notification / lock-screen controls).
        controllerFuture = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
    }

    override fun onStop() {
        super.onStop()
        val app = application as ViTubeApp
        if (!app.settings.value.backgroundPlay && !inPip) PlayerManager.player.pause()
        PlayerManager.saveProgress()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (watchVisible && PlayerManager.player.isPlaying && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { enterPictureInPictureMode(pipParams()) }
        }
    }

    fun pipParams(): PictureInPictureParams {
        val b = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) b.setSeamlessResizeEnabled(true)
        return b.build()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }
}
