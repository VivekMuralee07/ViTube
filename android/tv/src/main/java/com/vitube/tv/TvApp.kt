package com.vitube.tv

import kotlinx.coroutines.launch
import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.vitube.app.data.Community
import com.vitube.app.data.NetworkDownloader
import com.vitube.app.data.Updater
import com.vitube.tv.data.TvStore
import com.vitube.tv.player.TvPlayer
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

class TvApp : Application(), SingletonImageLoader.Factory {
    lateinit var store: TvStore
        private set
    lateinit var updater: Updater
        private set
    lateinit var community: Community
        private set
    val http by lazy { NetworkDownloader.createClient() }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // If the app ever crashes, keep the details so the next launch can show them.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { java.io.File(filesDir, "last_crash.txt").writeText(android.util.Log.getStackTraceString(e)) }
            previous?.uncaughtException(thread, e)
        }
        store = TvStore(this)
        updater = Updater(this, http, "ViTube-TV")
        community = Community(http)
        val lang = Locale.getDefault().language.ifBlank { "en" }
        val region = store.data.region.ifBlank { Locale.getDefault().country.ifBlank { "US" } }
        NewPipe.init(NetworkDownloader(http), Localization(lang, region), ContentCountry(region))
        // Ways past YouTube's "confirm you're not a bot" block: BotGuard tokens and mobile data.
        com.vitube.app.data.WebJs.init(this, http)
        com.vitube.app.data.Signals.init(this)
        com.vitube.app.data.Cellular.init(this, http)
        TvPlayer.init(this)
        // Home opens instantly with the rows saved last time, and fresh ones start loading
        // during the intro instead of after it.
        com.vitube.app.data.Relevance.init(filesDir)
        com.vitube.tv.data.TvFeed.init(this)
        kotlinx.coroutines.MainScope().launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.vitube.tv.data.TvFeed.load() } }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
        .crossfade(true)
        .build()

    companion object {
        lateinit var instance: TvApp
            private set
    }
}
