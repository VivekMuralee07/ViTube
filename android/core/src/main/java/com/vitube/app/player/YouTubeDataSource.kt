package com.vitube.app.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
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
        val cellUa = NetworkDownloader.USER_AGENT
        val routed = DataSource.Factory {
            RouteDataSource(http.createDataSource()) { client ->
                androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(client).setUserAgent(cellUa).createDataSource()
            }
        }
        val resolving = ResolvingDataSource.Factory(routed) { spec -> resolve(spec) }
        return DataSource.Factory { ChunkedDataSource(resolving.createDataSource()) }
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
        if (YoutubeParsingHelper.isWebStreamingUrl(url) || com.vitube.app.data.PlayerFallback.isWebUrl(url)) {
            headers["Origin"] = "https://www.youtube.com"
            headers["Referer"] = "https://www.youtube.com/"
            headers["Sec-Fetch-Dest"] = "empty"
            headers["Sec-Fetch-Mode"] = "cors"
            headers["Sec-Fetch-Site"] = "cross-site"
        }
        if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
            headers["User-Agent"] = YoutubeParsingHelper.getVisionOsUserAgent(null)
        }
        com.vitube.app.data.PlayerFallback.userAgentFor(url)?.let { headers["User-Agent"] = it }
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

/**
 * Splits long reads of a YouTube media file into ranged requests of at most [CHUNK] bytes.
 * Open-ended downloads get throttled by YouTube; ranged ones don't. The total size comes from
 * the `clen` parameter present in every stream URL.
 */
@OptIn(UnstableApi::class)
class ChunkedDataSource(private val upstream: DataSource) : DataSource {
    private var spec: DataSpec? = null
    private var position = 0L
    private var end = 0L
    private var chunkOpen = false
    private var passthrough = false

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val total = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull()
        val isMedia = dataSpec.uri.path?.startsWith("/videoplayback") == true
        val length = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else total?.minus(dataSpec.position)
        if (!isMedia || length == null || length <= CHUNK) {
            passthrough = true
            return upstream.open(dataSpec)
        }
        passthrough = false
        spec = dataSpec
        position = dataSpec.position
        end = dataSpec.position + length
        openChunk()
        return length
    }

    private fun openChunk() {
        val s = spec ?: return
        upstream.open(s.buildUpon().setPosition(position).setLength(minOf(CHUNK, end - position)).build())
        chunkOpen = true
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (passthrough) return upstream.read(buffer, offset, length)
        if (position >= end) return C.RESULT_END_OF_INPUT
        var n = upstream.read(buffer, offset, length)
        if (n == C.RESULT_END_OF_INPUT) {
            upstream.close()
            chunkOpen = false
            if (position >= end) return C.RESULT_END_OF_INPUT
            openChunk()
            n = upstream.read(buffer, offset, length)
            if (n == C.RESULT_END_OF_INPUT) return n
        }
        position += n
        return n
    }

    override fun getUri(): Uri? = upstream.uri ?: spec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        if (passthrough || chunkOpen) upstream.close()
        chunkOpen = false
        passthrough = false
        spec = null
    }

    companion object {
        const val CHUNK = 5L * 1024 * 1024
    }
}


/**
 * Sends each request over Wi-Fi as usual, except media of videos that had to be fetched over
 * mobile data (YouTube ties stream URLs to the connection that asked for them).
 */
@OptIn(UnstableApi::class)
class RouteDataSource(
    private val normal: DataSource,
    private val cellular: (okhttp3.OkHttpClient) -> DataSource,
) : DataSource {
    private var current: DataSource? = null
    private val listeners = mutableListOf<TransferListener>()

    override fun addTransferListener(transferListener: TransferListener) {
        normal.addTransferListener(transferListener)
        listeners += transferListener
    }

    override fun open(dataSpec: DataSpec): Long {
        val cell = com.vitube.app.data.Cellular.clientFor(dataSpec.uri.toString())
        val source = if (cell != null) cellular(cell).also { d -> listeners.forEach { d.addTransferListener(it) } } else normal
        current = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = current!!.read(buffer, offset, length)
    override fun getUri(): Uri? = current?.uri
    override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders ?: emptyMap()
    override fun close() {
        try { current?.close() } finally { current = null }
    }
}
