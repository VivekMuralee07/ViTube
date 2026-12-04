package com.vitube.app.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.util.Collections
import kotlin.coroutines.resume

/**
 * Mobile-data route for when YouTube blocks the Wi-Fi connection ("confirm you're not a bot").
 * Only the blocked video goes over mobile data: its page request and then its media, because
 * YouTube ties each stream URL to the IP address that asked for it. Everything else stays on Wi-Fi.
 */
object Cellular {
    private var app: Context? = null
    private var base: OkHttpClient? = null
    @Volatile private var network: Network? = null
    @Volatile private var client: OkHttpClient? = null
    private var callback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var lastUse = 0L

    /** IP addresses YouTube saw for stream URLs fetched over mobile data. */
    private val cellIps: MutableSet<String> = Collections.synchronizedSet(HashSet())

    /** Requests made on this thread go over the given client (used while extracting a video over mobile data). */
    val override = ThreadLocal<OkHttpClient?>()

    fun init(context: Context, http: OkHttpClient) {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return
        app = context.applicationContext
        base = http
    }

    val supported get() = app != null

    /** True when Wi-Fi (or ethernet) is the active connection and the device has a SIM data path. */
    fun worthTrying(): Boolean {
        val ctx = app ?: return false
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return !caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }

    /** An HTTP client bound to mobile data, or null if mobile data isn't available within a few seconds. */
    suspend fun client(): OkHttpClient? {
        lastUse = System.currentTimeMillis()
        client?.let { return it }
        val ctx = app ?: return null
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return null
        val net = withTimeoutOrNull(8000) {
            suspendCancellableCoroutine<Network?> { cont ->
                val cb = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(n: Network) {
                        network = n
                        client = buildClient(n)
                        if (cont.isActive) cont.resume(n)
                    }
                    override fun onLost(n: Network) {
                        if (network == n) { network = null; client = null }
                    }
                    override fun onUnavailable() { if (cont.isActive) cont.resume(null) }
                }
                callback = cb
                val req = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                runCatching { cm.requestNetwork(req, cb) }.onFailure { if (cont.isActive) cont.resume(null) }
            }
        }
        if (net == null) release()
        else scheduleRelease()
        return client
    }

    private fun buildClient(n: Network): OkHttpClient = (base ?: OkHttpClient()).newBuilder()
        .socketFactory(n.socketFactory)
        .dns(object : Dns { override fun lookup(hostname: String) = n.getAllByName(hostname).toList() })
        .build()

    /** Remember the stream URLs of a video fetched over mobile data so its media goes the same way. */
    fun remember(urls: List<String>) {
        urls.forEach { u -> ipOf(u)?.let { cellIps.add(it) } }
    }

    /** The client IP YouTube wrote into a googlevideo URL (as ?ip= or as /ip/…/ in manifests). */
    private fun ipOf(url: String): String? {
        if (!url.contains("googlevideo.com")) return null
        Regex("/ip/([^/]+)/").find(url)?.let { return Uri.decode(it.groupValues[1]) }
        return runCatching { Uri.parse(url).getQueryParameter("ip") }.getOrNull()
    }

    /** The mobile-data client for [url] when it is a stream fetched over mobile data, else null. */
    fun clientFor(url: String): OkHttpClient? {
        if (cellIps.isEmpty()) return null
        val ip = ipOf(url) ?: return null
        if (ip !in cellIps) return null
        lastUse = System.currentTimeMillis()
        return client
    }

    /** Hand mobile data back to the system once nothing has used it for 15 minutes. */
    private fun scheduleRelease() {
        Thread {
            while (true) {
                Thread.sleep(60_000)
                if (client == null) return@Thread
                if (System.currentTimeMillis() - lastUse > 15 * 60_000) { release(); return@Thread }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun release() {
        val ctx = app ?: return
        callback?.let { cb -> runCatching { ctx.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) } }
        callback = null; network = null; client = null
    }
}
