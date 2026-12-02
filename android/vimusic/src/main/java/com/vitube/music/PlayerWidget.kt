package com.vitube.music

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.vitube.music.data.Music
import com.vitube.music.player.MusicPlayer
import com.vitube.music.ui.ArtColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Home-screen widget: the song's artwork and colours, title, artist and previous / play-pause / next. */
class PlayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in setOf(TOGGLE, NEXT, PREV)) return
        MusicPlayer.init(context)
        if (MusicPlayer.state.value.current == null) {
            // Nothing queued yet: open the app.
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        when (action) {
            TOGGLE -> MusicPlayer.togglePlay()
            NEXT -> MusicPlayer.next()
            PREV -> MusicPlayer.previous()
        }
    }

    companion object {
        private const val TOGGLE = "com.vitube.music.widget.TOGGLE"
        private const val NEXT = "com.vitube.music.widget.NEXT"
        private const val PREV = "com.vitube.music.widget.PREV"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        /** Redraws every ViMusic widget with what is playing now. */
        fun update(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidget::class.java))
            if (ids.isEmpty()) return
            val song = MusicPlayer.state.value.current
            val playing = MusicPlayer.playing.value
            fun action(a: String, code: Int) = PendingIntent.getBroadcast(
                context, code, Intent(context, PlayerWidget::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val open = PendingIntent.getActivity(
                context, 10, Intent(context, MainActivity::class.java).putExtra("nowPlaying", song != null).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            fun views() = RemoteViews(context.packageName, R.layout.widget_player).apply {
                setTextViewText(R.id.w_title, song?.title?.ifBlank { null } ?: "ViMusic")
                setTextViewText(R.id.w_artist, song?.let { Music.artist(it) } ?: "Tap to start listening")
                setImageViewResource(R.id.w_play, if (playing) R.drawable.w_pause else R.drawable.w_play)
                // Nothing playing yet: the buttons open the app.
                setOnClickPendingIntent(R.id.w_play, if (song == null) open else action(TOGGLE, 1))
                setOnClickPendingIntent(R.id.w_next, if (song == null) open else action(NEXT, 2))
                setOnClickPendingIntent(R.id.w_prev, if (song == null) open else action(PREV, 3))
                setOnClickPendingIntent(R.id.w_root, open)
                setOnClickPendingIntent(R.id.w_art, open)
            }
            manager.updateAppWidget(ids, views())
            if (song == null) return
            // Artwork and its colour load in the background, then the widget is redrawn with them.
            scope.launch {
                val art = ArtColors.loadSmall(context, "https://i.ytimg.com/vi/${song.id}/hqdefault.jpg", 240)
                val color = ArtColors.of(context, song)
                if (MusicPlayer.state.value.current?.id != song.id) return@launch
                val v = views()
                art?.let { v.setImageViewBitmap(R.id.w_art, it) }
                color?.let {
                    val hsv = FloatArray(3).also { a -> android.graphics.Color.colorToHSV(it, a) }
                    hsv[2] = hsv[2] * 0.55f // darker, so white text stays readable
                    v.setInt(R.id.w_bg, "setColorFilter", android.graphics.Color.HSVToColor(hsv))
                }
                manager.updateAppWidget(ids, v)
            }
        }
    }
}
