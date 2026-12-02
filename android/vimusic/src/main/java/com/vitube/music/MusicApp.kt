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
        MusicPlayer.init(this)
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
