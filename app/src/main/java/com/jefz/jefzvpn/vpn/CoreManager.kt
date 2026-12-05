package com.jefz.jefzvpn.vpn

import android.content.Context
import com.jefz.jefzvpn.core.DebugLog
import com.jefz.jefzvpn.core.ServerConfig
import com.jefz.jefzvpn.core.XrayConfigBuilder
import java.io.File

/** xray-core (proses terpisah, SOCKS5 lokal) + hev-socks5-tunnel (JNI, in-process, TUN -> SOCKS5). */
class CoreManager(private val context: Context) {

    private var xrayProcess: Process? = null
    private var tunStarted = false
    private var logOffset = 0L

    fun startXray(config: ServerConfig, debug: Boolean = false, yt: ServerConfig? = null): Boolean {
        logOffset = 0
        val configFile = File(context.filesDir, "xray_config.json")
        configFile.writeText(XrayConfigBuilder.build(config, debug, yt))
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
              connect-timeout: 5000
              read-write-timeout: 60000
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

    /** Ganti server tanpa memutus TUN: hanya xray yang dimulai ulang. */
    fun restartXray(config: ServerConfig, debug: Boolean, yt: ServerConfig?): Boolean {
        xrayProcess?.destroyForcibly()
        try {
            xrayProcess?.waitFor()
        } catch (_: Exception) {
        }
        return startXray(config, debug, yt)
    }

    fun xrayAlive(): Boolean = xrayProcess?.isAlive == true

    /** Baris baru dari xray.log sejak pemanggilan terakhir (mode debug). */
    fun drainXrayLog(): String = try {
        val f = File(context.filesDir, "xray.log")
        java.io.RandomAccessFile(f, "r").use { r ->
            if (r.length() < logOffset) logOffset = 0
            val buf = ByteArray((r.length() - logOffset).toInt().coerceIn(0, 24000))
            r.seek(logOffset)
            r.readFully(buf)
            logOffset += buf.size
            String(buf).trim()
        }
    } catch (e: Exception) {
        ""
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
