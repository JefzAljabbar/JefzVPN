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
import com.jefz.jefzvpn.core.Network
import com.jefz.jefzvpn.data.AppSettingsRepository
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
        DebugLog.write("connect: ${config.displayName} (${config.protocol})")
        scope.launch {
            try {
                val settings = (application as JefzVpnApp).appSettings
                val earlyData = config.network == Network.WS && !settings.isEarlyDataBroken(config.id)
                if (!coreManager.startXray(config, earlyData)) return@launch fail("xray gagal start")

                val builder = Builder()
                    .setSession("JefzVPN")
                    .setMtu(1500)
                    .addAddress("10.10.10.2", 24)
                    .addDnsServer("1.1.1.1")
                    .addDnsServer("8.8.8.8")
                    .addRoute("0.0.0.0", 0)
                // xray berjalan di UID app ini: wajib dikecualikan agar tidak loop ke TUN.
                (settings.excludedPackages.value + packageName).forEach { pkg ->
                    try {
                        builder.addDisallowedApplication(pkg)
                    } catch (e: Exception) {
                        DebugLog.write("skip exclude $pkg: ${e.message}")
                    }
                }
                tunInterface = builder.establish()
                val fd = tunInterface?.fd ?: return@launch fail("establish gagal")
                if (!coreManager.startTun(fd)) return@launch fail("hev gagal start")

                state.value = VpnState.CONNECTED
                startForeground(NOTIF_ID, buildNotification(connecting = false))
                startSpeedTracking()
                DebugLog.write("CONNECTED earlyData=$earlyData")
                diagJob?.cancel()
                if (earlyData) diagJob = scope.launch { checkEarlyData(config, settings) }
            } catch (e: Throwable) {
                fail("ERROR: ${e.stackTraceToString()}")
            }
        }
    }

    private fun fail(msg: String) {
        DebugLog.write(msg)
        state.value = VpnState.ERROR
        stopSelf()
    }

    /** Server tanpa dukungan early data: restart xray tanpa itu dan ingat untuk seterusnya. */
    private suspend fun checkEarlyData(config: ServerConfig, settings: AppSettingsRepository) {
        delay(2500)
        val r = coreManager.socksSelfTest()
        if (r.startsWith("OK")) return
        DebugLog.write("early data gagal ($r), uji ulang tanpa early data\n${coreManager.xrayLogTail()}")
        coreManager.restartXray(config, false)
        delay(1500)
        if (coreManager.socksSelfTest().startsWith("OK")) {
            settings.setEarlyDataBroken(config.id, true)
            DebugLog.write("early data dimatikan untuk server ini")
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
