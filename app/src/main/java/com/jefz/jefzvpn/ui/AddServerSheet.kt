package com.jefz.jefzvpn.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jefz.jefzvpn.core.Network
import com.jefz.jefzvpn.core.Protocol
import com.jefz.jefzvpn.core.ServerConfig
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddServerSheet(
    onDismiss: () -> Unit,
    onPasteLink: (String) -> Unit,
    onManualSave: (ServerConfig) -> Unit
) {
    var tabIndex by remember { mutableStateOf(0) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            TabRow(selectedTabIndex = tabIndex) {
                Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Paste Link") })
                Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Manual") })
            }
            Spacer(Modifier.height(16.dp))

            if (tabIndex == 0) {
                PasteLinkForm(onPasteLink)
            } else {
                ManualForm(onManualSave)
            }
        }
    }
}

@Composable
private fun PasteLinkForm(onPasteLink: (String) -> Unit) {
    var link by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Tempel link vmess://, vless://, atau trojan://")
        OutlinedTextField(
            value = link,
            onValueChange = { link = it },
            label = { Text("Link config") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
        )
        Button(onClick = { onPasteLink(link) }, modifier = Modifier.fillMaxWidth()) {
            Text("Simpan")
        }
    }
}

@Composable
private fun ManualForm(onManualSave: (ServerConfig) -> Unit) {
    var remark by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("443") }
    var uuidOrPass by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf(Protocol.VLESS) }
    var network by remember { mutableStateOf(Network.WS) }
    var path by remember { mutableStateOf("/") }
    var host by remember { mutableStateOf("") }
    var sni by remember { mutableStateOf("") }
    var tls by remember { mutableStateOf(true) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(remark, { remark = it }, label = { Text("Nama (opsional)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(address, { address = it }, label = { Text("Alamat server") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(port, { port = it }, label = { Text("Port") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(uuidOrPass, { uuidOrPass = it }, label = { Text("UUID / Password") }, modifier = Modifier.fillMaxWidth())

        Text("Protokol")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Protocol.values().forEach {
                FilterChip(selected = protocol == it, onClick = { protocol = it }, label = { Text(it.name) })
            }
        }

        Text("Network / Transport")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Network.values().forEach {
                FilterChip(selected = network == it, onClick = { network = it }, label = { Text(it.name) })
            }
        }

        OutlinedTextField(path, { path = it }, label = { Text("Path (untuk ws/grpc)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(host, { host = it }, label = { Text("Host header") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(sni, { sni = it }, label = { Text("SNI") }, modifier = Modifier.fillMaxWidth())

        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(checked = tls, onCheckedChange = { tls = it })
            Text("Gunakan TLS")
        }

        Button(
            onClick = {
                onManualSave(
                    ServerConfig(
                        id = UUID.randomUUID().toString(),
                        remark = remark,
                        protocol = protocol,
                        address = address,
                        port = port.toIntOrNull() ?: 443,
                        uuidOrPassword = uuidOrPass,
                        network = network,
                        path = path,
                        host = host,
                        tls = tls,
                        sni = sni.ifBlank { host }
                    )
                )
            },
            enabled = address.isNotBlank() && uuidOrPass.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Simpan Server")
        }
    }
}
