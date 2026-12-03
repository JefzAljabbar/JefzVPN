package com.jefz.jefzvpn.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Mengukur latensi TCP handshake murni ke address:port server (bukan lewat tunnel),
 * supaya user bisa bandingkan server mana yang paling cepat sebelum connect.
 */
object PingTester {

    /** Mengembalikan waktu dalam ms, atau -1 jika gagal connect / timeout. */
    suspend fun measure(address: String, port: Int, timeoutMs: Int = 3000): Int =
        withContext(Dispatchers.IO) {
            try {
                val start = System.nanoTime()
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), timeoutMs)
                }
                val elapsedMs = (System.nanoTime() - start) / 1_000_000
                elapsedMs.toInt()
            } catch (e: Exception) {
                -1
            }
        }
}
