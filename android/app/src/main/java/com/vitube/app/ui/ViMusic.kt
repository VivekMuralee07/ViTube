package com.vitube.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import com.vitube.app.data.Video
import com.vitube.app.data.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File

/** Hands songs and playlists over to the separate ViMusic app (com.vitube.music). */
object ViMusic {
    const val PACKAGE = "com.vitube.music"
    private const val ACTION_PLAY = "com.vitube.music.action.PLAY"
    private const val ACTION_IMPORT = "com.vitube.music.action.IMPORT"
    const val DOWNLOAD_PAGE = "https://github.com/VivekMuralee07/ViTube/releases/tag/android-latest"

    @Serializable
    data class SharedPlaylist(val name: String, val songs: List<Video>)

    fun installed(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0); true
    } catch (_: PackageManager.NameNotFoundException) { false }

    /** Plays [songs] from [index] in ViMusic. Returns false when ViMusic isn't installed (the download page opens instead). */
    fun play(context: Context, songs: List<Video>, index: Int = 0, title: String = ""): Boolean {
        if (!installed(context)) { openDownloadPage(context); return false }
        // Keep the intent well under Android's 1 MB binder limit.
        val start = (index - 50).coerceAtLeast(0)
        val slice = songs.drop(start).take(200)
        val intent = Intent(ACTION_PLAY).setPackage(PACKAGE)
            .putExtra("songs", json.encodeToString(slice))
            .putExtra("index", index - start)
            .putExtra("title", title)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return launch(context, intent)
    }

    fun open(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(PACKAGE)
        if (intent == null) { openDownloadPage(context); return false }
        return launch(context, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Copies playlists into ViMusic's library (it skips any it already has with the same name). */
    fun sendPlaylists(context: Context, playlists: List<SharedPlaylist>): Boolean {
        if (!installed(context)) { openDownloadPage(context); return false }
        val file = File(context.cacheDir, "vimusic-playlists.json").apply { writeText(json.encodeToString(playlists)) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(ACTION_IMPORT).setPackage(PACKAGE)
            .setDataAndType(uri, "application/json")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return launch(context, intent)
    }

    fun openDownloadPage(context: Context) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOAD_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun launch(context: Context, intent: Intent) = try {
        context.startActivity(intent); true
    } catch (_: ActivityNotFoundException) { openDownloadPage(context); false }
}
