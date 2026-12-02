package com.vitube.app.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * In-app updates from this project's GitHub releases. Every build on `main` is published to the
 * `android-latest` release as `ViTube-1.0.<build>.apk`; the build number is also the app's
 * versionCode, so comparing the two tells us whether an update exists.
 */
class Updater(
    private val context: Context,
    private val client: OkHttpClient,
    /** File name prefix of this app's APK in the release, e.g. "ViTube" or "ViMusic". */
    private val assetPrefix: String = "ViTube",
) {
    @Suppress("DEPRECATION")
    private val packageInfo by lazy { context.packageManager.getPackageInfo(context.packageName, 0) }
    private val versionCode: Int get() = if (Build.VERSION.SDK_INT >= 28) packageInfo.longVersionCode.toInt() else packageInfo.versionCode
    private val versionName: String get() = packageInfo.versionName ?: "?"


    @Serializable
    private data class Release(val body: String? = null, val assets: List<Asset> = emptyList())

    @Serializable
    private data class Asset(val name: String, val browser_download_url: String, val size: Long = 0)

    data class Update(val versionCode: Int, val versionName: String, val url: String, val size: Long, val notes: String)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val update: Update) : State
        data class Downloading(val update: Update, val progress: Float) : State
        data class ReadyToInstall(val update: Update, val file: File) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    /** "ViTube-1.0.12.apk" → versionName "1.0.12", versionCode 12 */
    private val apkName = Regex(Regex.escape(assetPrefix) + """-(\d+\.\d+\.(\d+))\.apk""")

    /** True when the user asked for the check (then "up to date" / errors are shown too). */
    var manual = false

    val currentVersion get() = "${versionName} (build ${versionCode})"

    suspend fun check(): State = withContext(Dispatchers.IO) {
        _state.value = State.Checking
        val result = try {
            val req = Request.Builder().url(RELEASE_API).header("Accept", "application/vnd.github+json").build()
            val release = client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("GitHub returned ${res.code}")
                json.decodeFromString<Release>(res.body.string())
            }
            val newest = release.assets.mapNotNull { a ->
                apkName.matchEntire(a.name)?.let { m -> Update(m.groupValues[2].toInt(), m.groupValues[1], a.browser_download_url, a.size, release.body.orEmpty()) }
            }.maxByOrNull { it.versionCode }
            when {
                newest == null -> State.Failed("No app download found in the latest release")
                newest.versionCode > versionCode -> State.Available(newest)
                else -> State.UpToDate
            }
        } catch (e: Exception) {
            State.Failed(e.message ?: "Update check failed")
        }
        _state.value = result
        result
    }

    /** Downloads the APK into app storage (no storage permission needed), reporting progress. */
    suspend fun download(update: Update) = withContext(Dispatchers.IO) {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        dir.listFiles { f -> f.name.endsWith(".apk") }?.forEach { it.delete() }
        val file = File(dir, "$assetPrefix-${update.versionName}.apk")
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(update.url))
                .setTitle("$assetPrefix ${update.versionName}")
                .setDescription("Downloading update")
                .setMimeType(APK_MIME)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationUri(Uri.fromFile(file)),
        )
        _state.value = State.Downloading(update, 0f)
        while (true) {
            delay(400)
            val cursor = dm.query(DownloadManager.Query().setFilterById(id)) ?: break
            cursor.use { c ->
                if (!c.moveToFirst()) {
                    _state.value = State.Failed("Download cancelled")
                    return@withContext
                }
                val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)).takeIf { it > 0 } ?: update.size
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        _state.value = State.ReadyToInstall(update, file)
                        return@withContext
                    }
                    DownloadManager.STATUS_FAILED -> {
                        _state.value = State.Failed("Download failed")
                        return@withContext
                    }
                    else -> _state.value = State.Downloading(update, if (total > 0) done.toFloat() / total else 0f)
                }
            }
        }
    }

    /** Android must allow this app to install packages; returns false (and opens that setting) if not. */
    fun install(file: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK_MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return true
    }

    fun dismiss() {
        _state.value = State.Idle
    }

    companion object {
        const val REPO = "VivekMuralee07/ViTube"
        const val RELEASE_API = "https://api.github.com/repos/$REPO/releases/tags/android-latest"
        const val RELEASES_PAGE = "https://github.com/$REPO/releases/tag/android-latest"
        private const val APK_MIME = "application/vnd.android.package-archive"

    }
}
