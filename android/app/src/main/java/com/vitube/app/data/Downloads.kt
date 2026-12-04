package com.vitube.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.vitube.app.R
import com.vitube.app.ViTubeApp
import com.vitube.app.player.shortSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Request
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.nio.ByteBuffer

@Serializable
data class DownloadItem(
    val key: String,            // videoId + "-" + choice
    val video: Video,
    val label: String,          // "1080p" / "Audio (high)"
    val audioOnly: Boolean,
    val status: String = "queued", // queued | downloading | merging | done | failed
    val progress: Float = 0f,
    val uri: String? = null,
    val size: Long = 0,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

/** A download choice offered in the download menu. */
data class DownloadChoice(val id: String, val label: String, val audioOnly: Boolean, val quality: Int = 0, val highAudio: Boolean = true)

/**
 * Download manager. Downloads run in WorkManager (they continue with the app closed), are
 * saved to Downloads/ViTube or a folder you pick (an SD card works), and can be played offline.
 */
object Downloads {
    private const val CHANNEL = "downloads"
    private val _items = MutableStateFlow<List<DownloadItem>>(emptyList())
    val items: StateFlow<List<DownloadItem>> = _items
    private lateinit var file: File

    fun init(context: Context) {
        file = File(context.filesDir, "downloads.json")
        _items.value = runCatching { json.decodeFromString<List<DownloadItem>>(file.readText()) }.getOrDefault(emptyList())
            // anything interrupted by the app being killed is retried by WorkManager; mark visually as queued
            .map { if (it.status == "downloading" || it.status == "merging") it.copy(status = "queued") else it }
    }

    private fun save() = runCatching { file.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(DownloadItem.serializer()), _items.value)) }

    fun update(key: String, fn: (DownloadItem) -> DownloadItem) {
        _items.update { list -> list.map { if (it.key == key) fn(it) else it } }
        save()
    }

    /** Qualities that can be saved as a normal MP4 (H.264 + AAC), plus audio-only options. */
    fun choices(info: StreamInfo): List<DownloadChoice> {
        val videos = info.videoOnlyStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format == MediaFormat.MPEG_4 && it.codec.orEmpty().startsWith("avc1") }
            .map { it.shortSide }.distinct().sortedDescending()
        val muxed = info.videoStreams.filter { it.isUrl }.map { it.shortSide }.distinct()
        val heights = (videos + muxed).distinct().sortedDescending()
        return heights.map { DownloadChoice("v$it", "${it}p", audioOnly = false, quality = it) } +
            DownloadChoice("ah", "Audio only · high quality", audioOnly = true, highAudio = true) +
            DownloadChoice("as", "Audio only · standard (smaller)", audioOnly = true, highAudio = false)
    }

    fun enqueue(context: Context, video: Video, choice: DownloadChoice) {
        val key = "${video.id}-${choice.id}"
        _items.update { list -> listOf(DownloadItem(key, video, choice.label, choice.audioOnly)) + list.filterNot { it.key == key } }
        save()
        val req = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf("key" to key, "id" to video.id, "audio" to choice.audioOnly, "quality" to choice.quality, "high" to choice.highAudio))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("dl-$key", ExistingWorkPolicy.REPLACE, req)
    }

    fun delete(context: Context, item: DownloadItem) {
        WorkManager.getInstance(context).cancelUniqueWork("dl-${item.key}")
        item.uri?.let { u ->
            runCatching {
                val uri = Uri.parse(u)
                if (uri.scheme == "file") File(uri.path!!).delete()
                else if (uri.authority == MediaStore.AUTHORITY) context.contentResolver.delete(uri, null, null)
                else DocumentFile.fromSingleUri(context, uri)?.delete()
            }
        }
        _items.update { list -> list.filterNot { it.key == item.key } }
        save()
    }

    private fun choiceOf(item: DownloadItem) = DownloadChoice(
        item.key.substringAfterLast('-'), item.label, item.audioOnly,
        item.label.removeSuffix("p").toIntOrNull() ?: 1080, !item.label.contains("standard"),
    )

    private fun schedule(context: Context, item: DownloadItem) {
        val c = choiceOf(item)
        val req = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf("key" to item.key, "id" to item.video.id, "audio" to c.audioOnly, "quality" to c.quality, "high" to c.highAudio))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("dl-${item.key}", ExistingWorkPolicy.REPLACE, req)
    }

    /** Pauses a download; what's already downloaded is kept, so Resume continues from there. */
    fun pause(context: Context, item: DownloadItem) {
        update(item.key) { it.copy(status = "paused") }
        WorkManager.getInstance(context).cancelUniqueWork("dl-${item.key}")
    }

    fun resume(context: Context, item: DownloadItem) {
        update(item.key) { it.copy(status = "queued", error = null) }
        schedule(context, item)
    }

    fun pauseAll(context: Context) = _items.value.filter { it.status in setOf("queued", "downloading") }.forEach { pause(context, it) }
    fun resumeAll(context: Context) = _items.value.filter { it.status == "paused" || it.status == "failed" }.forEach { resume(context, it) }

    /** Downloads every video of a playlist at up to [quality] (0 = audio only). */
    fun enqueueAll(context: Context, videos: List<Video>, quality: Int) {
        val choice = if (quality == 0) DownloadChoice("ah", "Audio only · high quality", audioOnly = true, highAudio = true)
        else DownloadChoice("v$quality", "${quality}p", audioOnly = false, quality = quality)
        videos.filterNot { v -> _items.value.any { it.video.id == v.id && it.status == "done" } }.forEach { enqueue(context, it, choice) }
    }

    /** Downloads of videos you've watched to the end (90 %+). */
    fun watched(): List<DownloadItem> = _items.value.filter { it.status == "done" && com.vitube.app.ViTubeApp.instance.library.progressRatio(it.video.id) >= 0.9f }

    private fun prefs(context: Context) = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    fun autoDeleteWatched(context: Context) = prefs(context).getBoolean("autoDeleteWatched", false)
    fun setAutoDeleteWatched(context: Context, on: Boolean) = prefs(context).edit().putBoolean("autoDeleteWatched", on).apply()

    /** Called when a video finishes: removes its download if "Delete after watching" is on. */
    fun onWatched(context: Context, videoId: String) {
        if (!autoDeleteWatched(context)) return
        _items.value.filter { it.video.id == videoId && it.status == "done" }.forEach { delete(context, it) }
    }

    fun forVideo(id: String) = _items.value.firstOrNull { it.video.id == id && it.status == "done" }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
    }

    fun notification(context: Context, title: String, text: String, progress: Float?) =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(progress != null)
            .apply { if (progress != null) setProgress(100, (progress * 100).toInt(), progress <= 0f) }
            .build()

    // ───────── file helpers ─────────
    fun safeName(s: String) = s.replace(Regex("""[\\/:*?"<>|]"""), " ").trim().take(120).ifBlank { "video" }

    /** Writes [src] to the chosen folder (SAF tree), or Download/ViTube via MediaStore. */
    fun publish(context: Context, src: File, name: String, mime: String): Uri {
        val folder = ViTubeApp.instance.settings.value.downloadFolder
        if (folder.isNotBlank()) {
            val tree = DocumentFile.fromTreeUri(context, Uri.parse(folder))
            val doc = tree?.createFile(mime, name) ?: error("Can't write to the chosen folder — pick it again in Downloads")
            context.contentResolver.openOutputStream(doc.uri)!!.use { out -> src.inputStream().use { it.copyTo(out) } }
            return doc.uri
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ViTube")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Can't create the file")
            context.contentResolver.openOutputStream(uri)!!.use { out -> src.inputStream().use { it.copyTo(out) } }
            context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            return uri
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "ViTube").apply { mkdirs() }
        val dest = File(dir, name)
        src.copyTo(dest, overwrite = true)
        return Uri.fromFile(dest)
    }

    /** Joins a video-only MP4 and an audio-only M4A into one MP4 without re-encoding. */
    fun mux(videoFile: File, audioFile: File, out: File) {
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val sources = listOf(videoFile, audioFile).map { f ->
            MediaExtractor().apply { setDataSource(f.absolutePath) }
        }
        try {
            val tracks = sources.map { ex ->
                val idx = (0 until ex.trackCount).first { i ->
                    val mime = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME).orEmpty()
                    if (ex === sources[0]) mime.startsWith("video/") else mime.startsWith("audio/")
                }
                ex.selectTrack(idx)
                muxer.addTrack(ex.getTrackFormat(idx))
            }
            muxer.start()
            val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            sources.forEachIndexed { i, ex ->
                while (true) {
                    val size = ex.readSampleData(buffer, 0)
                    if (size < 0) break
                    info.set(0, size, ex.sampleTime, if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(tracks[i], buffer, info)
                    ex.advance()
                }
            }
            muxer.stop()
        } finally {
            sources.forEach { it.release() }
            runCatching { muxer.release() }
        }
    }
}

/** Downloads one video or audio file; runs as a foreground job with a progress notification. */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val client = com.vitube.app.data.NetworkDownloader.createClient()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val key = inputData.getString("key") ?: return@withContext Result.failure()
        val id = inputData.getString("id") ?: return@withContext Result.failure()
        val audioOnly = inputData.getBoolean("audio", false)
        val quality = inputData.getInt("quality", 1080)
        val high = inputData.getBoolean("high", true)
        Downloads.ensureChannel(applicationContext)
        val tmp = File(applicationContext.cacheDir, "dl-$key").apply { mkdirs() }
        try {
            val info = YouTube.stream(id, force = true)
            val title = info.name
            setForegroundSafe(key, title, 0f)
            Downloads.update(key) { it.copy(status = "downloading", progress = 0f, error = null) }

            val audio = info.audioStreams
                .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format == MediaFormat.M4A && (it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL) }
                .sortedByDescending { it.averageBitrate }
                .let { list -> if (high) list.firstOrNull() else list.lastOrNull() }
            val name = Downloads.safeName(title)

            val result: Pair<Uri, Long> = if (audioOnly) {
                audio ?: error("No audio stream available")
                val f = File(tmp, "audio.m4a")
                fetch(audio.content, f) { p -> progress(key, title, p) }
                Downloads.publish(applicationContext, f, "$name.m4a", "audio/mp4") to f.length()
            } else {
                val video = info.videoOnlyStreams
                    .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format == MediaFormat.MPEG_4 && it.codec.orEmpty().startsWith("avc1") && it.shortSide <= quality }
                    .maxByOrNull { it.shortSide }
                if (video != null && audio != null) {
                    val vf = File(tmp, "video.mp4")
                    val af = File(tmp, "audio.m4a")
                    fetch(video.content, vf) { p -> progress(key, title, p * 0.85f) }
                    fetch(audio.content, af) { p -> progress(key, title, 0.85f + p * 0.13f) }
                    Downloads.update(key) { it.copy(status = "merging", progress = 0.98f) }
                    val out = File(tmp, "out.mp4")
                    Downloads.mux(vf, af, out)
                    Downloads.publish(applicationContext, out, "$name (${video.shortSide}p).mp4", "video/mp4") to out.length()
                } else {
                    val muxed = info.videoStreams.filter { it.isUrl }.maxByOrNull { it.shortSide } ?: error("No downloadable stream")
                    val f = File(tmp, "video.mp4")
                    fetch(muxed.content, f) { p -> progress(key, title, p) }
                    Downloads.publish(applicationContext, f, "$name (${muxed.shortSide}p).mp4", "video/mp4") to f.length()
                }
            }
            Downloads.update(key) { it.copy(status = "done", progress = 1f, uri = result.first.toString(), size = result.second) }
            notify(key, title, "Download complete", null)
            Result.success()
        } catch (e: Exception) {
            // Paused or cancelled: keep the partial files so the download can resume.
            if (isStopped) return@withContext Result.failure()
            Downloads.update(key) { it.copy(status = "failed", error = e.message ?: e.javaClass.simpleName) }
            tmp.deleteRecursively()
            if (runAttemptCount < 2 && e is java.io.IOException) Result.retry() else Result.failure()
        }.also { if (it is Result.Success) tmp.deleteRecursively() }
    }

    private var lastUpdate = 0L
    private suspend fun progress(key: String, title: String, p: Float) {
        val now = System.currentTimeMillis()
        if (now - lastUpdate < 500) return
        lastUpdate = now
        Downloads.update(key) { it.copy(progress = p) }
        setForegroundSafe(key, title, p)
    }

    private suspend fun setForegroundSafe(key: String, title: String, p: Float) {
        val n = Downloads.notification(applicationContext, title, "${(p * 100).toInt()}%", p)
        val nid = key.hashCode()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setForeground(ForegroundInfo(nid, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            else setForeground(ForegroundInfo(nid, n))
        }
    }

    private fun notify(key: String, title: String, text: String, p: Float?) {
        runCatching {
            applicationContext.getSystemService(NotificationManager::class.java)
                .notify(key.hashCode() + 1, Downloads.notification(applicationContext, title, text, p))
        }
    }

    /** Downloads [url] in ranged 5 MB pieces (YouTube throttles single large requests). */
    private suspend fun fetch(url: String, dest: File, onProgress: suspend (Float) -> Unit) {
        val total = Uri.parse(url).getQueryParameter("clen")?.toLongOrNull()
        // Resume: continue after the bytes already on disk.
        val already = if (total != null && dest.exists()) dest.length().coerceAtMost(total) else 0L
        if (total != null && already == total) { onProgress(1f); return }
        java.io.FileOutputStream(dest, already > 0).use { out ->
            if (total == null) {
                (com.vitube.app.data.Cellular.clientFor(url) ?: client).newCall(Request.Builder().url(url).header("User-Agent", com.vitube.app.data.PlayerFallback.userAgentFor(url) ?: NetworkDownloader.USER_AGENT).build()).execute().use { res ->
                    if (!res.isSuccessful) error("HTTP ${res.code}")
                    res.body.byteStream().copyTo(out)
                }
                onProgress(1f)
                return
            }
            var pos = already
            val chunk = 5L * 1024 * 1024
            while (pos < total) {
                val end = minOf(total, pos + chunk) - 1
                val req = Request.Builder().url("$url&range=$pos-$end").header("User-Agent", com.vitube.app.data.PlayerFallback.userAgentFor(url) ?: NetworkDownloader.USER_AGENT).build()
                (com.vitube.app.data.Cellular.clientFor(url) ?: client).newCall(req).execute().use { res ->
                    if (!res.isSuccessful) throw java.io.IOException("HTTP ${res.code}")
                    val bytes = res.body.bytes()
                    if (bytes.isEmpty()) throw java.io.IOException("Empty response")
                    out.write(bytes)
                    pos += bytes.size
                }
                onProgress(pos.toFloat() / total)
                if (isStopped) throw java.util.concurrent.CancellationException("Cancelled")
            }
        }
    }
}
