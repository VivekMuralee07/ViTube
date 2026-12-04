package com.vitube.music

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.vitube.app.data.NetworkDownloader
import com.vitube.app.data.Updater
import com.vitube.music.data.MusicStore
import com.vitube.music.player.MusicPlayer
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MusicApp : Application(), SingletonImageLoader.Factory {
    lateinit var store: MusicStore
        private set
    lateinit var updater: Updater
        private set
    val http by lazy { NetworkDownloader.createClient() }

    override fun onCreate() {
        super.onCreate()
        instance = this
        store = MusicStore(this)
        updater = Updater(this, http, "ViMusic")
        val lang = Locale.getDefault().language.ifBlank { "en" }
        val region = Locale.getDefault().country.ifBlank { "US" }
        NewPipe.init(NetworkDownloader(http), Localization(lang, region), ContentCountry(region))
        // Ways past YouTube's "confirm you're not a bot" block: BotGuard tokens and mobile data.
        com.vitube.app.data.WebJs.init(this, http)
        com.vitube.app.data.Cellular.init(this, http)
        MusicPlayer.init(this)
        // Keep the home-screen widget in step with what is playing.
        kotlinx.coroutines.MainScope().launch {
            kotlinx.coroutines.flow.combine(MusicPlayer.state.map { it.current?.id to it.current?.title }.distinctUntilChanged(), MusicPlayer.playing) { a, b -> a to b }
                .collect { PlayerWidget.update(this@MusicApp) }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
        .crossfade(true)
        .build()

    companion object {
        lateinit var instance: MusicApp
            private set
    }
}
