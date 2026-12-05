package com.vitube.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

enum class Accent(val label: String, val argb: Long) {
    VIOLET("Violet", 0xFF8B5CF6), CRIMSON("Crimson", 0xFFE5484D), BLUE("Blue", 0xFF3B82F6), EMERALD("Emerald", 0xFF10B981),
    AMBER("Amber", 0xFFF59E0B), PINK("Pink", 0xFFEC4899), TEAL("Teal", 0xFF14B8A6),
}


/** SponsorBlock categories and their default action. */
val SB_CATEGORIES = linkedMapOf(
    "sponsor" to "Sponsor",
    "selfpromo" to "Self promotion",
    "interaction" to "Interaction reminder",
    "intro" to "Intro",
    "outro" to "Endcards / credits",
    "preview" to "Preview / recap",
    "music_offtopic" to "Non-music section",
    "filler" to "Filler tangent",
)
val SB_DEFAULT_SKIP = setOf("sponsor", "selfpromo", "interaction", "music_offtopic")

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val accent: Accent = Accent.VIOLET,
    val pureBlack: Boolean = false,
    val autoplay: Boolean = true,
    val maxQuality: Int = 1080,
    val hqThumbnails: Boolean = true,
    val autoUpdateCheck: Boolean = true,
    val skippedUpdate: Int = 0,
    val downloadFolder: String = "",
    val sleepFade: Boolean = true,
    /** Bedtime reminder as minutes after midnight, or -1 for off. */
    val bedtime: Int = -1,
    val codec: Codec = Codec.AUTO,
    val speed: Float = 1f,
    val resume: Boolean = true,
    val backgroundPlay: Boolean = true,
    val captions: Boolean = false,
    val sponsorBlock: Boolean = true,
    val sbSkip: Set<String> = SB_DEFAULT_SKIP,
    val dislikes: Boolean = true,
    val hideShorts: Boolean = false,
    /** Muted previews of the video card in the middle of the screen: 0 off, 1 on Wi-Fi only, 2 always. */
    val previews: Int = 1,
    val hideWatched: Boolean = false,
    val showComments: Boolean = true,
    val pauseHistory: Boolean = false,
    val pauseSearchHistory: Boolean = false,
    val language: String = java.util.Locale.getDefault().language.ifBlank { "en" },
    val region: String = java.util.Locale.getDefault().country.ifBlank { "US" },
    val blockedChannels: Set<String> = emptySet(),
)

private val Context.dataStore by preferencesDataStore("settings")

class SettingsStore(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic")
        val accent = stringPreferencesKey("accent")
        val pureBlack = booleanPreferencesKey("pureBlack")
        val autoplay = booleanPreferencesKey("autoplay")
        val quality = intPreferencesKey("quality")
        val hqThumbs = booleanPreferencesKey("hqThumbs")
        val autoUpdate = booleanPreferencesKey("autoUpdate")
        val skippedUpdate = intPreferencesKey("skippedUpdate")
        val downloadFolder = stringPreferencesKey("downloadFolder")
        val sleepFade = booleanPreferencesKey("sleepFade")
        val bedtime = intPreferencesKey("bedtime")
        val codec = stringPreferencesKey("codec")
        val speed = floatPreferencesKey("speed")
        val resume = booleanPreferencesKey("resume")
        val background = booleanPreferencesKey("background")
        val captions = booleanPreferencesKey("captions")
        val sb = booleanPreferencesKey("sb")
        val sbSkip = stringSetPreferencesKey("sbSkip")
        val dislikes = booleanPreferencesKey("dislikes")
        val hideShorts = booleanPreferencesKey("hideShorts")
        val previews = intPreferencesKey("previews")
        val hideWatched = booleanPreferencesKey("hideWatched")
        val comments = booleanPreferencesKey("comments")
        val pauseHistory = booleanPreferencesKey("pauseHistory")
        val pauseSearch = booleanPreferencesKey("pauseSearch")
        val language = stringPreferencesKey("language")
        val region = stringPreferencesKey("region")
        val blocked = stringSetPreferencesKey("blockedChannels")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            theme = this[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            dynamicColor = this[K.dynamic] ?: d.dynamicColor,
            accent = this[K.accent]?.let { runCatching { Accent.valueOf(it) }.getOrNull() } ?: d.accent,
            pureBlack = this[K.pureBlack] ?: d.pureBlack,
            autoplay = this[K.autoplay] ?: d.autoplay,
            maxQuality = this[K.quality] ?: d.maxQuality,
            hqThumbnails = this[K.hqThumbs] ?: d.hqThumbnails,
            autoUpdateCheck = this[K.autoUpdate] ?: d.autoUpdateCheck,
            skippedUpdate = this[K.skippedUpdate] ?: d.skippedUpdate,
            downloadFolder = this[K.downloadFolder] ?: d.downloadFolder,
            sleepFade = this[K.sleepFade] ?: d.sleepFade,
            bedtime = this[K.bedtime] ?: d.bedtime,
            codec = this[K.codec]?.let { runCatching { Codec.valueOf(it) }.getOrNull() } ?: d.codec,
            speed = this[K.speed] ?: d.speed,
            resume = this[K.resume] ?: d.resume,
            backgroundPlay = this[K.background] ?: d.backgroundPlay,
            captions = this[K.captions] ?: d.captions,
            sponsorBlock = this[K.sb] ?: d.sponsorBlock,
            sbSkip = this[K.sbSkip] ?: d.sbSkip,
            dislikes = this[K.dislikes] ?: d.dislikes,
            hideShorts = this[K.hideShorts] ?: d.hideShorts,
            previews = this[K.previews] ?: d.previews,
            hideWatched = this[K.hideWatched] ?: d.hideWatched,
            showComments = this[K.comments] ?: d.showComments,
            pauseHistory = this[K.pauseHistory] ?: d.pauseHistory,
            pauseSearchHistory = this[K.pauseSearch] ?: d.pauseSearchHistory,
            language = this[K.language] ?: d.language,
            region = this[K.region] ?: d.region,
            blockedChannels = this[K.blocked] ?: d.blockedChannels,
        )
    }

    val state: StateFlow<AppSettings> = context.dataStore.data.map { it.toSettings() }
        .stateIn(scope, SharingStarted.Eagerly, runBlocking { context.dataStore.data.first().toSettings() })

    val value get() = state.value

    fun update(fn: (AppSettings) -> AppSettings) {
        scope.launch {
            context.dataStore.edit { p ->
                val s = fn(p.toSettings())
                p[K.theme] = s.theme.name
                p[K.dynamic] = s.dynamicColor
                p[K.accent] = s.accent.name
                p[K.pureBlack] = s.pureBlack
                p[K.autoplay] = s.autoplay
                p[K.quality] = s.maxQuality
                p[K.hqThumbs] = s.hqThumbnails
                p[K.autoUpdate] = s.autoUpdateCheck
                p[K.skippedUpdate] = s.skippedUpdate
                p[K.downloadFolder] = s.downloadFolder
                p[K.sleepFade] = s.sleepFade
                p[K.bedtime] = s.bedtime
                p[K.codec] = s.codec.name
                p[K.speed] = s.speed
                p[K.resume] = s.resume
                p[K.background] = s.backgroundPlay
                p[K.captions] = s.captions
                p[K.sb] = s.sponsorBlock
                p[K.sbSkip] = s.sbSkip
                p[K.dislikes] = s.dislikes
                p[K.hideShorts] = s.hideShorts
                p[K.previews] = s.previews
                p[K.hideWatched] = s.hideWatched
                p[K.comments] = s.showComments
                p[K.pauseHistory] = s.pauseHistory
                p[K.pauseSearch] = s.pauseSearchHistory
                p[K.language] = s.language
                p[K.region] = s.region
                p[K.blocked] = s.blockedChannels
            }
        }
    }
}
