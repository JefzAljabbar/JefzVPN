package com.jefz.jefzvpn.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random

/**
 * Mencari IP Cloudflare dengan latensi terendah ke worker milik server ini.
 * Tiap kandidat diuji penuh: TCP + TLS (SNI server) + upgrade WebSocket ke path server,
 * jadi hasilnya mencerminkan waktu yang benar-benar dipakai tunnel, bukan sekadar ping.
 */
object CfIpScanner {

    data class Result(val ip: String, val ms: Int)

    // Sebagian rentang IPv4 Cloudflare yang umum dipakai untuk Workers/CDN.
    private val ranges = listOf(
        "104.16.0.0/13", "104.24.0.0/14", "172.64.0.0/13", "162.158.0.0/15",
        "188.114.96.0/20", "141.101.64.0/18", "108.162.192.0/18", "198.41.128.0/17",
        "173.245.48.0/20", "190.93.240.0/20"
    )

    private fun randomIp(cidr: String, rnd: Random): String {
        val (base, bitsStr) = cidr.split("/")
        val bits = bitsStr.toInt()
        val p = base.split(".").map { it.toLong() }
        val start = (p[0] shl 24) or (p[1] shl 16) or (p[2] shl 8) or p[3]
        val size = 1L shl (32 - bits)
        val ip = start + rnd.nextLong(1, size - 1)
        return "${(ip shr 24) and 255}.${(ip shr 16) and 255}.${(ip shr 8) and 255}.${ip and 255}"
    }

    /** @return waktu total ms, atau -1 jika gagal. */
    private fun probe(server: ServerConfig, ip: String): Int {
        return try {
            val t0 = System.nanoTime()
            val raw = Socket()
            raw.tcpNoDelay = true
            raw.connect(InetSocketAddress(ip, server.port), 2500)
            val sni = server.sni.ifBlank { server.host.ifBlank { server.address } }
            val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket(raw, sni, server.port, true) as SSLSocket
            ssl.use {
                it.soTimeout = 3000
                it.startHandshake()
                if (server.network == Network.WS) {
                    val host = server.host.ifBlank { sni }
                    val req = "GET ${server.path.ifBlank { "/" }} HTTP/1.1\r\n" +
                        "Host: $host\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                        "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n"
                    it.outputStream.write(req.toByteArray())
                    it.outputStream.flush()
                    val first = it.inputStream.bufferedReader().readLine() ?: return -1
                    if (!first.contains(" 101")) return -1
                }
            }
            ((System.nanoTime() - t0) / 1_000_000).toInt()
        } catch (e: Exception) {
            -1
        }
    }

    /** Menguji IP server saat ini + [samples] IP acak; mengembalikan yang tercepat (maks 8). */
    suspend fun scan(
        server: ServerConfig,
        samples: Int = 48,
        onProgress: (done: Int, total: Int) -> Unit
    ): List<Result> = withContext(Dispatchers.IO) {
        val rnd = Random(System.nanoTime())
        val candidates = (listOf(server.address) + List(samples) { randomIp(ranges.random(rnd), rnd) }).distinct()
        val sem = Semaphore(12)
        val done = AtomicInteger(0)
        coroutineScope {
            candidates.map { ip ->
                async {
                    sem.withPermit {
                        val ms = probe(server, ip)
                        onProgress(done.incrementAndGet(), candidates.size)
                        if (ms > 0) Result(ip, ms) else null
                    }
                }
            }.awaitAll()
        }.filterNotNull().sortedBy { it.ms }.take(8)
    }
}
