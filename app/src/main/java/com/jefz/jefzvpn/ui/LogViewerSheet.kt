package com.jefz.jefzvpn.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jefz.jefzvpn.core.DebugLog
import kotlinx.coroutines.delay

/**
 * Panel log layar penuh (bukan bottom sheet modal), update otomatis tiap detik.
 * Tombol Start/Stop mengambang digambar di atas panel ini oleh JefzVpnApp,
 * jadi VPN bisa dihidupkan/dimatikan sambil log tetap terlihat.
 */
@Composable
fun LogViewerSheet(onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var logText by remember { mutableStateOf(DebugLog.read()) }
    val scroll = rememberScrollState()
    var follow by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            val fresh = DebugLog.read()
            if (fresh != logText) logText = fresh
        }
    }
    // Ikuti log terbaru hanya kalau pengguna tidak sedang menggulir ke atas.
    LaunchedEffect(scroll.isScrollInProgress) {
        if (!scroll.isScrollInProgress) follow = scroll.value >= scroll.maxValue - 150
    }
    LaunchedEffect(logText) {
        if (follow) scroll.scrollTo(scroll.maxValue)
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Log (live)", style = MaterialTheme.typography.titleMedium)
                Row {
                    TextButton(onClick = { clipboard.setText(AnnotatedString(logText)) }) { Text("Copy") }
                    TextButton(onClick = { DebugLog.clear(); logText = DebugLog.read() }) { Text("Hapus") }
                    TextButton(onClick = onDismiss) { Text("Tutup") }
                }
            }
            SelectionContainer(modifier = Modifier.weight(1f)) {
                Text(
                    text = logText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scroll)
                        .padding(bottom = 88.dp) // ruang untuk tombol Start/Stop mengambang
                )
            }
        }
    }
}
