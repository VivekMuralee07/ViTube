package com.vitube.app

import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.vitube.app.data.Community
import com.vitube.app.data.Library
import com.vitube.app.data.NetworkDownloader
import com.vitube.app.data.SettingsStore
import com.vitube.app.data.YouTube
import com.vitube.app.player.PlayerManager
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

class ViTubeApp : Application(), SingletonImageLoader.Factory {
    lateinit var library: Library
        private set
    lateinit var settings: SettingsStore
        private set
    lateinit var community: Community
        private set
    lateinit var updater: com.vitube.app.data.Updater
        private set
    private val http by lazy { NetworkDownloader.createClient() }

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = SettingsStore(this)
        library = Library(this)
        community = Community(http)
        updater = com.vitube.app.data.Updater(this, http)
        com.vitube.app.data.Downloads.init(this)
        com.vitube.app.data.NewVideos.schedule(this)
        val s = settings.value
        NewPipe.init(NetworkDownloader(http), Localization(s.language, s.region), ContentCountry(s.region))
        // Ways past YouTube's "confirm you're not a bot" block: BotGuard tokens and mobile data.
        com.vitube.app.data.WebJs.init(this, http)
        com.vitube.app.data.Signals.init(this)
        com.vitube.app.data.Relevance.init(filesDir)
        com.vitube.app.data.Cellular.init(this, http)
        PlayerManager.init(this)
        // Keep the home-screen widget current (it only redraws when what it shows changes).
        @OptIn(kotlinx.coroutines.FlowPreview::class)
        kotlinx.coroutines.MainScope().launch {
            kotlinx.coroutines.flow.combine(
                library.state.map { d ->
                    d.history.take(3).joinToString { h -> h.video.id + ":" + ((d.progress[h.video.id]?.let { p -> p.positionMs * 20 / p.durationMs.coerceAtLeast(1) }) ?: 0) }
                },
                com.vitube.app.data.Feed.items.map { it?.take(5)?.joinToString { v -> v.id } },
            ) { a, b -> a + "|" + b }
                .distinctUntilChanged().debounce(2000)
                .collect { HomeWidget.update(this@ViTubeApp) }
        }
    }

    fun applyLocale() {
        val s = settings.value
        YouTube.setLocale(s.language, s.region)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
        .crossfade(true)
        .build()

    companion object {
        lateinit var instance: ViTubeApp
            private set
    }
}
