package com.vitube.app.ui

import androidx.compose.ui.text.withStyle
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vitube.app.ViTubeApp
import com.vitube.app.data.ThemeMode
import com.vitube.app.ui.theme.BrandGradient

/** Topics people can pick on first launch; they show up as chips on Home. */
val TOPIC_CHOICES = listOf(
    "Music", "Gaming", "News", "Cricket", "Football", "Movies", "Comedy", "Tech", "Science", "Cooking",
    "Travel", "Fitness", "Cars", "Podcasts", "Learning", "Anime", "Fashion", "Finance",
)

object Onboarding {
    private fun prefs(context: Context) = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    fun done(context: Context) = prefs(context).getBoolean("onboarded", false) ||
        ViTubeApp.instance.library.data.subscriptions.isNotEmpty() // existing users skip it
    fun finish(context: Context, topics: Set<String>) = prefs(context).edit().putBoolean("onboarded", true).putStringSet("topics", topics).apply()
    fun topics(context: Context): Set<String> = prefs(context).getStringSet("topics", emptySet()).orEmpty()
}

/** First launch: choose a theme, import subscriptions, pick a few topics. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(onImport: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val settings by ViTubeApp.instance.settings.state.collectAsStateWithLifecycle()
    var step by remember { mutableIntStateOf(0) }
    var topics by remember { mutableStateOf(setOf<String>()) }
    fun finish() { Onboarding.finish(context, topics); onDone() }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.fillMaxWidth().height(320.dp).background(Brush.verticalGradient(listOf(BrandGradient[0].copy(alpha = 0.35f), Color.Transparent))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.vitube.app.R.drawable.logo_mark), null, Modifier.size(36.dp))
                Text(androidx.compose.ui.text.buildAnnotatedString { append("Vi"); withStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFFFF3B47))) { append("Tube") } }, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 10.dp).weight(1f))
                TextButton(onClick = { finish() }) { Text("Skip") }
            }
            // step dots
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) { i -> Box(Modifier.height(6.dp).width(if (i == step) 28.dp else 10.dp).clip(CircleShape).background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)) }
            }
            AnimatedContent(step, label = "onboarding", modifier = Modifier.weight(1f).padding(top = 28.dp)) { s ->
                Column {
                    when (s) {
                        0 -> {
                            Text("Your videos.\nNo ads. No tracking.", style = MaterialTheme.typography.headlineLarge)
                            Text("Pick how ViTube looks. You can change it any time in Settings.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                ThemeMode.entries.forEach { m ->
                                    val sel = settings.theme == m
                                    Surface(
                                        onClick = { ViTubeApp.instance.settings.update { it.copy(theme = m) } }, shape = RoundedCornerShape(20.dp),
                                        color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Column(Modifier.padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(when (m) { ThemeMode.SYSTEM -> Icons.Default.SettingsBrightness; ThemeMode.LIGHT -> Icons.Default.LightMode; ThemeMode.DARK -> Icons.Default.DarkMode }, null, Modifier.size(28.dp))
                                            Text(m.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                                        }
                                    }
                                }
                            }
                        }
                        1 -> {
                            Text("Bring your subscriptions", style = MaterialTheme.typography.headlineLarge)
                            Text(
                                "Import them from Google Takeout (or NewPipe, FreeTube, Invidious, OPML) and your feed is ready. Nothing is sent anywhere: it stays on this phone.",
                                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
                            )
                            Button(onClick = { Onboarding.finish(context, topics); onImport() }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                                Icon(Icons.Default.Upload, null); Text("  Import subscriptions")
                            }
                            OutlinedButton(onClick = { step = 2 }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).height(56.dp)) { Text("Later") }
                        }
                        else -> {
                            Text("What do you like?", style = MaterialTheme.typography.headlineLarge)
                            Text("Pick a few topics. They appear as shortcuts on Home.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 20.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                TOPIC_CHOICES.forEach { t ->
                                    FilterChip(t in topics, { topics = if (t in topics) topics - t else topics + t }, { Text(t) }, shape = RoundedCornerShape(50))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { if (step < 2) step++ else finish() },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(if (step < 2) "Continue" else "Start watching", textAlign = TextAlign.Center) }
        }
    }
}
