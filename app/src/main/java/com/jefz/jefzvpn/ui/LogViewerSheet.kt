package com.jefz.jefzvpn.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.jefz.jefzvpn.core.DebugLog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogViewerSheet(onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var logText by remember { mutableStateOf(DebugLog.read()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Log Aplikasi", style = MaterialTheme.typography.titleMedium)
                Row {
                    TextButton(onClick = { logText = DebugLog.read() }) { Text("Refresh") }
                    TextButton(onClick = { clipboard.setText(AnnotatedString(logText)) }) { Text("Copy") }
                    TextButton(onClick = { DebugLog.clear(); logText = DebugLog.read() }) { Text("Hapus") }
                }
            }
            Spacer(Modifier.height(8.dp))
            SelectionContainer {
                Text(
                    text = logText,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(400.dp)
                        .verticalScroll(rememberScrollState())
                )
            }
        }
    }
}
