package com.jefz.jefzvpn.vpn

import android.content.Context
import android.util.Log
import com.jefz.jefzvpn.core.DebugLog
import com.jefz.jefzvpn.core.ServerConfig
import com.jefz.jefzvpn.core.XrayConfigBuilder
import java.io.File

/**
 * Mengelola siklus hidup proses native:
 *  - xray-core: melakukan tunneling sesungguhnya (vmess/vless/trojan), expose SOCKS5 lokal.
 *  - hev-socks5-tunnel (JNI, in-process): menjembatani fd TUN (dari VpnService) ke SOCKS5 lokal tadi.
 *
 * Keduanya dibuild saat CI (lihat scripts/build_core.sh) dan dipaketkan sebagai native lib
 * (jniLibs/<abi>/libxray.so, libhev-socks5-tunnel.so).
 */
class CoreManager(private val context: Context) {

    companion object {
        private const val TAG = "JefzVPN-Core"
    }

    private var xrayProcess: Process? = null
    private var tunStarted = false

    private val nativeDir: String get() = context.applicationInfo.nativeLibraryDir

    val isRunning: Boolean
        get() = xrayProcess?.isAlive == true

    /** Menulis config.json lalu menjalankan xray-core. Mengembalikan true jika berhasil start. */
    fun startXray(config: ServerConfig, earlyData: Boolean = false): Boolean {
        val configFile = File(context.filesDir, "xray_config.json")
        configFile.writeText(XrayConfigBuilder.build(config, earlyData))

        val bin = File(nativeDir, "libxray.so")
        DebugLog.write("nativeDir=$nativeDir, libxray.so ada=${bin.exists()}")
        if (!bin.exists()) {
            return false
        }

        return try {
            xrayProcess = ProcessBuilder(bin.absolutePath, "run", "-c", configFile.absolutePath)
                .apply {
                    // GC Go lebih jarang (CPU turun, throughput naik) dengan batas memori aman.
                    environment()["GOGC"] = "200"
                    environment()["GOMEMLIMIT"] = "400MiB"
                }
                .directory(context.filesDir)
                .redirectErrorStream(true)
                // Ke file (bukan pipe): tidak bisa macet saat penuh, dan bisa dibaca untuk diagnosa.
                .redirectOutput(ProcessBuilder.Redirect.to(File(context.filesDir, "xray.log")))
                .start()
            true
        } catch (e: Exception) {
            DebugLog.write("Gagal start xray-core: ${e.stackTraceToString()}")
            false
        }
    }

    /**
     * Menjalankan hev-socks5-tunnel (in-process, JNI) pada fd TUN dari VpnService.
     * Semua trafik TUN diteruskan ke SOCKS5 lokal milik xray-core (TCP + UDP native).
     */
    fun startTun(tunFd: Int, mtu: Int = 1500): Boolean {
        return try {
            val hevLog = File(context.filesDir, "hev.log")
            hevLog.delete()
            val cfg = File(context.filesDir, "hev_tunnel.yml")
            cfg.writeText(
                """
                tunnel:
                  mtu: $mtu
                socks5:
                  port: ${XrayConfigBuilder.SOCKS_PORT}
                  address: 127.0.0.1
                  udp: 'udp'
                misc:
                  task-stack-size: 81920
                  tcp-buffer-size: 262144
                  connect-timeout: 8000
                  read-write-timeout: 300000
                  log-file: ${hevLog.absolutePath}
                  log-level: warn
                """.trimIndent() + "\n"
            )
            val rc = NativeTun.start(cfg.absolutePath, tunFd)
            DebugLog.write("NativeTun.start rc=$rc")
            tunStarted = rc == 0
            rc == 0
        } catch (e: Throwable) {
            DebugLog.write("Gagal start hev-socks5-tunnel: ${e.stackTraceToString()}")
            false
        }
    }

    /** Mulai ulang xray saja (TUN/hev tetap jalan; hev menyambung ke SOCKS secara lazy per koneksi). */
    fun restartXray(config: ServerConfig, earlyData: Boolean): Boolean {
        xrayProcess?.destroyForcibly()
        try {
            xrayProcess?.waitFor()
        } catch (_: Exception) {
        }
        xrayProcess = null
        return startXray(config, earlyData)
    }

    fun xrayAlive(): Boolean = xrayProcess?.isAlive == true

    fun xrayLogTail(n: Int = 15): String = tail("xray.log", n)

    fun hevLogTail(n: Int = 25): String = tail("hev.log", n)

    private fun tail(name: String, n: Int): String = try {
        File(context.filesDir, name).readLines().takeLast(n).joinToString("\n")
    } catch (e: Exception) {
        ""
    }

    /**
     * Tes DNS lewat SOCKS5 UDP ASSOCIATE ke xray (tanpa hev/TUN): kirim query A example.com
     * ke 1.1.1.1:53. Mengecek apakah jalur dns-out (DNS lewat TCP di tunnel) menjawab.
     */
    fun dnsSelfTest(): String {
        val t0 = System.nanoTime()
        return try {
            java.net.Socket().use { tcp ->
                tcp.connect(java.net.InetSocketAddress("127.0.0.1", XrayConfigBuilder.SOCKS_PORT), 2000)
                tcp.soTimeout = 5000
                val o = tcp.getOutputStream()
                val i = tcp.getInputStream()
                o.write(byteArrayOf(5, 1, 0)); o.flush()
                readFully(i, ByteArray(2))
                o.write(byteArrayOf(5, 3, 0, 1, 0, 0, 0, 0, 0, 0)); o.flush()
                val r = ByteArray(10)
                readFully(i, r)
                if (r[1].toInt() != 0) return "UDP ASSOCIATE ditolak rep=${r[1]}"
                val port = ((r[8].toInt() and 0xFF) shl 8) or (r[9].toInt() and 0xFF)
                val q = byteArrayOf(
                    0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                    7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
                    'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
                    3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0,
                    0x00, 0x01, 0x00, 0x01
                )
                val hdr = byteArrayOf(0, 0, 0, 1, 1, 1, 1, 1, 0, 53)
                val pkt = hdr + q
                java.net.DatagramSocket().use { u ->
                    u.soTimeout = 5000
                    val to = java.net.InetAddress.getByName("127.0.0.1")
                    u.send(java.net.DatagramPacket(pkt, pkt.size, to, port))
                    val buf = ByteArray(1500)
                    val resp = java.net.DatagramPacket(buf, buf.size)
                    u.receive(resp)
                    val d = resp.length - 10
                    val rcode = buf[10 + 3].toInt() and 0x0F
                    val an = ((buf[10 + 6].toInt() and 0xFF) shl 8) or (buf[10 + 7].toInt() and 0xFF)
                    "OK rcode=$rcode jawaban=$an (${d}B) ${(System.nanoTime() - t0) / 1_000_000} ms"
                }
            }
        } catch (e: Exception) {
            "GAGAL ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    private fun readFully(i: java.io.InputStream, b: ByteArray) {
        var n = 0
        while (n < b.size) {
            val r = i.read(b, n, b.size - n)
            if (r < 0) throw java.io.EOFException()
            n += r
        }
    }

    /**
     * Tes jalur xray -> server tunnel langsung lewat SOCKS5 lokal (tanpa TUN):
     * CONNECT ke 1.1.1.1:80 lalu HEAD. Sekaligus mengukur latensi.
     */
    fun socksSelfTest(): String {
        val t0 = System.nanoTime()
        return try {
            java.net.Socket().use { s ->
                s.connect(java.net.InetSocketAddress("127.0.0.1", XrayConfigBuilder.SOCKS_PORT), 2000)
                s.soTimeout = 8000
                val o = s.getOutputStream()
                val i = s.getInputStream()
                o.write(byteArrayOf(5, 1, 0)); o.flush()
                readFully(i, ByteArray(2))
                o.write(byteArrayOf(5, 1, 0, 1, 1, 1, 1, 1, 0, 80)); o.flush()
                val r = ByteArray(10)
                readFully(i, r)
                if (r[1].toInt() != 0) return "SOCKS CONNECT ditolak rep=${r[1]}"
                o.write("HEAD / HTTP/1.1\r\nHost: 1.1.1.1\r\nConnection: close\r\n\r\n".toByteArray()); o.flush()
                val line = i.bufferedReader().readLine()
                "OK \"$line\" ${(System.nanoTime() - t0) / 1_000_000} ms"
            }
        } catch (e: Exception) {
            "GAGAL ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    fun stop() {
        if (tunStarted) {
            try {
                NativeTun.stop()
            } catch (e: Throwable) {
                DebugLog.write("Gagal stop tunnel: ${e.message}")
            }
            tunStarted = false
        }
        xrayProcess?.destroy()
        xrayProcess = null
    }
}
