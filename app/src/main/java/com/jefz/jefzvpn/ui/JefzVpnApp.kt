package com.jefz.jefzvpn.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jefz.jefzvpn.core.ConfigParser
import com.jefz.jefzvpn.core.ServerConfig
import com.jefz.jefzvpn.data.ConfigRepository
import com.jefz.jefzvpn.vpn.VpnState
import com.jefz.jefzvpn.vpn.JefzVpnService
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
fun JefzVpnApp(
    repository: ConfigRepository,
    incomingLink: String?,
    onRequestConnect: (String) -> Unit,
    onDisconnect: () -> Unit
) {
    val servers by repository.servers.collectAsState()
    val activeId by repository.activeServerId.collectAsState()
    val vpnState by JefzVpnService.state.collectAsState()

    var showAddSheet by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // Tangani link vmess://vless://trojan:// yang membuka app ini langsung
    LaunchedEffect(incomingLink) {
        incomingLink?.let { link ->
            runCatching { ConfigParser.parse(link) }
                .onSuccess { repository.add(it) }
                .onFailure { errorText = "Gagal membaca link: ${it.message}" }
        }
    }

    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { raw ->
            runCatching { ConfigParser.parse(raw) }
                .onSuccess { repository.add(it) }
                .onFailure { errorText = "QR tidak valid: ${it.message}" }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("JefzVPN", fontWeight = FontWeight.Bold) })
        },
        floatingActionButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(onClick = {
                    qrLauncher.launch(ScanOptions().setPrompt("Arahkan ke QR config").setBeepEnabled(false))
                }) { Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan QR") }
                FloatingActionButton(onClick = { showAddSheet = true }) {
                    Icon(Icons.Filled.Add, contentDescription = "Tambah server")
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            ConnectionBar(
                state = vpnState,
                activeServerName = servers.firstOrNull { it.id == activeId }?.displayName,
                onToggle = {
                    val id = activeId
                    if (vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING) {
                        onDisconnect()
                    } else if (id != null) {
                        onRequestConnect(id)
                    }
                }
            )

            if (servers.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Belum ada server. Tambahkan lewat tombol + atau scan QR.")
                }
            } else {
                LazyColumn {
                    items(servers, key = { it.id }) { server ->
                        ServerRow(
                            server = server,
                            selected = server.id == activeId,
                            onSelect = { repository.setActive(server.id) },
                            onDelete = { repository.remove(server.id) }
                        )
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        AddServerSheet(
            onDismiss = { showAddSheet = false },
            onPasteLink = { link ->
                runCatching { ConfigParser.parse(link) }
                    .onSuccess { repository.add(it); showAddSheet = false }
                    .onFailure { errorText = "Link tidak valid: ${it.message}" }
            },
            onManualSave = { config -> repository.add(config); showAddSheet = false }
        )
    }

    errorText?.let { msg ->
        AlertDialog(
            onDismissRequest = { errorText = null },
            confirmButton = { TextButton(onClick = { errorText = null }) { Text("OK") } },
            title = { Text("Oops") },
            text = { Text(msg) }
        )
    }
}

@Composable
private fun ConnectionBar(state: VpnState, activeServerName: String?, onToggle: () -> Unit) {
    val (label, color) = when (state) {
        VpnState.CONNECTED -> "Terhubung" to MaterialTheme.colorScheme.primary
        VpnState.CONNECTING -> "Menghubungkan…" to MaterialTheme.colorScheme.tertiary
        VpnState.ERROR -> "Gagal terhubung" to MaterialTheme.colorScheme.error
        VpnState.DISCONNECTED -> "Terputus" to MaterialTheme.colorScheme.outline
    }
    Card(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(label, color = color, fontWeight = FontWeight.Bold)
                Text(activeServerName ?: "Pilih server dari daftar", style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onToggle, enabled = activeServerName != null || state != VpnState.DISCONNECTED) {
                Text(if (state == VpnState.DISCONNECTED || state == VpnState.ERROR) "Connect" else "Disconnect")
            }
        }
    }
}

@Composable
private fun ServerRow(
    server: ServerConfig,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    ListItem(
        headlineContent = { Text(server.displayName) },
        supportingContent = { Text("${server.protocol} · ${server.network} · ${server.address}:${server.port}") },
        leadingContent = { RadioButton(selected = selected, onClick = onSelect) },
        trailingContent = {
            IconButton(onClick = onDelete) { Text("✕") }
        },
        modifier = Modifier.clickable(onClick = onSelect)
    )
    Divider()
}
