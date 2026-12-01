package com.vitube.app.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import com.vitube.app.data.NetworkDownloader
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.util.concurrent.atomic.AtomicInteger

/**
 * Requests media from YouTube's servers the way YouTube's own clients do:
 * POST with a tiny body, the byte range in a `range=` URL parameter (instead of a Range
 * header) and a request counter `rn=`. This avoids throttling and 403 errors.
 */
@OptIn(UnstableApi::class)
object YouTubeDataSource {
    private val requestNumber = AtomicInteger(0)
    private val POST_BODY = byteArrayOf(0x78, 0)

    fun factory(): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(NetworkDownloader.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setKeepPostFor302Redirects(true)
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)
        return ResolvingDataSource.Factory(http) { spec -> resolve(spec) }
    }

    private fun resolve(spec: DataSpec): DataSpec {
        val url = spec.uri.toString()
        if (spec.uri.path?.startsWith("/videoplayback") != true) return spec
        val sb = StringBuilder(url)
        if (!url.contains("&rn=")) sb.append("&rn=").append(requestNumber.incrementAndGet())
        if (spec.position != 0L || spec.length != C.LENGTH_UNSET.toLong()) {
            sb.append("&range=").append(spec.position).append('-')
            if (spec.length != C.LENGTH_UNSET.toLong()) sb.append(spec.position + spec.length - 1)
        }
        val headers = HashMap(spec.httpRequestHeaders)
        if (YoutubeParsingHelper.isWebStreamingUrl(url)) {
            headers["Origin"] = "https://www.youtube.com"
            headers["Referer"] = "https://www.youtube.com/"
            headers["Sec-Fetch-Dest"] = "empty"
            headers["Sec-Fetch-Mode"] = "cors"
            headers["Sec-Fetch-Site"] = "cross-site"
        }
        if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
            headers["User-Agent"] = YoutubeParsingHelper.getVisionOsUserAgent(null)
        }
        // The range now lives in the URL, so the request itself covers the whole response.
        return spec.buildUpon()
            .setUri(Uri.parse(sb.toString()))
            .setPosition(0)
            .setLength(spec.length)
            .setHttpMethod(DataSpec.HTTP_METHOD_POST)
            .setHttpBody(POST_BODY)
            .setHttpRequestHeaders(headers)
            .build()
    }
}
