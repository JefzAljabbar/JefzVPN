package com.jefz.jefzvpn.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jefz.jefzvpn.core.ConfigParser
import com.jefz.jefzvpn.core.DebugLog
import com.jefz.jefzvpn.core.PingTester
import com.jefz.jefzvpn.core.ServerConfig
import com.jefz.jefzvpn.data.AppSettingsRepository
import com.jefz.jefzvpn.data.ConfigRepository
import com.jefz.jefzvpn.data.UsageStore
import com.jefz.jefzvpn.vpn.JefzVpnService
import com.jefz.jefzvpn.vpn.SpeedStats
import com.jefz.jefzvpn.vpn.VpnState
import com.jefz.jefzvpn.vpn.formatSpeed
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JefzVpnApp(
    repository: ConfigRepository,
    appSettings: AppSettingsRepository,
    usage: UsageStore,
    incomingLink: String?,
    onRequestConnect: (String) -> Unit,
    onDisconnect: () -> Unit
) {
    val servers by repository.servers.collectAsState()
    val activeId by repository.activeServerId.collectAsState()
    val vpnState by JefzVpnService.state.collectAsState()
    val speed by JefzVpnService.speed.collectAsState()
    val usageSummary by usage.summary.collectAsState()
    val debug by appSettings.debug.collectAsState()
    val ytServerId by appSettings.youtubeServerId.collectAsState()
    val locked by appSettings.locked.collectAsState()
    val speedVertical by appSettings.speedLayout.collectAsState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val glass = LocalGlass.current
    // Tema kaca: tanpa bayangan (container transparan membuat bayangan tampak seperti tombol ganda), diganti garis tepi.
    val fabElevation = if (glass) FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
    else FloatingActionButtonDefaults.elevation()
    val glassEdge = Color.White.copy(alpha = 0.35f)
    fun Modifier.fabEdge(shape: androidx.compose.ui.graphics.Shape): Modifier =
        if (glass) this.border(1.dp, glassEdge, shape) else this

    var showAddSheet by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf<ServerConfig?>(null) }
    var showExcludeSheet by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var dialOpen by remember { mutableStateOf(false) }
    var clearTick by remember { mutableIntStateOf(0) }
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

    LaunchedEffect(servers.map { it.id }) { servers.forEach { testPing(it) } }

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
            DebugLog.clear()
            clearTick++
            onRequestConnect(id)
        } else {
            errorText = "Pilih server dulu dari daftar."
        }
    }

    BackHandler(enabled = showLog) { showLog = false }
    LaunchedEffect(showLog) { dialOpen = false }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            // Geser kanan -> kiri membuka log.
            modifier = Modifier.onHorizontalSwipe(toLeft = true) { showLog = true },
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text("JefzVPN", fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    actions = {
                        IconButton(onClick = { appSettings.cycleTheme() }) {
                            Icon(Icons.Filled.Palette, contentDescription = "Tema")
                        }
                        IconButton(onClick = { appSettings.toggleLock() }) {
                            Icon(
                                if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                contentDescription = "Kunci",
                                tint = if (locked) MaterialTheme.colorScheme.primary else LocalContentColor.current
                            )
                        }
                    }
                )
            }
        ) { padding ->
            Column(modifier = Modifier.padding(padding).fillMaxSize()) {
                ConnectionCard(
                    state = vpnState,
                    speed = speed,
                    usage = usageSummary,
                    activeServerName = servers.firstOrNull { it.id == activeId }?.displayName,
                    speedVertical = speedVertical == 1,
                    onToggleSpeedLayout = { appSettings.toggleSpeedLayout() }
                )

                if (servers.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Belum ada server. Tekan + untuk menambah.")
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(bottom = 160.dp)) {
                        items(servers, key = { it.id }) { server ->
                            ServerRow(
                                server = server,
                                selected = server.id == activeId,
                                pingMs = pingResults[server.id],
                                locked = locked,
                                onSelect = {
                                    // Boleh ganti server saat terhubung: layanan hanya memulai ulang xray.
                                    if (!locked && server.id != activeId) {
                                        repository.setActive(server.id)
                                        if (vpnState == VpnState.CONNECTED) onRequestConnect(server.id)
                                    }
                                },
                                onDelete = { if (!locked) repository.remove(server.id) },
                                onEdit = { if (!locked) { editingServer = server; showAddSheet = true } },
                                onRetestPing = { testPing(server) },
                                isYoutube = server.id == ytServerId,
                                onToggleYoutube = {
                                    if (!locked) {
                                    val on = server.id != ytServerId
                                    appSettings.setYoutubeServer(if (on) server.id else null)
                                    Toast.makeText(
                                        context,
                                        if (on) "\"${server.displayName}\" dipakai untuk YouTube (berlaku saat connect berikutnya)"
                                        else "Server YouTube dimatikan",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    }
                                },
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

        AnimatedVisibility(
            visible = showLog,
            enter = slideInHorizontally(initialOffsetX = { it }),
            exit = slideOutHorizontally(targetOffsetX = { it })
        ) {
            LogViewerSheet(
                clearTick = clearTick,
                debug = debug,
                onDebug = { appSettings.setDebug(it) },
                onClose = { showLog = false }
            )
        }

        // Start/Stop mengambang: selalu di atas, termasuk di atas panel log.
        val running = vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING
        ExtendedFloatingActionButton(
            onClick = { if (!locked) toggleVpn() },
            icon = { Icon(if (running) Icons.Filled.Stop else Icons.Filled.PlayArrow, contentDescription = null) },
            text = { Text(if (running) "Stop" else "Start") },
            containerColor = if (running) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
            elevation = fabElevation,
            modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(16.dp)
                .alpha(if (locked) 0.45f else 1f)
                .fabEdge(FloatingActionButtonDefaults.extendedFabShape)
        )

        // Tombol +: buka/tutup menu (scan QR, split tunneling, tambah server). Di halaman log jadi hapus log.
        Column(
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AnimatedVisibility(
                visible = dialOpen && !showLog && !locked,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SmallFloatingActionButton(onClick = {
                        dialOpen = false
                        qrLauncher.launch(ScanOptions().setPrompt("Arahkan ke QR config").setBeepEnabled(false))
                    }, elevation = fabElevation, modifier = Modifier.fabEdge(FloatingActionButtonDefaults.smallShape)
                    ) { Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan QR") }
                    SmallFloatingActionButton(onClick = {
                        dialOpen = false
                        showExcludeSheet = true
                    }, elevation = fabElevation, modifier = Modifier.fabEdge(FloatingActionButtonDefaults.smallShape)
                    ) { Icon(Icons.Filled.CallSplit, contentDescription = "Split tunneling") }
                    SmallFloatingActionButton(onClick = {
                        dialOpen = false
                        editingServer = null
                        showAddSheet = true
                    }, elevation = fabElevation, modifier = Modifier.fabEdge(FloatingActionButtonDefaults.smallShape)
                    ) { Icon(Icons.Filled.Dns, contentDescription = "Tambah server") }
                }
            }
            FloatingActionButton(
                onClick = {
                    if (!locked) {
                        if (showLog) {
                            DebugLog.clear()
                            clearTick++
                        } else {
                            dialOpen = !dialOpen
                        }
                    }
                },
                elevation = fabElevation,
                modifier = Modifier.alpha(if (locked) 0.45f else 1f).fabEdge(FloatingActionButtonDefaults.shape)
            ) {
                Icon(
                    when {
                        showLog -> Icons.Filled.Delete
                        dialOpen -> Icons.Filled.Close
                        else -> Icons.Filled.Add
                    },
                    contentDescription = null
                )
            }
        }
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
private fun ConnectionCard(
    state: VpnState, speed: SpeedStats, usage: UsageStore.Summary, activeServerName: String?,
    speedVertical: Boolean, onToggleSpeedLayout: () -> Unit
) {
    val (label, color) = when (state) {
        VpnState.CONNECTED -> "Terhubung" to MaterialTheme.colorScheme.primary
        VpnState.CONNECTING -> "Menghubungkan…" to MaterialTheme.colorScheme.tertiary
        VpnState.ERROR -> "Gagal terhubung" to MaterialTheme.colorScheme.error
        VpnState.DISCONNECTED -> "Terputus" to MaterialTheme.colorScheme.outline
    }
    Card(
        modifier = Modifier.padding(16.dp).fillMaxWidth(),
        border = if (LocalGlass.current) BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)) else null
    ) {
        Column(modifier = Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(label, color = color, fontWeight = FontWeight.Bold)
                Text(activeServerName ?: "Pilih server dari daftar", style = MaterialTheme.typography.bodySmall)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state == VpnState.CONNECTED) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("↓ ${formatSpeed(speed.downBytesPerSec)}", style = MaterialTheme.typography.bodySmall)
                        Text("↑ ${formatSpeed(speed.upBytesPerSec)}", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text("Kecepatan", style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = onToggleSpeedLayout, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(
                        if (speedVertical) "Ikon: Vertikal" else "Ikon: Horizontal",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            Row(Modifier.fillMaxWidth()) {
                UsageCell("Today", usage.today)
                UsageCell("Yesterday", usage.yesterday)
                UsageCell("This week", usage.week)
            }
            Row(Modifier.fillMaxWidth()) {
                UsageCell("This month", usage.month)
                UsageCell("This year", usage.year)
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RowScope.UsageCell(label: String, bytes: Long) {
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(formatBytes(bytes), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

private fun formatBytes(b: Long): String = when {
    b < 1_048_576L -> "%.0f KB".format(b / 1024.0)
    b < 1_073_741_824L -> "%.1f MB".format(b / 1_048_576.0)
    else -> "%.2f GB".format(b / 1_073_741_824.0)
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
    locked: Boolean,
    isYoutube: Boolean,
    onToggleYoutube: () -> Unit,
    onCopy: () -> Unit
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
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = { Text(server.displayName) },
        supportingContent = { Text("${server.protocol} · ${server.network} · ${server.address}:${server.port}") },
        leadingContent = { RadioButton(selected = selected, onClick = onSelect, enabled = !locked) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isYoutube) {
                    Text("YT", color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                }
                Text(
                    pingLabel,
                    color = pingColor,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.clickable(onClick = onRetestPing)
                )
                IconButton(onClick = onEdit, enabled = !locked) { Icon(Icons.Filled.Edit, contentDescription = "Edit") }
                Box {
                    IconButton(onClick = { menuOpen = true }, enabled = !locked) { Icon(Icons.Filled.MoreVert, contentDescription = "Menu") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(if (isYoutube) "Matikan server YouTube" else "Pakai untuk YouTube") },
                            onClick = { menuOpen = false; onToggleYoutube() }
                        )
                        DropdownMenuItem(
                            text = { Text("Salin link") },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                            onClick = { menuOpen = false; onCopy() }
                        )
                        DropdownMenuItem(
                            text = { Text("Hapus") },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
        },
        modifier = Modifier.clickable(enabled = !locked, onClick = onSelect)
    )
    HorizontalDivider()
}
