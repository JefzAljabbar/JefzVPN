package com.jefz.jefzvpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.TrafficStats
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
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
import java.util.Locale

enum class VpnState { DISCONNECTED, CONNECTING, CONNECTED, ERROR }

/** Kecepatan live dalam bytes/detik, dihitung dari selisih TrafficStats tiap 1 detik. */
data class SpeedStats(val downBytesPerSec: Long = 0, val upBytesPerSec: Long = 0)

fun formatSpeed(bytesPerSec: Long): String {
    val kb = bytesPerSec / 1024.0
    return if (kb < 1000) String.format(Locale.US, "%.0f KB/s", kb) else String.format(Locale.US, "%.1f MB/s", kb / 1024.0)
}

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
    private var debugJob: kotlinx.coroutines.Job? = null
    private var activeConfig: ServerConfig? = null
    private var activeDebug = false
    private var activeYt: ServerConfig? = null
    private var xrayRestarts = 0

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
                if (config != null && state.value == VpnState.CONNECTED) {
                    switchServer(config)
                } else if (config != null) {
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
                val debug = settings.debug.value
                val ytConfig = settings.youtubeServerId.value?.let { id ->
                    (application as JefzVpnApp).repository.servers.value.firstOrNull { it.id == id && it.id != config.id }
                }
                activeConfig = config
                activeDebug = debug
                activeYt = ytConfig
                DebugLog.write("server YouTube: ${ytConfig?.displayName ?: "-"}")
                xrayRestarts = 0
                if (!coreManager.startXray(config, debug, ytConfig)) return@launch fail("xray gagal start")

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
                DebugLog.write("CONNECTED debug=$debug")
                debugJob?.cancel()
                if (debug) {
                    debugJob = scope.launch {
                        while (isActive) {
                            delay(2000)
                            val t = coreManager.drainXrayLog()
                            if (t.isNotBlank()) DebugLog.write("xray:\n$t")
                        }
                    }
                }
            } catch (e: Throwable) {
                fail("ERROR: ${e.stackTraceToString()}")
            }
        }
    }

    /** Ganti server saat sudah terhubung: TUN tetap, hanya xray dimulai ulang. */
    private fun switchServer(config: ServerConfig) {
        val app = application as JefzVpnApp
        val yt = app.appSettings.youtubeServerId.value?.let { id ->
            app.repository.servers.value.firstOrNull { it.id == id && it.id != config.id }
        }
        activeConfig = config
        activeYt = yt
        xrayRestarts = 0
        DebugLog.write("ganti server: ${config.displayName} (${config.protocol}), YouTube: ${yt?.displayName ?: "-"}")
        scope.launch { coreManager.restartXray(config, activeDebug, yt) }
    }

    private fun fail(msg: String) {
        DebugLog.write(msg)
        state.value = VpnState.ERROR
        stopSelf()
    }

    /**
     * Kecepatan + pemakaian data dari byte UID app ini: itu persis trafik xray <-> server tunnel
     * (TrafficStats total device akan menghitung ganda karena ada antarmuka TUN).
     */
    private fun startSpeedTracking() {
        speedJob?.cancel()
        val uid = android.os.Process.myUid()
        val nm = getSystemService(NotificationManager::class.java)
        val app = application as JefzVpnApp
        val usage = app.usage
        speedJob = scope.launch {
            var lastRx = TrafficStats.getUidRxBytes(uid)
            var lastTx = TrafficStats.getUidTxBytes(uid)
            var tick = 0
            var lastKey = ""
            while (isActive) {
                delay(1000)
                val rx = TrafficStats.getUidRxBytes(uid)
                val tx = TrafficStats.getUidTxBytes(uid)
                if (rx < 0 || tx < 0) continue
                val down = (rx - lastRx).coerceAtLeast(0)
                val up = (tx - lastTx).coerceAtLeast(0)
                lastRx = rx
                lastTx = tx
                speed.value = SpeedStats(down, up)
                usage.add(down + up)
                tick++
                if (tick % 10 == 0) usage.flush()
                // Watchdog: kalau xray berhenti sendiri, hidupkan lagi (maks. 5x per sesi).
                if (tick % 5 == 0 && !coreManager.xrayAlive() && xrayRestarts < 5) {
                    activeConfig?.let {
                        xrayRestarts++
                        DebugLog.write("xray berhenti, mulai ulang ($xrayRestarts)")
                        coreManager.startXray(it, activeDebug, activeYt)
                    }
                }
                val key = formatSpeed(down) + formatSpeed(up) + app.appSettings.speedLayout.value
                if (key != lastKey) {
                    lastKey = key
                    nm.notify(NOTIF_ID, buildNotification(false, down, up))
                }
            }
        }
    }

    private fun disconnect() {
        debugJob?.cancel()
        speedJob?.cancel()
        speed.value = SpeedStats()
        (application as JefzVpnApp).usage.flush()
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

    /** Ikon status bar = angka kecepatan unduh (K/M). Tombol "Off" di notifikasi yang dibentangkan. */
    private fun buildNotification(connecting: Boolean, down: Long = 0, up: Long = 0): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val off = PendingIntent.getService(
            this, 1, Intent(this, JefzVpnService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("JefzVPN")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Off", off)
        if (connecting) {
            b.setSmallIcon(R.drawable.ic_stat_key).setContentText(getString(R.string.notif_connecting))
        } else {
            b.setSmallIcon(IconCompat.createWithBitmap(speedIcon(down, (application as JefzVpnApp).appSettings.speedLayout.value == 1)))
                .setContentText("↓ ${formatSpeed(down)}   ↑ ${formatSpeed(up)}")
        }
        return b.build()
    }

    /** Ukuran font TETAP (dihitung dari teks terlebar) supaya ikon tidak berubah-ubah besarnya. */
    private fun speedIcon(bytesPerSec: Long, vertical: Boolean): Bitmap {
        val kb = bytesPerSec / 1024.0
        val (num, unit) = when {
            kb < 1000 -> String.format(Locale.US, "%.0f", kb) to "KB/s"
            kb < 10_240 -> String.format(Locale.US, "%.1f", kb / 1024.0) to "MB/s"
            else -> String.format(Locale.US, "%.0f", kb / 1024.0).take(3) to "MB/s"
        }
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 700, false)
            else Typeface.DEFAULT_BOLD
            textScaleX = 0.9f
            letterSpacing = -0.03f
            textAlign = Paint.Align.CENTER
        }
        p.textSize = 100f
        if (vertical) {
            // Dua baris (angka di atas, satuan di bawah), sama besar.
            val size = minOf(46f, 94f / p.measureText("MB/s") * 100f)
            p.textSize = size
            val cap = size * 0.72f
            val gap = size * 0.2f
            val top = (96f - (2 * cap + gap)) / 2f
            c.drawText(num, 48f, top + cap, p)
            c.drawText(unit, 48f, top + 2 * cap + gap, p)
        } else {
            val size = 94f / p.measureText("888 MB/s") * 100f
            p.textSize = size
            c.drawText("$num $unit", 48f, (96f + size * 0.72f) / 2f, p)
        }
        return bmp
    }
}
