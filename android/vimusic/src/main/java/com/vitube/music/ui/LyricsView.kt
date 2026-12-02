package com.vitube.music.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vitube.app.data.Video
import com.vitube.music.data.Lyrics
import com.vitube.music.data.SongLyrics
import com.vitube.music.player.MusicPlayer

/** Lyrics of [song]: synced lines follow the music (tap a line to jump there), otherwise plain text. */
@Composable
fun LyricsView(song: Video, position: Long, modifier: Modifier = Modifier, big: Boolean = false) {
    val context = LocalContext.current
    var lyrics by remember(song.id) { mutableStateOf<SongLyrics?>(Lyrics.cached(song.id)) }
    var loading by remember(song.id) { mutableStateOf(lyrics == null) }
    LaunchedEffect(song.id) {
        if (lyrics == null) {
            lyrics = Lyrics.get(song)
            loading = false
        }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        val l = lyrics
        when {
            loading -> CircularProgressIndicator()
            l == null || l.isEmpty -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No lyrics found for this song", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = {
                    val (artist, title) = Lyrics.guess(song)
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode("$title $artist lyrics")))) }
                }) { Icon(Icons.Default.Search, null); Text(" Search the web") }
            }
            l.synced.isNotEmpty() -> SyncedLyrics(l, position, big)
            else -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(l.plain.orEmpty(), style = MaterialTheme.typography.titleMedium.copy(lineHeight = 30.sp), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Footer(l, synced = false)
            }
        }
    }
}

@Composable
private fun SyncedLyrics(l: SongLyrics, position: Long, big: Boolean) {
    val lines = l.synced
    val list = rememberLazyListState()
    // Show each line slightly early so it is on screen when it is sung.
    val current = lines.indexOfLast { it.timeMs <= position + 300 }
    LaunchedEffect(current) {
        if (current >= 0 && !list.isScrollInProgress) list.animateScrollToItem((current - 2).coerceAtLeast(0))
    }
    LazyColumn(state = list, contentPadding = PaddingValues(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        itemsIndexed(lines) { i, line ->
            val active = i == current
            // The line being sung is bigger and glows; sung lines fade.
            val scale by androidx.compose.animation.core.animateFloatAsState(if (active && big) 1.08f else 1f, label = "line")
            val base = if (big) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall
            // Neon style: karaoke highlight in glowing cyan.
            val neon = LocalStyle.current == com.vitube.music.data.Style.NEON
            val glow = if (neon) Color(0xFF00F0FF) else Color.White
            Text(
                line.text.ifBlank { "♪" },
                style = if (active && (big || neon)) base.copy(shadow = androidx.compose.ui.graphics.Shadow(glow.copy(alpha = if (neon) 0.9f else 0.6f), blurRadius = if (neon) 30f else 24f)) else base,
                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = if (active && neon) Color(0xFF00F0FF) else if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = if (i < current) 0.35f else 0.5f),
                modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
                    .clickable { MusicPlayer.seekTo(line.timeMs) }.padding(vertical = 2.dp),
            )
        }
        item { Footer(l, synced = true) }
    }
}

@Composable
private fun Footer(l: SongLyrics, synced: Boolean) {
    Text(
        (if (synced) "Tap a line to jump to it · " else "") + "Lyrics from ${l.source}",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
    )
}
