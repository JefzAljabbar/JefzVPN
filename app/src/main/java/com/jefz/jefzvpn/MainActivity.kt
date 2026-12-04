package com.jefz.jefzvpn

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.jefz.jefzvpn.core.DebugLog
import com.jefz.jefzvpn.ui.AppTheme
import com.jefz.jefzvpn.ui.JefzTheme
import com.jefz.jefzvpn.ui.JefzVpnApp as JefzVpnRoot
import com.jefz.jefzvpn.vpn.JefzVpnService

class MainActivity : ComponentActivity() {

    private var pendingServerId: String? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            pendingServerId?.let { startVpn(it) }
        }
        pendingServerId = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Jika app dibuka dari link vmess://, vless://, trojan://, link akan ditangani di JefzVpnRoot.
        val sharedLink = intent?.dataString

        val app = application as JefzVpnApp
        setContent {
            val theme by app.appSettings.theme.collectAsState()
            JefzTheme(AppTheme.values()[theme]) {
                JefzVpnRoot(
                    repository = app.repository,
                    appSettings = app.appSettings,
                    usage = app.usage,
                    incomingLink = sharedLink,
                    onRequestConnect = { serverId -> requestVpnPermissionThenConnect(serverId) },
                    onDisconnect = { stopVpn() }
                )
            }
        }
    }

    private fun requestVpnPermissionThenConnect(serverId: String) {
        DebugLog.write("requestVpnPermissionThenConnect($serverId)")
        val intent = try {
            VpnService.prepare(this)
        } catch (e: Exception) {
            DebugLog.write("VpnService.prepare() error: ${e.stackTraceToString()}")
            return
        }
        if (intent != null) {
            pendingServerId = serverId
            vpnPermissionLauncher.launch(intent)
        } else {
            startVpn(serverId)
        }
    }

    private fun startVpn(serverId: String) {
        DebugLog.write("startVpn($serverId)")
        try {
            val intent = Intent(this, JefzVpnService::class.java).apply {
                action = JefzVpnService.ACTION_CONNECT
                putExtra(JefzVpnService.EXTRA_SERVER_ID, serverId)
            }
            startService(intent)
        } catch (e: Exception) {
            DebugLog.write("startVpn() error: ${e.stackTraceToString()}")
        }
    }

    private fun stopVpn() {
        val intent = Intent(this, JefzVpnService::class.java).apply {
            action = JefzVpnService.ACTION_DISCONNECT
        }
        startService(intent)
    }
}
