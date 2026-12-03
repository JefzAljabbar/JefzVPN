package com.jefz.jefzvpn.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jefz.jefzvpn.core.CfIpScanner
import com.jefz.jefzvpn.core.ServerConfig

/** Dialog "Cari IP tercepat": memindai IP Cloudflare lalu menawarkan yang paling rendah latensinya. */
@Composable
fun CleanIpDialog(
    server: ServerConfig,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var progress by remember { mutableStateOf(0 to 1) }
    var results by remember { mutableStateOf<List<CfIpScanner.Result>?>(null) }

    LaunchedEffect(server.id) {
        results = CfIpScanner.scan(server) { d, t -> progress = d to t }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cari IP tercepat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val list = results
                if (!server.tls) {
                    Text("Hanya untuk server TLS (Cloudflare).")
                } else if (list == null) {
                    Text("Menguji ${progress.first}/${progress.second} IP (TLS + WebSocket)...")
                    LinearProgressIndicator(
                        progress = progress.first / progress.second.toFloat(),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (list.isEmpty()) {
                    Text("Tidak ada IP yang lolos. Cek koneksi internet, lalu coba lagi.")
                } else {
                    Text("Terbaik (total waktu connect + TLS + WS). IP saat ini: ${server.address}")
                    list.forEach { r ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${r.ip}  ·  ${r.ms} ms")
                            TextButton(onClick = { onApply(r.ip); onDismiss() }) {
                                Text(if (r.ip == server.address) "Sekarang" else "Pakai")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } }
    )
}
