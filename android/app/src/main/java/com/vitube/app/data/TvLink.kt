package com.vitube.app.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.vitube.app.ViTubeApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.net.Socket

/**
 * ViTube on the phone ↔ ViTube TV, over your home Wi-Fi: finds the TV by itself (it announces
 * itself on the network), pairs once with the 4-digit code the TV shows, then sends
 * "Play on TV" requests and keeps both libraries in sync.
 */
object TvLink {
    private const val SERVICE_TYPE = "_vitube._tcp."
    private val prefs get() = ViTubeApp.instance.getSharedPreferences("tvlink", Context.MODE_PRIVATE)

    data class Tv(val name: String, val address: String)

    private val _paired = MutableStateFlow(load())
    /** The paired TV, or null. */
    val paired: StateFlow<Tv?> = _paired
    val code: String get() = prefs.getString("code", "").orEmpty()
    val lastSync: Long get() = prefs.getLong("lastSync", 0L)

    private fun load(): Tv? {
        val a = prefs.getString("address", null) ?: return null
        if (prefs.getString("code", null).isNullOrBlank()) return null
        return Tv(prefs.getString("name", "ViTube TV").orEmpty(), a)
    }

    fun unpair() { prefs.edit().clear().apply(); _paired.value = null }

    /** TVs running ViTube TV on this Wi-Fi (looks for a few seconds). */
    suspend fun discover(timeoutMs: Long = 4000): List<Tv> = withContext(Dispatchers.Main) {
        val ctx = ViTubeApp.instance
        val nsd = ctx.getSystemService(Context.NSD_SERVICE) as NsdManager
        val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = runCatching { wifi.createMulticastLock("vitube-tv").apply { setReferenceCounted(false); acquire() } }.getOrNull()
        val found = mutableListOf<Tv>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                runCatching {
                    nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            val host = info.host?.hostAddress ?: return
                            synchronized(found) { if (found.none { it.address.startsWith(host) }) found += Tv(info.serviceName.removePrefix("ViTube TV · ").ifBlank { "ViTube TV" }, "$host:${info.port}") }
                        }
                    })
                }
            }
        }
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
        delay(timeoutMs)
        runCatching { nsd.stopServiceDiscovery(listener) }
        runCatching { lock?.release() }
        synchronized(found) { found.toList() }
    }

    /** One request to the TV: "VITUBE <code>", then [body]. Returns the full reply. */
    private suspend fun request(address: String, code: String, body: ByteArray, timeoutMs: Int = 20_000): String = withContext(Dispatchers.IO) {
        val host = address.substringBefore(':')
        val port = address.substringAfter(':', "8765").toIntOrNull() ?: 8765
        Socket().use { s ->
            s.connect(InetSocketAddress(host, port), 5000)
            s.soTimeout = timeoutMs
            val out = s.getOutputStream()
            out.write("VITUBE $code\n".toByteArray())
            out.write(body)
            out.flush()
            s.shutdownOutput()
            s.getInputStream().readBytes().decodeToString()
        }
    }

    /** Pairs with a TV (found automatically or typed in) using the code it shows. */
    suspend fun pair(address: String, code: String): Result<Tv> = runCatching {
        val reply = request(address, code, "PING".toByteArray(), 6000)
        when {
            reply.startsWith("OK") -> {
                val name = reply.removePrefix("OK").trim().ifBlank { "ViTube TV" }
                prefs.edit().putString("address", address).putString("code", code).putString("name", name).apply()
                Tv(name, address).also { _paired.value = it }
            }
            reply.startsWith("WRONG_CODE") -> error("That code doesn't match the one on the TV")
            else -> error("The TV didn't answer. Is ViTube TV open?")
        }
    }

    /**
     * Sends [body] to the paired TV. If its address changed (TVs often get a new one), it is found
     * again on the network and the request is retried.
     */
    private suspend fun send(body: ByteArray, timeoutMs: Int = 20_000): String {
        val tv = _paired.value ?: error("No TV paired yet")
        val c = code
        val first = runCatching { request(tv.address, c, body, timeoutMs) }
        if (first.isSuccess) return first.getOrThrow()
        val again = withTimeoutOrNull(6000) { discover(3500) }.orEmpty().firstOrNull() ?: throw IllegalStateException("Couldn't reach the TV. Open ViTube TV and check both are on the same Wi-Fi.")
        prefs.edit().putString("address", again.address).apply()
        _paired.value = tv.copy(address = again.address)
        return request(again.address, c, body, timeoutMs)
    }

    /** Play on TV: the TV opens [video] at [positionMs]. */
    suspend fun play(video: Video, positionMs: Long): Result<String> = runCatching {
        val reply = send("PLAY ${video.id} ${positionMs.coerceAtLeast(0)}".toByteArray(), 8000)
        when {
            reply.startsWith("OK") -> "Playing on ${_paired.value?.name ?: "the TV"}"
            reply.startsWith("WRONG_CODE") -> { unpair(); error("The TV's code changed. Pair again in Library → Import & export.") }
            else -> error("The TV didn't confirm")
        }
    }

    /** Two-way sync: sends this phone's library, merges the TV's library that comes back. */
    suspend fun sync(): Result<String> = runCatching {
        val reply = send(("SYNC\n" + ViTubeApp.instance.library.export()).toByteArray(), 30_000)
        if (reply.startsWith("WRONG_CODE")) { unpair(); error("The TV's code changed. Pair again.") }
        if (!reply.startsWith("OK")) error("The TV didn't confirm")
        val tvJson = reply.substringAfter('\n', "")
        if (tvJson.isNotBlank()) ViTubeApp.instance.library.merge(json.decodeFromString(LibraryData.serializer(), tvJson))
        prefs.edit().putLong("lastSync", System.currentTimeMillis()).apply()
        "Synced with ${_paired.value?.name ?: "the TV"}"
    }

    /** Quiet background sync when the app opens (if paired and not synced recently). */
    suspend fun autoSync() {
        if (_paired.value == null || System.currentTimeMillis() - lastSync < 10 * 60_000) return
        sync()
    }
}
