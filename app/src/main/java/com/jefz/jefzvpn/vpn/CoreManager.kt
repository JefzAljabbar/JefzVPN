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
 *  - tun2socks: menjembatani file descriptor TUN (dari VpnService) ke SOCKS5 lokal tadi.
 *
 * Kedua binary diunduh otomatis saat build CI (lihat scripts/download_core.sh) dan
 * dipaketkan sebagai native lib (app/src/main/jniLibs/<abi>/libxray.so, libtun2socks.so)
 * supaya android diizinkan mengeksekusinya langsung dari direktori app (tanpa root).
 */
class CoreManager(private val context: Context) {

    companion object {
        private const val TAG = "JefzVPN-Core"
    }

    private var xrayProcess: Process? = null
    private var tun2socksProcess: Process? = null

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
                .start()
            true
        } catch (e: Exception) {
            DebugLog.write("Gagal start xray-core: ${e.stackTraceToString()}")
            false
        }
    }

    /**
     * Menjalankan tun2socks (xjasonlyu/tun2socks), menerima fd TUN dari VpnService
     * lewat driver "fd://", lalu meneruskan semua trafik ke SOCKS5 lokal milik xray-core.
     * Tidak perlu konfigurasi IP interface manual -- tun2socks baca/tulis paket IP
     * mentah langsung dari fd via gVisor netstack userspace.
     * [tunFd] adalah file descriptor numerik dari ParcelFileDescriptor hasil
     * VpnService.Builder.establish().
     */
    fun startTun2socks(tunFd: Int, mtu: Int = 1500): Boolean {
        val bin = File(nativeDir, "libtun2socks.so")
        DebugLog.write("libtun2socks.so ada=${bin.exists()}")
        if (!bin.exists()) {
            return false
        }
        return try {
            tun2socksProcess = ProcessBuilder(
                bin.absolutePath,
                "-device", "fd://$tunFd",
                "-proxy", "socks5://127.0.0.1:${XrayConfigBuilder.SOCKS_PORT}",
                "-mtu", mtu.toString(),
                "-loglevel", "warning"
            ).directory(context.filesDir)
                .redirectErrorStream(true)
                .start()
            true
        } catch (e: Exception) {
            DebugLog.write("Gagal start tun2socks: ${e.stackTraceToString()}")
            false
        }
    }

    fun stop() {
        tun2socksProcess?.destroy()
        xrayProcess?.destroy()
        tun2socksProcess = null
        xrayProcess = null
    }
}
