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
    fun startXray(config: ServerConfig): Boolean {
        val configFile = File(context.filesDir, "xray_config.json")
        configFile.writeText(XrayConfigBuilder.build(config))

        val bin = File(nativeDir, "libxray.so")
        DebugLog.write("nativeDir=$nativeDir, libxray.so ada=${bin.exists()}")
        if (!bin.exists()) {
            return false
        }

        return try {
            xrayProcess = ProcessBuilder(bin.absolutePath, "run", "-c", configFile.absolutePath)
                .directory(context.filesDir)
                .redirectErrorStream(true)
                // Buang output: kalau pipe stdout tidak dibaca, xray bisa macet saat buffer penuh.
                .redirectOutput(ProcessBuilder.Redirect.to(File("/dev/null")))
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
                  tcp-buffer-size: 65536
                  connect-timeout: 5000
                  read-write-timeout: 60000
                  log-file: stderr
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
