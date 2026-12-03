package com.jefz.jefzvpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.TrafficStats
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.jefz.jefzvpn.JefzVpnApp
import com.jefz.jefzvpn.MainActivity
import com.jefz.jefzvpn.R
import com.jefz.jefzvpn.core.DebugLog
import com.jefz.jefzvpn.core.ServerConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class VpnState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

/** Kecepatan live dalam bytes/detik, dihitung dari selisih TrafficStats tiap 1 detik. */
data class SpeedStats(val downBytesPerSec: Long = 0, val upBytesPerSec: Long = 0)

class JefzVpnService : VpnService() {

    companion object {
        const val ACTION_CONNECT = "com.jefz.jefzvpn.CONNECT"
        const val ACTION_DISCONNECT = "com.jefz.jefzvpn.DISCONNECT"
        const val EXTRA_SERVER_ID = "server_id"
        private const val CHANNEL_ID = "jefzvpn_status"
        private const val NOTIF_ID = 1

        val state = MutableStateFlow(VpnState.DISCONNECTED)
        val speed = MutableStateFlow(SpeedStats())
    }

    private var tunInterface: ParcelFileDescriptor? = null
    private lateinit var coreManager: CoreManager
    private val scope = CoroutineScope(Dispatchers.IO)
    private var speedJob: kotlinx.coroutines.Job? = null
    private var diagJob: kotlinx.coroutines.Job? = null

    override fun onCreate() {
        super.onCreate()
        coreManager = CoreManager(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DebugLog.write("onStartCommand action=${intent?.action}")
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                disconnect()
                return START_NOT_STICKY
            }
            ACTION_CONNECT -> {
                val serverId = intent.getStringExtra(EXTRA_SERVER_ID)
                val config = (application as JefzVpnApp).repository.servers.value
                    .firstOrNull { it.id == serverId }
                if (config != null) {
                    try {
                        startForeground(NOTIF_ID, buildNotification(connecting = true))
                    } catch (e: Exception) {
                        Log.e("JefzVPN", "startForeground gagal", e)
                        state.value = VpnState.ERROR
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    connect(config)
                } else {
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    private fun connect(config: ServerConfig) {
        state.value = VpnState.CONNECTING
        DebugLog.write("connect() mulai untuk server ${config.displayName} (${config.protocol})")
        scope.launch {
            try {
                DebugLog.write("startXray...")
                val settings = (application as JefzVpnApp).appSettings
                val earlyData = config.network == com.jefz.jefzvpn.core.Network.WS &&
                    !settings.isEarlyDataBroken(config.id)
                DebugLog.write("earlyData=$earlyData")
                val xrayOk = coreManager.startXray(config, earlyData)
                DebugLog.write("startXray hasil=$xrayOk")
                if (!xrayOk) {
                    state.value = VpnState.ERROR
                    stopSelf()
                    return@launch
                }

                DebugLog.write("membangun VPN Builder...")
                val builder = Builder()
                    .setSession("JefzVPN")
                    .setMtu(1500)
                    .addAddress("10.10.10.2", 24)
                    .addDnsServer("1.1.1.1")
                    .addDnsServer("8.8.8.8")
                    .addRoute("0.0.0.0", 0)

                // Hindari loop: paket menuju server tunnel sendiri harus lewat jaringan asli,
                // bukan masuk lagi ke TUN.
                builder.allowFamily(android.system.OsConstants.AF_INET)

                // WAJIB: xray berjalan di UID app ini. Tanpa pengecualian, koneksinya ke
                // server tunnel masuk lagi ke TUN (loop) dan tidak ada trafik yang lewat.
                try {
                    builder.addDisallowedApplication(packageName)
                } catch (e: Exception) {
                    DebugLog.write("Gagal exclude app sendiri: ${e.message}")
                }

                // Split-tunneling: aplikasi yang dipilih user di pengaturan tetap pakai
                // jaringan asli, tidak lewat tunnel sama sekali.
                val excluded = (application as JefzVpnApp).appSettings.excludedPackages.value
                excluded.forEach { pkg ->
                    try {
                        builder.addDisallowedApplication(pkg)
                    } catch (e: Exception) {
                        DebugLog.write("Skip exclude app $pkg: ${e.message}")
                    }
                }

                DebugLog.write("establish()...")
                tunInterface = builder.establish()
                val fd = tunInterface?.fd
                DebugLog.write("establish() hasil fd=$fd")
                if (fd == null) {
                    state.value = VpnState.ERROR
                    stopSelf()
                    return@launch
                }

                DebugLog.write("startTun fd=$fd...")
                val tunOk = coreManager.startTun(fd)
                DebugLog.write("startTun hasil=$tunOk")
                if (!tunOk) {
                    state.value = VpnState.ERROR
                    stopSelf()
                    return@launch
                }

                state.value = VpnState.CONNECTED
                startForeground(NOTIF_ID, buildNotification(connecting = false))
                startSpeedTracking()
                DebugLog.write("CONNECTED")
                diagJob?.cancel()
                diagJob = scope.launch {
                    delay(2500)
                    DebugLog.write("DIAG xray hidup=${coreManager.xrayAlive()}")
                    var socks = coreManager.socksSelfTest()
                    DebugLog.write("DIAG tes SOCKS->server: $socks")
                    if (earlyData && !socks.startsWith("OK")) {
                        // Server mungkin tidak mendukung early data: coba ulang tanpa itu.
                        DebugLog.write("DIAG early data diduga gagal, xray dimulai ulang tanpa early data")
                        coreManager.restartXray(config, false)
                        delay(1500)
                        socks = coreManager.socksSelfTest()
                        DebugLog.write("DIAG tes ulang tanpa early data: $socks")
                        if (socks.startsWith("OK")) {
                            settings.setEarlyDataBroken(config.id, true)
                            DebugLog.write("DIAG early data dimatikan permanen untuk server ini")
                        }
                    }
                    DebugLog.write("DIAG tes DNS via xray: ${coreManager.dnsSelfTest()}")
                    delay(20000)
                    DebugLog.write("DIAG xray hidup=${coreManager.xrayAlive()} (T+20s)")
                    DebugLog.write("DIAG xray.log:\n${coreManager.xrayLogTail(25)}")
                    DebugLog.write("DIAG hev.log:\n${coreManager.hevLogTail(30)}")
                }
            } catch (e: Throwable) {
                DebugLog.write("ERROR saat connect(): ${e.stackTraceToString()}")
                state.value = VpnState.ERROR
                stopSelf()
            }
        }
    }

    /** Hitung throughput live dari selisih TrafficStats total device tiap 1 detik. */
    private fun startSpeedTracking() {
        speedJob?.cancel()
        speedJob = scope.launch {
            var lastRx = TrafficStats.getTotalRxBytes()
            var lastTx = TrafficStats.getTotalTxBytes()
            while (isActive) {
                delay(1000)
                val rx = TrafficStats.getTotalRxBytes()
                val tx = TrafficStats.getTotalTxBytes()
                if (rx >= 0 && tx >= 0) {
                    speed.value = SpeedStats(
                        downBytesPerSec = (rx - lastRx).coerceAtLeast(0),
                        upBytesPerSec = (tx - lastTx).coerceAtLeast(0)
                    )
                    lastRx = rx
                    lastTx = tx
                }
            }
        }
    }

    private fun disconnect() {
        diagJob?.cancel()
        speedJob?.cancel()
        speed.value = SpeedStats()
        coreManager.stop()
        tunInterface?.close()
        tunInterface = null
        state.value = VpnState.DISCONNECTED
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        disconnect()
        super.onRevoke()
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(connecting: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = getString(if (connecting) R.string.notif_connecting else R.string.notif_connected)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("JefzVPN")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }
}
