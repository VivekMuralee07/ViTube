package com.vitube.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.vitube.app.data.Feed
import com.vitube.app.data.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Home-screen widget: the video to continue watching and the two latest uploads from your subscriptions. */
class HomeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        /** Redraws every ViTube widget. Cheap to call often: it does nothing if no widget is placed. */
        fun update(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HomeWidget::class.java))
            if (ids.isEmpty()) return
            val lib = ViTubeApp.instance.library.data
            // Continue watching: newest unfinished video in the history.
            val cw = lib.history.asSequence().map { it.video }.distinctBy { it.id }.firstNotNullOfOrNull { v ->
                lib.progress[v.id]?.takeIf { p -> p.durationMs > 0 && p.positionMs > p.durationMs * 0.03 && p.positionMs < p.durationMs * 0.92 }?.let { v to (p(it.positionMs, it.durationMs)) }
            }
            val watched = lib.history.map { it.video.id }.toSet()
            val latest = Feed.items.value.orEmpty().filter { !it.isShort && it.id !in watched }.sortedByDescending { it.uploadedAt ?: 0 }.take(2)

            fun open(v: Video?, code: Int): PendingIntent {
                val intent = if (v == null) Intent(context, MainActivity::class.java)
                else Intent(Intent.ACTION_VIEW, Uri.parse(v.url)).setPackage(context.packageName)
                return PendingIntent.getActivity(context, code, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            }

            fun views(bitmaps: Map<String, Bitmap> = emptyMap()) = RemoteViews(context.packageName, R.layout.widget_home).apply {
                setOnClickPendingIntent(R.id.h_header, open(null, 100))
                if (cw != null) {
                    val (v, pct) = cw
                    setTextViewText(R.id.h_cw_title, v.title)
                    setTextViewText(R.id.h_cw_channel, v.channelName)
                    setProgressBar(R.id.h_cw_progress, 100, pct, false)
                    setViewVisibility(R.id.h_cw_progress, View.VISIBLE)
                    bitmaps[v.id]?.let { setImageViewBitmap(R.id.h_cw_thumb, it) }
                    setOnClickPendingIntent(R.id.h_cw, open(v, 101))
                } else {
                    setTextViewText(R.id.h_cw_title, "Nothing to continue yet")
                    setTextViewText(R.id.h_cw_channel, "Open ViTube")
                    setViewVisibility(R.id.h_cw_progress, View.GONE)
                    setOnClickPendingIntent(R.id.h_cw, open(null, 101))
                }
                val rows = listOf(Triple(R.id.h_l1, R.id.h_l1_thumb, R.id.h_l1_title), Triple(R.id.h_l2, R.id.h_l2_thumb, R.id.h_l2_title))
                setViewVisibility(R.id.h_latest_label, if (latest.isEmpty()) View.GONE else View.VISIBLE)
                rows.forEachIndexed { i, (row, thumb, title) ->
                    val v = latest.getOrNull(i)
                    if (v == null) { setViewVisibility(row, View.GONE); return@forEachIndexed }
                    setViewVisibility(row, View.VISIBLE)
                    setTextViewText(title, "${v.title}\n${v.channelName}")
                    bitmaps[v.id]?.let { setImageViewBitmap(thumb, it) }
                    setOnClickPendingIntent(row, open(v, 102 + i))
                }
            }
            manager.updateAppWidget(ids, views())
            // Thumbnails load in the background, then the widget is redrawn with them.
            scope.launch {
                val wanted = listOfNotNull(cw?.first) + latest
                val bitmaps = wanted.mapNotNull { v -> thumb(context, v)?.let { v.id to it } }.toMap()
                if (bitmaps.isNotEmpty()) manager.updateAppWidget(ids, views(bitmaps))
            }
        }

        private fun p(pos: Long, dur: Long) = ((pos * 100) / dur.coerceAtLeast(1)).toInt().coerceIn(0, 100)

        private suspend fun thumb(context: Context, v: Video): Bitmap? = runCatching {
            val req = coil3.request.ImageRequest.Builder(context).data("https://i.ytimg.com/vi/${v.id}/mqdefault.jpg").build()
            val img = (coil3.SingletonImageLoader.get(context).execute(req) as? coil3.request.SuccessResult)?.image ?: return null
            val b = Bitmap.createBitmap(img.width.coerceAtLeast(1), img.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            img.draw(android.graphics.Canvas(b))
            Bitmap.createScaledBitmap(b, 256, 144, true)
        }.getOrNull()
    }
}
