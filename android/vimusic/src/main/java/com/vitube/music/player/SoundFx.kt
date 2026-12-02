package com.vitube.music.player

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import com.vitube.music.data.MusicData

/**
 * Equalizer, bass boost and volume levelling, applied to ViMusic's audio session (both
 * crossfade players share it). Phones that don't support an effect simply skip it.
 */
object SoundFx {
    private var session = 0
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var dynamics: DynamicsProcessing? = null

    /** Preset names and band info of this phone's equalizer, for the settings screen. */
    data class EqInfo(val presets: List<String>, val bandFreqs: List<Int>, val minLevel: Int, val maxLevel: Int)

    var info: EqInfo? = null
        private set

    fun attach(sessionId: Int) {
        if (sessionId == session && eq != null) return
        release()
        session = sessionId
        eq = runCatching { Equalizer(0, sessionId) }.getOrNull()
        bass = runCatching { BassBoost(0, sessionId) }.getOrNull()
        eq?.let { e ->
            runCatching {
                val range = e.bandLevelRange
                info = EqInfo(
                    presets = (0 until e.numberOfPresets).map { e.getPresetName(it.toShort()) },
                    bandFreqs = (0 until e.numberOfBands).map { e.getCenterFreq(it.toShort()) / 1000 },
                    minLevel = range[0].toInt(), maxLevel = range[1].toInt(),
                )
            }
        }
    }

    fun apply(d: MusicData) {
        eq?.let { e ->
            runCatching {
                e.enabled = d.eqEnabled
                if (d.eqEnabled) {
                    if (d.eqPreset >= 0 && d.eqPreset < e.numberOfPresets) e.usePreset(d.eqPreset.toShort())
                    else d.eqBands.forEachIndexed { i, level -> if (i < e.numberOfBands) e.setBandLevel(i.toShort(), level.toShort()) }
                }
            }
        }
        bass?.let { b ->
            runCatching {
                b.enabled = d.eqEnabled && d.bassBoost > 0
                if (b.strengthSupported && d.bassBoost > 0) b.setStrength(d.bassBoost.coerceIn(0, 1000).toShort())
            }
        }
        applyNormalize(d.normalize)
    }

    /** Volume levelling: lift quiet songs and hold loud ones back with a limiter (Android 9+). */
    private fun applyNormalize(on: Boolean) {
        if (Build.VERSION.SDK_INT < 28) return
        if (!on) { dynamics?.enabled = false; return }
        if (dynamics == null) dynamics = runCatching {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                false, 0, false, 0, false, 0, true,
            ).build()
            DynamicsProcessing(0, session, config).apply {
                // Boost everything a little, then limit the peaks: songs end up at a similar loudness.
                for (ch in 0 until 2) {
                    setInputGainbyChannel(ch, 5f)
                    setLimiterByChannelIndex(ch, DynamicsProcessing.Limiter(true, true, 0, 1f, 80f, 10f, -9f, 0f))
                }
            }
        }.getOrNull()
        runCatching { dynamics?.enabled = true }
    }

    fun release() {
        runCatching { eq?.release() }; runCatching { bass?.release() }; runCatching { dynamics?.release() }
        eq = null; bass = null; dynamics = null
    }
}
