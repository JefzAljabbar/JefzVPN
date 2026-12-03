package com.jefz.jefzvpn.ui

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jefz.jefzvpn.data.AppSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class InstalledAppItem(val packageName: String, val label: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppExcludeSheet(
    appSettings: AppSettingsRepository,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val excluded by appSettings.excludedPackages.collectAsState()
    var apps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadLaunchableApps(context) }
        loading = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
            Text("Kecualikan dari VPN (Split Tunneling)", style = MaterialTheme.typography.titleMedium)
            Text(
                "Aplikasi yang dicentang akan tetap pakai jaringan asli, tidak lewat tunnel.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(12.dp))

            if (loading) {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(modifier = Modifier.height(400.dp)) {
                    items(apps, key = { it.packageName }) { app ->
                        ListItem(
                            headlineContent = { Text(app.label) },
                            supportingContent = { Text(app.packageName, style = MaterialTheme.typography.bodySmall) },
                            trailingContent = {
                                Checkbox(
                                    checked = app.packageName in excluded,
                                    onCheckedChange = { appSettings.toggle(app.packageName) }
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun loadLaunchableApps(context: Context): List<InstalledAppItem> {
    val pm = context.packageManager
    val launchIntent = android.content.Intent(android.content.Intent.ACTION_MAIN)
        .addCategory(android.content.Intent.CATEGORY_LAUNCHER)

    @Suppress("DEPRECATION")
    val resolveInfos = pm.queryIntentActivities(launchIntent, 0)
    return resolveInfos
        .map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }
        .filterNot { it.packageName == context.packageName } // tidak perlu exclude diri sendiri
        .map { InstalledAppItem(it.packageName, it.loadLabel(pm).toString()) }
        .sortedBy { it.label.lowercase() }
}
