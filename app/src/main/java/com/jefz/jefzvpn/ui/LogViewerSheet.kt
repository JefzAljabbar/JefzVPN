package com.jefz.jefzvpn.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jefz.jefzvpn.core.DebugLog
import kotlinx.coroutines.delay

/** Panel log layar penuh, live tiap detik. Geser kiri -> kanan untuk menutup. */
@Composable
fun LogViewerSheet(clearTick: Int, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    var logText by remember { mutableStateOf(DebugLog.read()) }
    val scroll = rememberScrollState()
    var follow by remember { mutableStateOf(true) }

    LaunchedEffect(clearTick) { logText = DebugLog.read() }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            val fresh = DebugLog.read()
            if (fresh != logText) logText = fresh
        }
    }
    LaunchedEffect(scroll.isScrollInProgress) {
        if (!scroll.isScrollInProgress) follow = scroll.value >= scroll.maxValue - 150
    }
    LaunchedEffect(logText) {
        if (follow) scroll.scrollTo(scroll.maxValue)
    }

    Surface(
        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = { if (total > 150f) onClose() },
                onDragCancel = { total = 0f },
                onHorizontalDrag = { _, d -> total += d }
            )
        },
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Log", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { clipboard.setText(AnnotatedString(logText)) }) { Text("Copy") }
            }
            SelectionContainer(modifier = Modifier.weight(1f)) {
                Text(
                    text = logText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    modifier = Modifier.fillMaxWidth().verticalScroll(scroll).padding(bottom = 88.dp)
                )
            }
        }
    }
}
