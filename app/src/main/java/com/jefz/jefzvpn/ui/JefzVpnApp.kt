package com.jefz.jefzvpn.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jefz.jefzvpn.core.ConfigParser
import com.jefz.jefzvpn.core.PingTester
import com.jefz.jefzvpn.core.ServerConfig
import com.jefz.jefzvpn.data.AppSettingsRepository
import com.jefz.jefzvpn.data.ConfigRepository
import com.jefz.jefzvpn.vpn.SpeedStats
import com.jefz.jefzvpn.vpn.VpnState
import com.jefz.jefzvpn.vpn.JefzVpnService
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JefzVpnApp(
    repository: ConfigRepository,
    appSettings: AppSettingsRepository,
    incomingLink: String?,
    onRequestConnect: (String) -> Unit,
    onDisconnect: () -> Unit
) {
    val servers by repository.servers.collectAsState()
    val activeId by repository.activeServerId.collectAsState()
    val vpnState by JefzVpnService.state.collectAsState()
    val speed by JefzVpnService.speed.collectAsState()
    val muxEnabled by appSettings.muxEnabled.collectAsState()
    val ytDirect by appSettings.youtubeDirect.collectAsState()
    var scanServer by remember { mutableStateOf<ServerConfig?>(null) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    var showAddSheet by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<ServerConfig?>(null) }
    var showExcludeSheet by remember { mutableStateOf(false) }
    var showLogSheet by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    // id server -> ping ms (null = belum dites, -1 = gagal)
    var pingResults by remember { mutableStateOf<Map<String, Int?>>(emptyMap()) }
    val scope = rememberCoroutineScope()

    fun testPing(server: ServerConfig) {
        scope.launch {
            val result = PingTester.measure(server.address, server.port)
            pingResults = pingResults + (server.id to result)
        }
    }

    // Tes ping otomatis tiap kali daftar server berubah (baru ditambah / dihapus)
    LaunchedEffect(servers.map { it.id }) {
        servers.forEach { testPing(it) }
    }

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

    val toggleVpn: () -> Unit = {
        val id = activeId
        if (vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING) {
            onDisconnect()
        } else if (id != null) {
            onRequestConnect(id)
        } else {
            errorText = "Pilih server dulu dari daftar."
        }
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("JefzVPN", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { showLogSheet = true }) {
                        Icon(Icons.Filled.BugReport, contentDescription = "Log")
                    }
                    IconButton(onClick = { showExcludeSheet = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Split tunneling")
                    }
                }
            )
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
                speed = speed,
                activeServerName = servers.firstOrNull { it.id == activeId }?.displayName,
                onToggle = toggleVpn
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Mux", fontWeight = FontWeight.Bold)
                    Text(
                        "Hanya untuk server xray asli. Server Cloudflare Worker umumnya TIDAK mendukung Mux: kalau internet mati setelah diaktifkan, matikan lagi. Berlaku saat connect berikutnya.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(checked = muxEnabled, onCheckedChange = { appSettings.setMux(it) })
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("YouTube langsung", fontWeight = FontWeight.Bold)
                    Text(
                        "YouTube/Google Video tidak lewat tunnel (kecepatan penuh, bebas masalah IP server). Memakai kuota jaringan asli. Berlaku saat connect berikutnya.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(checked = ytDirect, onCheckedChange = { appSettings.setYoutubeDirect(it) })
            }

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
                            pingMs = pingResults[server.id],
                            onSelect = { repository.setActive(server.id) },
                            onDelete = { repository.remove(server.id) },
                            onEdit = { editingServer = server; showAddSheet = true },
                            onRetestPing = { testPing(server) },
                            onScan = { scanServer = server },
                            onCopy = {
                                clipboard.setText(AnnotatedString(ConfigParser.toLink(server)))
                                Toast.makeText(context, "Link \"${server.displayName}\" disalin", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }
    }

    if (showLogSheet) {
        LogViewerSheet(onDismiss = { showLogSheet = false })
    }

    // Tombol Start/Stop mengambang: selalu di atas, termasuk di atas panel log.
    val running = vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING
    ExtendedFloatingActionButton(
        onClick = toggleVpn,
        icon = { Icon(if (running) Icons.Filled.Stop else Icons.Filled.PlayArrow, contentDescription = null) },
        text = { Text(if (running) "Stop" else "Start") },
        containerColor = if (running) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)
    )
    }

    scanServer?.let { sv ->
        CleanIpDialog(
            server = sv,
            onApply = { ip ->
                repository.update(sv.copy(address = ip))
                Toast.makeText(context, "IP diganti ke $ip", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { scanServer = null }
        )
    }

    if (showAddSheet) {
        AddServerSheet(
            editing = editingServer,
            onDismiss = { showAddSheet = false; editingServer = null },
            onPasteLink = { link ->
                runCatching { ConfigParser.parse(link) }
                    .onSuccess { repository.add(it); showAddSheet = false }
                    .onFailure { errorText = "Link tidak valid: ${it.message}" }
            },
            onManualSave = { config ->
                if (editingServer != null) repository.update(config) else repository.add(config)
                showAddSheet = false
                editingServer = null
            }
        )
    }

    if (showExcludeSheet) {
        AppExcludeSheet(appSettings = appSettings, onDismiss = { showExcludeSheet = false })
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
private fun ConnectionBar(state: VpnState, speed: SpeedStats, activeServerName: String?, onToggle: () -> Unit) {
    val (label, color) = when (state) {
        VpnState.CONNECTED -> "Terhubung" to MaterialTheme.colorScheme.primary
        VpnState.CONNECTING -> "Menghubungkan…" to MaterialTheme.colorScheme.tertiary
        VpnState.ERROR -> "Gagal terhubung" to MaterialTheme.colorScheme.error
        VpnState.DISCONNECTED -> "Terputus" to MaterialTheme.colorScheme.outline
    }
    Card(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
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
            if (state == VpnState.CONNECTED) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("↓ ${formatSpeed(speed.downBytesPerSec)}", style = MaterialTheme.typography.bodySmall)
                    Text("↑ ${formatSpeed(speed.upBytesPerSec)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private fun formatSpeed(bytesPerSec: Long): String {
    val kb = bytesPerSec / 1024.0
    return if (kb < 1024) "%.0f KB/s".format(kb) else "%.1f MB/s".format(kb / 1024.0)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ServerRow(
    server: ServerConfig,
    selected: Boolean,
    pingMs: Int?,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onRetestPing: () -> Unit,
    onCopy: () -> Unit,
    onScan: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val pingLabel = when {
        pingMs == null -> "…"
        pingMs < 0 -> "timeout"
        else -> "${pingMs}ms"
    }
    val pingColor = when {
        pingMs == null -> MaterialTheme.colorScheme.outline
        pingMs < 0 -> MaterialTheme.colorScheme.error
        pingMs < 150 -> MaterialTheme.colorScheme.primary
        pingMs < 400 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }

    ListItem(
        headlineContent = { Text(server.displayName) },
        supportingContent = { Text("${server.protocol} · ${server.network} · ${server.address}:${server.port}") },
        leadingContent = { RadioButton(selected = selected, onClick = onSelect) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    pingLabel,
                    color = pingColor,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.clickable(onClick = onRetestPing)
                )
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Edit") }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Menu") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Salin link") },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                            onClick = { menuOpen = false; onCopy() }
                        )
                        DropdownMenuItem(
                            text = { Text("Cari IP tercepat") },
                            onClick = { menuOpen = false; onScan() }
                        )
                        DropdownMenuItem(
                            text = { Text("Hapus") },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
        },
        modifier = Modifier.clickable(onClick = onSelect)
    )
    Divider()
}
