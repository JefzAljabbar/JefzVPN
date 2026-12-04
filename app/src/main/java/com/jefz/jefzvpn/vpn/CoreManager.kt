package com.jefz.jefzvpn.vpn

import android.content.Context
import com.jefz.jefzvpn.core.DebugLog
import com.jefz.jefzvpn.core.ServerConfig
import com.jefz.jefzvpn.core.XrayConfigBuilder
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket

/** xray-core (proses terpisah, SOCKS5 lokal) + hev-socks5-tunnel (JNI, in-process, TUN -> SOCKS5). */
class CoreManager(private val context: Context) {

    private var xrayProcess: Process? = null
    private var tunStarted = false

    fun startXray(config: ServerConfig, earlyData: Boolean = false): Boolean {
        val configFile = File(context.filesDir, "xray_config.json")
        configFile.writeText(XrayConfigBuilder.build(config, earlyData))
        val bin = File(context.applicationInfo.nativeLibraryDir, "libxray.so")
        if (!bin.exists()) {
            DebugLog.write("libxray.so tidak ada")
            return false
        }
        return try {
            xrayProcess = ProcessBuilder(bin.absolutePath, "run", "-c", configFile.absolutePath)
                .apply {
                    environment()["GOGC"] = "200"
                    environment()["GOMEMLIMIT"] = "400MiB"
                }
                .directory(context.filesDir)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.to(File(context.filesDir, "xray.log")))
                .start()
            true
        } catch (e: Exception) {
            DebugLog.write("Gagal start xray: ${e.message}")
            false
        }
    }

    fun restartXray(config: ServerConfig, earlyData: Boolean): Boolean {
        xrayProcess?.destroyForcibly()
        try {
            xrayProcess?.waitFor()
        } catch (_: Exception) {
        }
        return startXray(config, earlyData)
    }

    fun startTun(tunFd: Int, mtu: Int = 1500): Boolean = try {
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
              tcp-buffer-size: 131072
              connect-timeout: 8000
              read-write-timeout: 300000
              log-file: stderr
              log-level: error
            """.trimIndent() + "\n"
        )
        tunStarted = NativeTun.start(cfg.absolutePath, tunFd) == 0
        tunStarted
    } catch (e: Throwable) {
        DebugLog.write("Gagal start hev: ${e.message}")
        false
    }

    fun xrayLogTail(n: Int = 10): String = try {
        File(context.filesDir, "xray.log").readLines().takeLast(n).joinToString("\n")
    } catch (e: Exception) {
        ""
    }

    private fun readFully(i: InputStream, b: ByteArray) {
        var n = 0
        while (n < b.size) {
            val r = i.read(b, n, b.size - n)
            if (r < 0) throw EOFException()
            n += r
        }
    }

    /** Tes jalur xray -> server lewat SOCKS5 lokal: CONNECT 1.1.1.1:80 lalu HEAD. */
    fun socksSelfTest(): String {
        val t0 = System.nanoTime()
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", XrayConfigBuilder.SOCKS_PORT), 2000)
                s.soTimeout = 8000
                val o = s.getOutputStream()
                val i = s.getInputStream()
                o.write(byteArrayOf(5, 1, 0)); o.flush()
                readFully(i, ByteArray(2))
                o.write(byteArrayOf(5, 1, 0, 1, 1, 1, 1, 1, 0, 80)); o.flush()
                val r = ByteArray(10)
                readFully(i, r)
                if (r[1].toInt() != 0) return "SOCKS ditolak rep=${r[1]}"
                o.write("HEAD / HTTP/1.1\r\nHost: 1.1.1.1\r\nConnection: close\r\n\r\n".toByteArray()); o.flush()
                "OK ${i.bufferedReader().readLine()} ${(System.nanoTime() - t0) / 1_000_000} ms"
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
