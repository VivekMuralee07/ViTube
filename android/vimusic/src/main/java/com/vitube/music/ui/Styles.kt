package com.vitube.music.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vitube.app.data.Video
import com.vitube.app.ui.components.Fmt
import com.vitube.music.data.Music
import com.vitube.music.data.Style
import com.vitube.music.player.MusicPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

const val BANDS = 32

// ───────── audio levels (for the visualizer and the cassette VU meter) ─────────

/** Live loudness per frequency band from the music being played (Android's Visualizer effect). */
object AudioLevels {
    private val _bands = MutableStateFlow(FloatArray(BANDS))
    val bands: StateFlow<FloatArray> = _bands
    private var viz: Visualizer? = null
    private var users = 0
    private val smooth = FloatArray(BANDS)

    /** Starts listening to [session]. Returns false when the phone refuses (then the visualizer is simulated). */
    fun start(session: Int): Boolean {
        users++
        if (viz != null) return true
        return runCatching {
            val v = Visualizer(session)
            v.captureSize = Visualizer.getCaptureSizeRange()[1]
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(visualizer: Visualizer, waveform: ByteArray, samplingRate: Int) {}
                override fun onFftDataCapture(visualizer: Visualizer, fft: ByteArray, samplingRate: Int) = publish(fft)
            }, Visualizer.getMaxCaptureRate() / 2, false, true)
            v.enabled = true
            viz = v
        }.isSuccess
    }

    fun stop() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        runCatching { viz?.enabled = false; viz?.release() }
        viz = null
    }

    /** FFT → 32 bands on a logarithmic frequency scale, smoothed, 0..1. */
    private fun publish(fft: ByteArray) {
        val n = fft.size / 2
        val out = FloatArray(BANDS)
        for (b in 0 until BANDS) {
            val lo = (Math.pow(n.toDouble(), b.toDouble() / BANDS)).toInt().coerceIn(1, n - 1)
            val hi = (Math.pow(n.toDouble(), (b + 1).toDouble() / BANDS)).toInt().coerceIn(lo + 1, n)
            var sum = 0f
            for (k in lo until hi) {
                val re = fft[2 * k].toFloat(); val im = fft[2 * k + 1].toFloat()
                sum += sqrt(re * re + im * im)
            }
            val mag = sum / (hi - lo)
            val db = (20 * ln((mag + 1f).toDouble()) / ln(10.0)).toFloat() // 0..~42
            val v = (db / 40f).coerceIn(0f, 1f)
            smooth[b] = if (v > smooth[b]) v else smooth[b] * 0.82f + v * 0.18f
            out[b] = smooth[b]
        }
        _bands.value = out
    }
}

/**
 * Levels for the visualizer: the real audio when [real] is on and the microphone permission is
 * granted, otherwise a lively simulation that follows play / pause.
 */
@Composable
fun rememberLevels(playing: Boolean, real: Boolean): FloatArray {
    val context = LocalContext.current
    val granted = real && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var useReal by remember(granted) { mutableStateOf(granted) }
    if (useReal) {
        DisposableEffect(Unit) {
            if (!AudioLevels.start(MusicPlayer.audioSessionId)) useReal = false
            onDispose { AudioLevels.stop() }
        }
        val b by AudioLevels.bands.collectAsState()
        return if (playing) b else FloatArray(BANDS) { b[it] * 0.3f }
    }
    var sim by remember { mutableStateOf(FloatArray(BANDS)) }
    LaunchedEffect(playing) {
        val start = System.nanoTime()
        val current = sim.copyOf()
        while (true) {
            withFrameNanos { t ->
                val s = (t - start) / 1e9f
                for (i in 0 until BANDS) {
                    val target = if (!playing) 0.05f else {
                        val beat = (0.5f + 0.5f * sin(s * 2f * PI.toFloat() * 1.9f)).let { it * it }
                        val wave = 0.32f + 0.22f * sin(s * (2.1f + i * 0.37f) + i) + 0.18f * sin(s * (5.3f + i * 0.11f) + i * 2.3f)
                        ((wave + beat * 0.28f * (1f - i / BANDS.toFloat())) * (1.05f - i / (BANDS * 1.6f))).coerceIn(0.05f, 1f)
                    }
                    current[i] += (target - current[i]) * 0.25f
                }
                sim = current.copyOf()
            }
        }
    }
    return sim
}


// ───────── backgrounds ─────────

/** Fine grain for the Vinyl look (generated once). */
private val grainBitmap: ImageBitmap by lazy {
    val size = 160
    val rnd = java.util.Random(7)
    val px = IntArray(size * size) { val a = rnd.nextInt(28); (a shl 24) or 0xFFFFFF.and(if (rnd.nextBoolean()) 0xFFFFFF else 0x000000) }
    android.graphics.Bitmap.createBitmap(px, size, size, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Full-screen background of Now Playing in each style. */
@Composable
fun StyleBackground(style: Style, song: Video?, art: Color, levels: FloatArray?) {
    when (style) {
        Style.VINYL -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(Color(0xFF4A2F1D), art, 0.25f), Color(0xFF2A1A10), Color(0xFF140D08))))) {
            Box(Modifier.fillMaxSize().background(ShaderBrush(ImageShader(grainBitmap, TileMode.Repeated, TileMode.Repeated))))
        }
        Style.CASSETTE -> Box(Modifier.fillMaxSize().background(Color(0xFF241812))) {
            // 70s stripes across the top
            Column(Modifier.fillMaxWidth().padding(top = 90.dp)) {
                listOf(Color(0xFFF2B33D), Color(0xFFE8792B), Color(0xFFC94A23), Color(0xFF7A2E1C)).forEach { c ->
                    Box(Modifier.fillMaxWidth().height(10.dp).background(c.copy(alpha = 0.55f)))
                }
            }
            Box(Modifier.fillMaxSize().background(ShaderBrush(ImageShader(grainBitmap, TileMode.Repeated, TileMode.Repeated))))
        }
        Style.NEON -> NeonGrid(Modifier.fillMaxSize())
        Style.PAPER -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        Style.GLASS -> GlassBlobs(art, Modifier.fillMaxSize())
        Style.VISUALIZER -> {
            val avg = levels?.average()?.toFloat() ?: 0f
            val glow by animateFloatAsState(avg, tween(120), label = "glow")
            Box(Modifier.fillMaxSize().background(Color(0xFF07070B)))
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    Brush.radialGradient(listOf(art.copy(alpha = 0.25f + glow * 0.45f), Color.Transparent), center = Offset(size.width / 2, size.height * 0.38f), radius = size.width * (0.6f + glow * 0.5f)),
                    radius = size.width * (0.6f + glow * 0.5f), center = Offset(size.width / 2, size.height * 0.38f),
                )
            }
        }
        Style.CLASSIC -> {
            Box(Modifier.fillMaxSize().background(Color.Black))
            if (song != null && Build.VERSION.SDK_INT >= 31) Artwork(song, Modifier.fillMaxSize().blur(80.dp).graphicsLayer { alpha = 0.55f }, corner = 0.dp)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(lerp(art, Color.Black, 0.15f).copy(alpha = 0.85f), lerp(art, Color.Black, 0.55f).copy(alpha = 0.9f), Color.Black.copy(alpha = 0.95f)))))
        }
    }
}

/** Synthwave horizon: a glowing sun and a perspective grid rolling towards you. */
@Composable
fun NeonGrid(modifier: Modifier) {
    val t by rememberInfiniteTransition(label = "grid").animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "t")
    Canvas(modifier) {
        val horizon = size.height * 0.62f
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0D0221), Color(0xFF2A0845), Color(0xFF6A0D52)), endY = horizon))
        drawRect(Color(0xFF0D0221), topLeft = Offset(0f, horizon), size = Size(size.width, size.height - horizon))
        // sun with stripes
        val sunR = size.width * 0.28f
        val sunC = Offset(size.width / 2, horizon - sunR * 0.35f)
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFD319), Color(0xFFFF2E97)), startY = sunC.y - sunR, endY = sunC.y + sunR), sunR, sunC, alpha = 0.55f)
        for (k in 0 until 6) {
            val y = sunC.y + sunR * (0.15f + k * 0.15f)
            drawRect(Color(0xFF2A0845), Offset(sunC.x - sunR, y), Size(sunR * 2, 3f + k * 2f))
        }
        val vp = Offset(size.width / 2, horizon)
        val line = Color(0xFFFF2E97)
        // vertical lines converging to the vanishing point
        for (i in -10..10) {
            val x = size.width / 2 + i * size.width * 0.16f
            drawLine(line.copy(alpha = 0.55f), vp, Offset(x * 1f + (x - size.width / 2) * 2.2f, size.height), 2f)
        }
        // horizontal lines moving towards you
        for (j in 0 until 14) {
            val p = ((j + t) / 14f)
            val y = horizon + (size.height - horizon) * p * p
            drawLine(line.copy(alpha = 0.25f + 0.6f * p), Offset(0f, y), Offset(size.width, y), 2f + 2f * p)
        }
        drawLine(Color(0xFF00F0FF).copy(alpha = 0.8f), Offset(0f, horizon), Offset(size.width, horizon), 3f)
    }
}

/** Soft colour blobs drifting behind frosted glass. */
@Composable
fun GlassBlobs(art: Color, modifier: Modifier) {
    val t by rememberInfiniteTransition(label = "blobs").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    val c2 = lerp(art, Color(0xFF00C2FF), 0.55f)
    val c3 = lerp(art, Color(0xFFFF4FD8), 0.55f)
    Canvas(modifier.background(Color(0xFF0A0A12))) {
        fun blob(c: Color, cx: Float, cy: Float, r: Float) = drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.75f), Color.Transparent), Offset(cx, cy), r), r, Offset(cx, cy))
        blob(art, size.width * (0.3f + 0.15f * cos(t)), size.height * (0.25f + 0.08f * sin(t)), size.width * 0.75f)
        blob(c2, size.width * (0.75f + 0.12f * sin(t * 1.3f)), size.height * (0.45f + 0.1f * cos(t)), size.width * 0.7f)
        blob(c3, size.width * (0.4f + 0.18f * sin(t * 0.7f)), size.height * (0.78f + 0.06f * cos(t * 1.7f)), size.width * 0.8f)
        drawRect(Color.Black.copy(alpha = 0.25f))
    }
}

// ───────── artwork stages ─────────

/** The big artwork area of Now Playing in each style. */
@Composable
fun StyleStage(style: Style, song: Video, artModifier: Modifier, playing: Boolean, position: Long, duration: Long, levels: FloatArray?, art: Color, onSeek: (Long) -> Unit) {
    when (style) {
        Style.VINYL -> VinylStage(song, artModifier, playing, position, duration, onSeek)
        Style.CASSETTE -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            CassetteStage(song, artModifier, playing, position, duration)
            VuMeter(levels ?: FloatArray(BANDS), Modifier.fillMaxWidth().padding(top = 16.dp, start = 6.dp, end = 6.dp))
        }
        Style.NEON -> NeonStage(song, artModifier)
        Style.PAPER -> PaperStage(song, artModifier)
        Style.VISUALIZER -> VisualizerStage(song, artModifier, levels ?: FloatArray(BANDS), art)
        else -> Artwork(song, artModifier.fillMaxSize(), corner = 24.dp, hq = true)
    }
}

/** Spinning record with the artwork as its label; drag the record to scrub, like moving the needle. */
@Composable
private fun VinylStage(song: Video, artModifier: Modifier, playing: Boolean, position: Long, duration: Long, onSeek: (Long) -> Unit) {
    var angle by remember { mutableFloatStateOf(0f) }
    var scrubbing by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(playing, scrubbing) {
        if (!playing || scrubbing != null) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { t -> if (last != 0L) angle = (angle + (t - last) / 1e9f * 198f) % 360f; last = t } // 33⅓ rpm
    }
    val arm by animateFloatAsState(if (playing) 1f else 0f, tween(700), label = "arm")
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().pointerInput(duration) {
                var startAngle = 0f
                var startPos = 0L
                detectDragGestures(
                    onDragStart = { o ->
                        startAngle = Math.toDegrees(atan2((o.y - size.height / 2).toDouble(), (o.x - size.width / 2).toDouble())).toFloat()
                        startPos = position; scrubbing = position
                    },
                    onDragEnd = { scrubbing?.let(onSeek); scrubbing = null },
                    onDragCancel = { scrubbing = null },
                ) { change, _ ->
                    change.consume()
                    val a = Math.toDegrees(atan2((change.position.y - size.height / 2).toDouble(), (change.position.x - size.width / 2).toDouble())).toFloat()
                    var d = a - startAngle
                    if (d > 180) d -= 360; if (d < -180) d += 360
                    startAngle = a
                    angle = (angle + d) % 360f
                    // one full turn = 30 seconds
                    val p = ((scrubbing ?: startPos) + (d / 360f * 30_000).toLong()).coerceIn(0, maxOf(0L, duration))
                    scrubbing = p
                }
            },
        ) {
            // the record
            Canvas(Modifier.fillMaxSize().padding(8.dp).shadow(18.dp, CircleShape)) {
                val r = size.minDimension / 2
                drawCircle(Color(0xFF0E0E0E), r)
                var g = r * 0.4f
                while (g < r * 0.97f) { drawCircle(Color.White.copy(alpha = 0.045f), g, style = Stroke(1f)); g += 5f }
                drawCircle(Color.White.copy(alpha = 0.08f), r * 0.985f, style = Stroke(3f))
                // light reflection (doesn't spin)
                rotate(-35f) {
                    drawArc(Brush.sweepGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.12f), Color.Transparent, Color.Transparent, Color.White.copy(alpha = 0.08f), Color.Transparent)), 0f, 360f, true)
                }
            }
            // label = artwork, spinning
            Box(Modifier.align(Alignment.Center).fillMaxSize(0.38f).graphicsLayer { rotationZ = angle }.clip(CircleShape)) {
                Artwork(song, artModifier.fillMaxSize(), corner = 200.dp)
            }
            Box(Modifier.align(Alignment.Center).size(10.dp).clip(CircleShape).background(Color(0xFFD9D9D9)))
            // tonearm
            Canvas(Modifier.fillMaxSize()) {
                val pivot = Offset(size.width * 0.9f, size.height * 0.1f)
                drawCircle(Color(0xFF9E9E9E), size.width * 0.05f, pivot)
                drawCircle(Color(0xFF616161), size.width * 0.025f, pivot)
                rotate(degrees = 12f + arm * 20f, pivot = pivot) {
                    val end = Offset(pivot.x - size.width * 0.18f, pivot.y + size.height * 0.62f)
                    drawLine(Color(0xFFCFCFCF), pivot, end, size.width * 0.018f, StrokeCap.Round)
                    drawRoundRect(Color(0xFF2B2B2B), Offset(end.x - size.width * 0.03f, end.y - size.width * 0.01f), Size(size.width * 0.06f, size.width * 0.09f), CornerRadius(6f))
                }
            }
            scrubbing?.let { s ->
                Text(
                    Fmt.duration(s / 1000).ifBlank { "0:00" }, color = Color.White, style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** A cassette with turning reels: the tape moves from the left reel to the right one as the song plays. */
@Composable
private fun CassetteStage(song: Video, artModifier: Modifier, playing: Boolean, position: Long, duration: Long) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { t -> if (last != 0L) angle = (angle + (t - last) / 1e9f * 120f) % 360f; last = t }
    }
    val progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth().aspectRatio(1.58f).shadow(16.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(Brush.verticalGradient(listOf(Color(0xFF3A3A3F), Color(0xFF232327))))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            // screws
            listOf(Offset(w * 0.04f, h * 0.06f), Offset(w * 0.96f, h * 0.06f), Offset(w * 0.04f, h * 0.94f), Offset(w * 0.96f, h * 0.94f)).forEach {
                drawCircle(Color(0xFF8A8A8F), w * 0.014f, it); drawLine(Color(0xFF3A3A3F), it - Offset(w * 0.01f, 0f), it + Offset(w * 0.01f, 0f), 2f)
            }
            // window
            val win = Offset(w * 0.2f, h * 0.48f); val winSize = Size(w * 0.6f, h * 0.3f)
            drawRoundRect(Color(0xFF111114), win, winSize, CornerRadius(h * 0.15f))
            val lc = Offset(w * 0.33f, h * 0.63f); val rc = Offset(w * 0.67f, h * 0.63f)
            val rMin = h * 0.07f; val rMax = h * 0.2f
            val left = rMin + (rMax - rMin) * (1 - progress); val right = rMin + (rMax - rMin) * progress
            drawCircle(Color(0xFF4A2C1A), left, lc); drawCircle(Color(0xFF4A2C1A), right, rc)
            // tape running along the bottom
            drawLine(Color(0xFF4A2C1A), Offset(lc.x, lc.y + left), Offset(rc.x, rc.y + right), 3f)
            // hubs with teeth, turning
            listOf(lc, rc).forEach { c ->
                drawCircle(Color(0xFFEDEDED), rMin * 0.8f, c)
                rotate(angle, c) { for (k in 0 until 6) rotate(k * 60f, c) { drawRect(Color(0xFF2A2A2E), Offset(c.x - rMin * 0.08f, c.y - rMin * 0.7f), Size(rMin * 0.16f, rMin * 0.28f)) } }
                drawCircle(Color(0xFF2A2A2E), rMin * 0.25f, c)
            }
            // bottom trapezoid
            drawRect(Color(0xFF1A1A1D), Offset(w * 0.25f, h * 0.86f), Size(w * 0.5f, h * 0.14f))
        }
        // label with artwork sticker and handwritten title
        Row(
            Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp).fillMaxWidth().fillMaxHeight(0.36f).clip(RoundedCornerShape(6.dp)).background(Color(0xFFF3E7CF)).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(song, artModifier.aspectRatio(1f).fillMaxHeight(), corner = 4.dp)
            Column(Modifier.padding(start = 10.dp)) {
                Text(song.title.ifBlank { "Mixtape" }, fontFamily = FontFamily.Cursive, fontSize = 20.sp, color = Color(0xFF2B1A0E), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("A  ·  " + Music.artist(song), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFF7A4A2A), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** VU meter: two rows of lights (left / right) that bounce with the music. */
@Composable
fun VuMeter(levels: FloatArray, modifier: Modifier = Modifier) {
    val l = levels.take(BANDS / 2).average().toFloat()
    val r = levels.drop(BANDS / 2).average().toFloat() * 1.25f
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("L" to l, "R" to r).forEach { (ch, v) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ch, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color(0xFFF3E7CF), modifier = Modifier.width(14.dp))
                for (i in 0 until 16) {
                    val lit = v * 16 * 1.4f > i
                    val c = when { i >= 13 -> Color(0xFFE5484D); i >= 10 -> Color(0xFFF2B33D); else -> Color(0xFF7BC86C) }
                    Box(Modifier.padding(end = 3.dp).weight(1f).height(8.dp).clip(RoundedCornerShape(2.dp)).background(if (lit) c else c.copy(alpha = 0.15f)))
                }
            }
        }
    }
}

/** Artwork with a glowing neon frame. */
@Composable
private fun NeonStage(song: Video, artModifier: Modifier) {
    val pulse by rememberInfiniteTransition(label = "neon").animateFloat(0.6f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "p")
    Box(
        Modifier.fillMaxSize().padding(16.dp).drawBehind {
            val pink = Color(0xFFFF2E97); val cyan = Color(0xFF00F0FF)
            for (k in 5 downTo 1) {
                drawRoundRect(pink.copy(alpha = 0.07f * pulse * (6 - k)), Offset(-k * 6f, -k * 6f), Size(size.width + k * 12f, size.height + k * 12f), CornerRadius(28f + k * 6f), style = Stroke(6f))
            }
            drawRoundRect(cyan.copy(alpha = 0.9f), Offset(-4f, -4f), Size(size.width + 8f, size.height + 8f), CornerRadius(30f), style = Stroke(3f))
        },
    ) {
        Artwork(song, artModifier.fillMaxSize(), corner = 12.dp, hq = true)
    }
}

/** Artwork like a printed photo: a white border and a gentle tilt. */
@Composable
private fun PaperStage(song: Video, artModifier: Modifier) {
    Box(Modifier.fillMaxSize().padding(18.dp).rotate(-1.5f).shadow(10.dp).background(Color(0xFFFDFCF8)).padding(12.dp)) {
        Artwork(song, artModifier.fillMaxSize(), corner = 0.dp, hq = true)
    }
}

/** Round artwork ringed by bars that move with the music. */
@Composable
fun VisualizerStage(song: Video, artModifier: Modifier, levels: FloatArray, art: Color, scale: Float = 1f) {
    val turn by rememberInfiniteTransition(label = "turn").animateFloat(0f, 360f, infiniteRepeatable(tween(40000, easing = LinearEasing), RepeatMode.Restart), label = "t")
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val base = size.minDimension * 0.31f * scale
            val maxLen = size.minDimension * 0.17f * scale
            val bars = BANDS * 2
            val accent = lerp(art, Color.White, 0.25f)
            for (i in 0 until bars) {
                val band = if (i < BANDS) i else bars - 1 - i // mirrored
                val v = levels.getOrElse(band) { 0f }
                val a = Math.toRadians((i * 360.0 / bars) + turn - 90)
                val start = Offset(c.x + (base * cos(a)).toFloat(), c.y + (base * sin(a)).toFloat())
                val len = maxLen * (0.08f + v)
                val end = Offset(c.x + ((base + len) * cos(a)).toFloat(), c.y + ((base + len) * sin(a)).toFloat())
                drawLine(Brush.linearGradient(listOf(accent, art.copy(alpha = 0.6f)), start, end), start, end, size.minDimension * 0.012f, StrokeCap.Round)
            }
            drawCircle(art.copy(alpha = 0.35f), base * 0.98f, c, style = Stroke(4f))
        }
        Box(Modifier.fillMaxSize(0.56f * scale).clip(CircleShape)) { Artwork(song, artModifier.fillMaxSize(), corner = 400.dp, hq = true) }
    }
}

/** Full-screen visualizer for parties or a phone on a stand (keeps the screen on). */
@Composable
fun FullVisualizer(song: Video, art: Color, levels: FloatArray, onClose: () -> Unit) {
    val view = LocalView.current
    DisposableEffect(Unit) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    androidx.activity.compose.BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = {}), contentAlignment = Alignment.Center) {
        StyleBackground(Style.VISUALIZER, song, art, levels)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) { VisualizerStage(song, Modifier, levels, art, scale = 1.05f) }
            Text(song.title, style = MaterialTheme.typography.headlineSmall, color = Color.White, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            Text(Music.artist(song), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.7f))
        }
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) { Icon(Icons.Default.Close, "Close", tint = Color.White) }
    }
}

// ───────── seek bars ─────────

/** Seek bar in the look of each style (tap or drag to seek). */
@Composable
fun StyledSeekBar(style: Style, position: Long, duration: Long, playing: Boolean, fg: Color, accent: Color, modifier: Modifier = Modifier, onSeek: (Long) -> Unit) {
    if (style == Style.CLASSIC || style == Style.VISUALIZER) return WavySeekBar(position, duration, playing, fg, modifier, onSeek)
    var drag by remember { mutableStateOf<Float?>(null) }
    val fraction = drag ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    Canvas(
        modifier.height(28.dp)
            .pointerInput(duration) { detectTapGestures { o -> if (duration > 0) onSeek((o.x / size.width * duration).toLong().coerceIn(0, duration)) } }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let { if (duration > 0) onSeek((it * duration).toLong()) }; drag = null },
                    onDragCancel = { drag = null },
                ) { change, _ -> change.consume(); drag = (change.position.x / size.width).coerceIn(0f, 1f) }
            },
    ) {
        val mid = size.height / 2
        val x = size.width * fraction
        when (style) {
            Style.NEON -> {
                // laser line with a glow
                drawLine(Color(0xFFFF2E97).copy(alpha = 0.2f), Offset(0f, mid), Offset(size.width, mid), 2f)
                listOf(14f to 0.12f, 8f to 0.3f, 3f to 1f).forEach { (w, a) -> drawLine(Color(0xFFFF2E97).copy(alpha = a), Offset(0f, mid), Offset(x, mid), w, StrokeCap.Round) }
                drawCircle(Color(0xFF00F0FF).copy(alpha = 0.3f), 16f, Offset(x, mid)); drawCircle(Color(0xFF00F0FF), 7f, Offset(x, mid))
            }
            Style.CASSETTE -> {
                drawRect(fg.copy(alpha = 0.2f), Offset(0f, mid - 4f), Size(size.width, 8f))
                drawRect(accent, Offset(0f, mid - 4f), Size(x, 8f))
                drawRect(fg, Offset(x - 5f, mid - 12f), Size(10f, 24f))
            }
            Style.PAPER -> {
                drawLine(fg.copy(alpha = 0.25f), Offset(0f, mid), Offset(size.width, mid), 1.5f)
                drawLine(fg, Offset(0f, mid), Offset(x, mid), 2.5f)
                drawLine(fg, Offset(x, mid - 10f), Offset(x, mid + 10f), 3f)
            }
            Style.GLASS -> {
                drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(0f, mid - 9f), Size(size.width, 18f), CornerRadius(9f))
                drawRoundRect(Color.White.copy(alpha = 0.9f), Offset(0f, mid - 9f), Size(x.coerceAtLeast(18f), 18f), CornerRadius(9f))
            }
            else -> { // VINYL
                drawLine(fg.copy(alpha = 0.3f), Offset(0f, mid), Offset(size.width, mid), 3f, StrokeCap.Round)
                drawLine(accent, Offset(0f, mid), Offset(x, mid), 3f, StrokeCap.Round)
                drawCircle(accent, 9f, Offset(x, mid))
            }
        }
    }
}

// ───────── cassette keys ─────────

/** Chunky deck keys that press down with a click. */
@Composable
fun CassetteKeys(playing: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DeckKey(Icons.Default.SkipPrevious, "Previous", Modifier.weight(1f)) { MusicPlayer.previous() }
        DeckKey(Icons.Default.FastRewind, "Back 10 seconds", Modifier.weight(1f)) { MusicPlayer.seekBy(-10_000) }
        DeckKey(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", Modifier.weight(1.4f), main = true) { MusicPlayer.togglePlay() }
        DeckKey(Icons.Default.FastForward, "Forward 10 seconds", Modifier.weight(1f)) { MusicPlayer.seekBy(10_000) }
        DeckKey(Icons.Default.SkipNext, "Next", Modifier.weight(1f)) { MusicPlayer.next() }
    }
}

@Composable
private fun DeckKey(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, main: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val depth by animateFloatAsState(if (pressed) 1f else 0f, tween(60), label = "key")
    Box(
        modifier.height(64.dp).offset(y = (depth * 4).dp)
            .shadow(((1 - depth) * 6).dp, RoundedCornerShape(6.dp))
            .clip(RoundedCornerShape(6.dp))
            .background(Brush.verticalGradient(if (main) listOf(Color(0xFFF28A3C), Color(0xFFC9581E)) else listOf(Color(0xFFE8E2D6), Color(0xFFB9B0A0))))
            .border(1.dp, Color.Black.copy(alpha = 0.25f), RoundedCornerShape(6.dp))
            .clickable(interactionSource = source, indication = null) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onClick() },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = if (main) Color.White else Color(0xFF2B1A0E), modifier = Modifier.size(28.dp)) }
}

// ───────── style previews (Settings) ─────────

/** Small illustrated card for the style picker. */
@Composable
fun StylePreview(style: Style, modifier: Modifier) {
    val art = Brand[0]
    Box(modifier) {
        when (style) {
            Style.CLASSIC -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.verticalGradient(listOf(Color(0xFF8B2C5A), Color.Black)))
                drawRoundRect(Brush.linearGradient(Brand), Offset(size.width * 0.2f, size.height * 0.15f), Size(size.width * 0.6f, size.width * 0.6f), CornerRadius(14f))
                val y = size.height * 0.8f
                var x = size.width * 0.12f
                while (x < size.width * 0.6f) { drawLine(Color.White, Offset(x, y + 4 * sin(x / 6)), Offset(x + 2, y + 4 * sin((x + 2) / 6)), 3f); x += 2 }
            }
            Style.VINYL -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFF3A2618))
                val c = Offset(size.width / 2, size.height * 0.45f); val r = size.width * 0.36f
                drawCircle(Color(0xFF0E0E0E), r, c)
                for (k in 1..6) drawCircle(Color.White.copy(alpha = 0.06f), r * (0.45f + k * 0.08f), c, style = Stroke(1f))
                drawCircle(Brush.linearGradient(Brand), r * 0.36f, c)
                drawLine(Color(0xFFCFCFCF), Offset(size.width * 0.88f, size.height * 0.1f), Offset(size.width * 0.66f, size.height * 0.62f), 5f, StrokeCap.Round)
            }
            Style.CASSETTE -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFF241812))
                drawRoundRect(Color(0xFF33333A), Offset(size.width * 0.08f, size.height * 0.25f), Size(size.width * 0.84f, size.height * 0.5f), CornerRadius(8f))
                drawRect(Color(0xFFF3E7CF), Offset(size.width * 0.14f, size.height * 0.29f), Size(size.width * 0.72f, size.height * 0.14f))
                listOf(0.34f, 0.66f).forEach { drawCircle(Color(0xFFEDEDED), size.width * 0.07f, Offset(size.width * it, size.height * 0.58f)) }
            }
            Style.NEON -> NeonGrid(Modifier.fillMaxSize())
            Style.PAPER -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFFFAF8F3))
                drawRect(Color(0xFFDEDAD0), Offset(size.width * 0.18f, size.height * 0.12f), Size(size.width * 0.64f, size.width * 0.64f))
                for (k in 0..2) drawLine(Color(0xFF111111).copy(alpha = if (k == 0) 0.9f else 0.35f), Offset(size.width * 0.18f, size.height * (0.78f + k * 0.07f)), Offset(size.width * (0.82f - k * 0.15f), size.height * (0.78f + k * 0.07f)), if (k == 0) 4f else 2f)
            }
            Style.GLASS -> {
                GlassBlobs(art, Modifier.fillMaxSize())
                Box(Modifier.align(Alignment.Center).fillMaxSize(0.7f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.16f)).border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(14.dp)))
            }
            Style.VISUALIZER -> Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xFF07070B))
                val c = Offset(size.width / 2, size.height * 0.45f); val base = size.width * 0.22f
                for (i in 0 until 40) {
                    val a = i * 2 * PI / 40
                    val len = size.width * (0.05f + 0.1f * abs(sin(i * 0.9f)))
                    drawLine(Brand[i % 2], Offset(c.x + (base * cos(a)).toFloat(), c.y + (base * sin(a)).toFloat()), Offset(c.x + ((base + len) * cos(a)).toFloat(), c.y + ((base + len) * sin(a)).toFloat()), 4f, StrokeCap.Round)
                }
                drawCircle(Brush.linearGradient(Brand), base * 0.9f, c)
            }
        }
    }
}
