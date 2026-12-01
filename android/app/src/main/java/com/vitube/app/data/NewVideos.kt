package com.vitube.app.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vitube.app.MainActivity
import com.vitube.app.R
import com.vitube.app.ViTubeApp
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The notification bell: every hour or so, checks the channels you turned the bell on for and
 * posts a notification for each new upload. Runs on the phone; nothing is registered with YouTube.
 */
object NewVideos {
    private const val CHANNEL = "new_videos"
    private const val WORK = "new-videos"

    fun schedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        if (ViTubeApp.instance.library.data.subscriptions.none { it.notify }) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val req = PeriodicWorkRequestBuilder<NewVideosWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "New videos", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    fun notify(context: Context, v: Video) {
        ensureChannel(context)
        val open = PendingIntent.getActivity(
            context, v.id.hashCode(),
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(v.url)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(v.channelName.ifBlank { "New video" })
            .setContentText(v.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(v.title))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(v.id.hashCode(), n) }
    }
}

class NewVideosWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val lib = ViTubeApp.instance.library
        val belled = lib.data.subscriptions.filter { it.notify }
        if (belled.isEmpty()) return Result.success()
        // Remember the newest upload time we've seen per channel (first run only records it).
        val stateFile = File(applicationContext.filesDir, "bell-state.json")
        val seen = runCatching { json.decodeFromString<Map<String, Long>>(stateFile.readText()) }.getOrDefault(emptyMap()).toMutableMap()
        for (ch in belled) {
            val uploads = runCatching { YouTube.latestUploads(ch) }.getOrNull() ?: continue
            val newest = uploads.mapNotNull { it.uploadedAt }.maxOrNull() ?: continue
            val last = seen[ch.id]
            if (last != null) {
                uploads.filter { (it.uploadedAt ?: 0) > last && !it.isShort }.take(3).forEach { NewVideos.notify(applicationContext, it.copy(channelName = it.channelName.ifBlank { ch.name })) }
            }
            seen[ch.id] = maxOf(newest, last ?: 0)
        }
        runCatching { stateFile.writeText(json.encodeToString<Map<String, Long>>(seen)) }
        return Result.success()
    }
}
