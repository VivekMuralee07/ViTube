package com.vitube.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.ui.LocalSnackbar
import com.vitube.app.ui.ViMusic

private val MusicGradient = listOf(Color(0xFFEC4899), Color(0xFFF97316))

/** Music now lives in the separate ViMusic app; this tab opens it (or offers the download). */
@Composable
fun MusicScreen() {
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val lib by ViTubeApp.instance.library.state.collectAsStateWithLifecycle()
    var installed by remember { mutableStateOf(ViMusic.installed(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { installed = ViMusic.installed(context) }
    val musicLists = lib.playlists.filter { it.music && it.videos.isNotEmpty() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.padding(top = 32.dp).size(96.dp).clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(MusicGradient)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.MusicNote, null, Modifier.size(56.dp), tint = Color.White)
        }
        Text("ViMusic", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Music has its own app now: a full player with seek, ±10 s, shuffle, repeat, queue, background play, " +
                "offline downloads, sleep timer and as many playlists as you like.\n\n" +
                "In ViTube, tap ⋮ → “Play as music” on any song, or the “Play in ViMusic” banner on a music video.",
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (installed) {
            Button(onClick = { ViMusic.open(context) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.AutoMirrored.Filled.OpenInNew, null); Text("  Open ViMusic") }
            if (musicLists.isNotEmpty()) FilledTonalButton(
                onClick = {
                    if (ViMusic.sendPlaylists(context, musicLists.map { ViMusic.SharedPlaylist(it.title, it.videos) })) snackbar("Sent ${musicLists.size} music playlists to ViMusic")
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Icon(Icons.AutoMirrored.Filled.QueueMusic, null); Text("  Copy my ${musicLists.size} music playlists to ViMusic") }
        } else {
            Button(onClick = { ViMusic.openDownloadPage(context) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Download, null); Text("  Get ViMusic") }
            Text(
                "Download ViMusic-….apk from the same release page as ViTube and install it. Both apps update themselves.",
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
