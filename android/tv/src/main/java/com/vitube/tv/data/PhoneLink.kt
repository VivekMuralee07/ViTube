package com.vitube.tv.data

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
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import kotlin.random.Random

/**
 * Receives your library from the phone app over your home Wi-Fi. The TV shows its address and a
 * 4-digit code; in the phone app (Library → Import & export → Send to TV) you type them in.
 * Only connections that send the right code are accepted, and it listens only while the
 * "Import from your phone" screen is open.
 */
object PhoneLink {
    data class Info(val address: String, val port: Int, val code: String)

    private val _info = MutableStateFlow<Info?>(null)
    val info: StateFlow<Info?> = _info
    /** Results to show on screen ("Imported 120 subscriptions…" or an error). */
    val events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var server: ServerSocket? = null
    const val PORT = 8765

    fun start() {
        if (job?.isActive == true) return
        val code = "%04d".format(Random.nextInt(10000))
        job = scope.launch {
            val s = runCatching { ServerSocket(PORT) }.getOrElse { runCatching { ServerSocket(0) }.getOrNull() } ?: run {
                events.tryEmit("Couldn't start receiving. Try again."); return@launch
            }
            server = s
            _info.value = Info(localAddress() ?: "your TV's IP address", s.localPort, code)
            while (isActive) {
                val client = runCatching { s.accept() }.getOrNull() ?: break
                launch {
                    client.use { c ->
                        runCatching {
                            c.soTimeout = 20_000
                            val input = c.getInputStream().buffered()
                            val header = StringBuilder()
                            while (true) { val b = input.read(); if (b == -1 || b == '\n'.code) break; header.append(b.toChar()) }
                            val out = c.getOutputStream()
                            if (header.toString().trim() != "VITUBE $code") {
                                out.write("WRONG_CODE\n".toByteArray()); out.flush(); return@use
                            }
                            val body = input.readBytes().decodeToString()
                            val summary = TvApp.instance.store.importPhoneBackup(body)
                            out.write("OK\n".toByteArray()); out.flush()
                            events.tryEmit("Imported from your phone: $summary")
                            TvFeed.load(force = true)
                        }.onFailure { events.tryEmit("Import failed: ${it.message}") }
                    }
                }
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        job?.cancel(); job = null
        _info.value = null
    }

    /** The TV's address on the home network (e.g. 192.168.1.23). */
    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()
}
