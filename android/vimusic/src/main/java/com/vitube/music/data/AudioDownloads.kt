package com.vitube.music.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.vitube.app.data.NetworkDownloader
import com.vitube.app.data.Video
import com.vitube.app.data.YouTube
import com.vitube.app.data.json
import com.vitube.music.MusicApp
import com.vitube.music.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import java.io.File

/** Offline songs: downloaded into ViMusic's private storage and played without internet. */
object AudioDownloads {
    private const val CHANNEL = "downloads"
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    /** Songs being downloaded right now → progress 0..1. */
    val progress: StateFlow<Map<String, Float>> = _progress

    fun start(context: Context, song: Video) {
        if (MusicApp.instance.store.download(song.id) != null) return
        _progress.update { it + (song.id to 0f) }
        val req = OneTimeWorkRequestBuilder<AudioDownloadWorker>()
            .setInputData(workDataOf("song" to json.encodeToString(Video.serializer(), song)))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("song-${song.id}", ExistingWorkPolicy.KEEP, req)
    }

    fun startAll(context: Context, songs: List<Video>) = songs.forEach { start(context, it) }

    internal fun set(id: String, p: Float?) = _progress.update { if (p == null) it - id else it + (id to p) }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
    }

    fun notification(context: Context, title: String, p: Float) = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText("Downloading ${(p * 100).toInt()}%")
        .setProgress(100, (p * 100).toInt(), p <= 0f)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .build()
}

class AudioDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val client = NetworkDownloader.createClient()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val song = runCatching { json.decodeFromString(Video.serializer(), inputData.getString("song")!!) }.getOrNull() ?: return@withContext Result.failure()
        AudioDownloads.ensureChannel(applicationContext)
        val dir = File(applicationContext.filesDir, "music").apply { mkdirs() }
        val tmp = File(dir, "${song.id}.part")
        try {
            foreground(song, 0f)
            val info = YouTube.stream(song.id, force = true)
            // Always the best quality available (Opus ~160 kbps or AAC 128 kbps).
            val audio = com.vitube.app.player.DashBuilder.bestAudio(info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP })
                ?: error("No audio stream")
            val dest = File(dir, "${song.id}." + (if (audio.format == MediaFormat.WEBMA_OPUS) "webm" else "m4a"))
            val total = Uri.parse(audio.content).getQueryParameter("clen")?.toLongOrNull()
            tmp.outputStream().use { out ->
                if (total == null) {
                    (com.vitube.app.data.Cellular.clientFor(audio.content) ?: client).newCall(Request.Builder().url(audio.content).header("User-Agent", com.vitube.app.data.PlayerFallback.userAgentFor(audio.content) ?: NetworkDownloader.USER_AGENT).build()).execute().use { r ->
                        if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
                        r.body.byteStream().copyTo(out)
                    }
                } else {
                    var pos = 0L
                    var last = 0L
                    while (pos < total) {
                        val end = minOf(total, pos + 2L * 1024 * 1024) - 1
                        (com.vitube.app.data.Cellular.clientFor(audio.content) ?: client).newCall(Request.Builder().url("${audio.content}&range=$pos-$end").header("User-Agent", com.vitube.app.data.PlayerFallback.userAgentFor(audio.content) ?: NetworkDownloader.USER_AGENT).build()).execute().use { r ->
                            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
                            val b = r.body.bytes()
                            if (b.isEmpty()) throw java.io.IOException("Empty response")
                            out.write(b)
                            pos += b.size
                        }
                        val p = pos.toFloat() / total
                        AudioDownloads.set(song.id, p)
                        if (System.currentTimeMillis() - last > 700) { last = System.currentTimeMillis(); foreground(song, p) }
                        if (isStopped) throw java.util.concurrent.CancellationException()
                    }
                }
            }
            tmp.renameTo(dest)
            val full = with(YouTube) { info.toVideo() }.let { f -> song.copy(title = song.title.ifBlank { f.title }, channelName = song.channelName.ifBlank { f.channelName }, duration = if (song.duration > 0) song.duration else f.duration) }
            MusicApp.instance.store.addDownload(DownloadedSong(full, dest.absolutePath, dest.length()))
            AudioDownloads.set(song.id, null)
            Result.success()
        } catch (e: Exception) {
            tmp.delete()
            AudioDownloads.set(song.id, null)
            if (runAttemptCount < 2 && e is java.io.IOException) Result.retry() else Result.failure()
        }
    }

    private suspend fun foreground(song: Video, p: Float) {
        val n = AudioDownloads.notification(applicationContext, song.title.ifBlank { "Song" }, p)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setForeground(ForegroundInfo(song.id.hashCode(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            else setForeground(ForegroundInfo(song.id.hashCode(), n))
        }
    }
}
