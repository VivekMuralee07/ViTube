package com.vitube.tv.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.vitube.tv.TvApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import kotlin.random.Random

/**
 * The link between ViTube on your phone and this TV, over your home Wi-Fi. While ViTube TV is
 * open it listens on port 8765 and announces itself on the network, so the phone can find it.
 * The phone must send this TV's 4-digit code (shown in Settings → Phone link) with every request.
 *
 * Requests (after the "VITUBE <code>" line):
 *  - PLAY <videoId> <positionMs>: play that video now (Play on TV)
 *  - SYNC + library JSON: merge the phone's library, reply with the TV's library
 *  - a library JSON on its own: one-time import (older phone versions)
 */
object PhoneLink {
    data class Info(val address: String, val port: Int, val code: String)

    /** Play request from the phone: video id and start position. */
    data class PlayRequest(val id: String, val positionMs: Long)

    private val _info = MutableStateFlow<Info?>(null)
    val info: StateFlow<Info?> = _info
    val events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val playRequests = MutableSharedFlow<PlayRequest>(extraBufferCapacity = 2)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var server: ServerSocket? = null
    private var nsd: NsdManager? = null
    private var registration: NsdManager.RegistrationListener? = null
    const val PORT = 8765
    const val SERVICE_TYPE = "_vitube._tcp."

    /** This TV's pairing code (kept, so a paired phone keeps working). */
    val code: String
        get() {
            val prefs = TvApp.instance.getSharedPreferences("link", Context.MODE_PRIVATE)
            return prefs.getString("code", null) ?: "%04d".format(Random.nextInt(10000)).also { prefs.edit().putString("code", it).apply() }
        }

    fun start(context: Context) {
        if (job?.isActive == true) return
        val c = code
        job = scope.launch {
            val s = runCatching { ServerSocket(PORT) }.getOrElse { runCatching { ServerSocket(0) }.getOrNull() } ?: return@launch
            server = s
            _info.value = Info(localAddress() ?: "your TV's IP address", s.localPort, c)
            withContext(Dispatchers.Main) { announce(context, s.localPort) }
            while (isActive) {
                val client = runCatching { s.accept() }.getOrNull() ?: break
                launch { handle(client, c) }
            }
        }
    }

    fun stop() {
        runCatching { registration?.let { nsd?.unregisterService(it) } }
        registration = null
        runCatching { server?.close() }
        server = null
        job?.cancel(); job = null
        _info.value = null
    }

    private suspend fun handle(socket: java.net.Socket, code: String) = socket.use { c ->
        runCatching {
            c.soTimeout = 20_000
            val input = c.getInputStream().buffered()
            val header = readLine(input)
            val out = c.getOutputStream()
            if (header.trim() != "VITUBE $code") { out.write("WRONG_CODE\n".toByteArray()); out.flush(); return@use }
            val body = input.readBytes().decodeToString()
            when {
                body.startsWith("PING") -> { out.write("OK ${deviceName()}\n".toByteArray()) }
                body.startsWith("PLAY ") -> {
                    val parts = body.removePrefix("PLAY ").trim().split(' ')
                    val id = parts.getOrNull(0).orEmpty()
                    if (id.isNotBlank()) playRequests.tryEmit(PlayRequest(id, parts.getOrNull(1)?.toLongOrNull() ?: 0L))
                    out.write("OK\n".toByteArray())
                }
                body.startsWith("SYNC") -> {
                    val json = body.removePrefix("SYNC").trimStart()
                    if (json.isNotBlank()) TvApp.instance.store.importPhoneBackup(json)
                    out.write("OK\n".toByteArray())
                    out.write(TvApp.instance.store.exportLibrary().toByteArray())
                    events.tryEmit("Synced with your phone")
                    TvFeed.load(force = true)
                }
                else -> { // one-time import from an older phone version
                    val summary = TvApp.instance.store.importPhoneBackup(body)
                    out.write("OK\n".toByteArray())
                    events.tryEmit("Imported from your phone: $summary")
                    TvFeed.load(force = true)
                }
            }
            out.flush()
        }.onFailure { events.tryEmit("Phone link problem: ${it.message}") }
    }

    private fun readLine(input: java.io.InputStream): String {
        val sb = StringBuilder()
        while (true) { val b = input.read(); if (b == -1 || b == '\n'.code) break; sb.append(b.toChar()) }
        return sb.toString()
    }

    /** Announces this TV on the home network so the phone app can find it without typing an address. */
    private fun announce(context: Context, port: Int) {
        runCatching {
            val m = context.getSystemService(Context.NSD_SERVICE) as NsdManager
            nsd = m
            val info = NsdServiceInfo().apply { serviceName = "ViTube TV · ${deviceName()}"; serviceType = SERVICE_TYPE; setPort(port) }
            val l = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            }
            registration = l
            m.registerService(info, NsdManager.PROTOCOL_DNS_SD, l)
        }
    }

    fun deviceName(): String = listOf(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL).distinct().joinToString(" ").take(40)

    /** The TV's address on the home network (e.g. 192.168.1.23). */
    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()
}
