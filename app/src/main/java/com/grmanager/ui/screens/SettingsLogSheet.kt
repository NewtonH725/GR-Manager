package com.grmanager.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.grmanager.BuildConfig
import com.grmanager.diagnostics.SessionLogBuffer
import com.grmanager.storage.CredentialsStore
import com.grmanager.storage.UserSettings
import com.grmanager.ui.components.LogViewerDialog
import com.grmanager.update.GitHubUpdater
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsLogSheet(
    credentialsStore: CredentialsStore,
    onImportGpx: (Uri, String) -> Unit,
    onClearGpx: () -> Unit,
    onDismiss: () -> Unit
) {
    val settings by credentialsStore.settings.collectAsState(initial = UserSettings())
    val errorCount by SessionLogBuffer.errorCount.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var ssid by remember(settings.wifiSsid) { mutableStateOf(settings.wifiSsid) }
    var passphrase by remember(settings.wifiPassphrase) { mutableStateOf(settings.wifiPassphrase) }
    var offsetText by remember(settings.cameraClockOffsetMinutes) {
        mutableStateOf(settings.cameraClockOffsetMinutes.toString())
    }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var showLogDialog by remember { mutableStateOf(false) }

    val gpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "traccia.gpx"
            onImportGpx(uri, name)
        }
    }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            scope.launch { credentialsStore.saveSafTreeUri(uri.toString()) }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Impostazioni", style = MaterialTheme.typography.titleLarge)

            OutlinedTextField(
                value = ssid,
                onValueChange = { ssid = it },
                label = { Text("SSID Wi-Fi Ricoh GR") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it },
                label = { Text("Password Wi-Fi") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    scope.launch { credentialsStore.saveWifiCredentials(ssid, passphrase) }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Salva credenziali Wi-Fi")
            }

            HorizontalDivider()
            Text("Smistamento automatico DNG Alti ISO", style = MaterialTheme.typography.titleSmall)
            val thresholds = listOf(0 to "Off", 1600 to "1600", 3200 to "3200", 6400 to "6400")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                thresholds.forEach { (value, label) ->
                    FilterChip(
                        selected = settings.highIsoThreshold == value,
                        onClick = {
                            scope.launch { credentialsStore.saveHighIsoThreshold(value) }
                        },
                        label = { Text(label) }
                    )
                }
            }

            HorizontalDivider()
            Text("Geotagging Offline (.GPX) & Cartella DNG+XMP", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { gpxLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(settings.activeGpxName?.let { "GPX: $it" } ?: "Importa .GPX")
                }
                if (settings.activeGpxName != null) {
                    OutlinedButton(onClick = onClearGpx) {
                        Text("Rimuovi")
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { safLauncher.launch(null) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (settings.safTreeUri != null) "Cartella SAF impostata" else "Scegli cartella DNG+XMP (SAF)")
                }
                OutlinedTextField(
                    value = offsetText,
                    onValueChange = { v ->
                        offsetText = v
                        v.toIntOrNull()?.let { mins ->
                            scope.launch { credentialsStore.saveCameraClockOffsetMinutes(mins) }
                        }
                    },
                    label = { Text("Offset min") },
                    singleLine = true,
                    modifier = Modifier.weight(0.6f)
                )
            }

            HorizontalDivider()
            Text("Informazioni e Diagnostica", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "GR Manager v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodyMedium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            updateStatus = "Controllo in corso..."
                            GitHubUpdater.checkLatestRelease().onSuccess { res ->
                                if (res.isUpdateAvailable) {
                                    updateStatus = "Disponibile ${res.latestTag}"
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(res.htmlUrl))
                                    )
                                } else {
                                    updateStatus = "Sei già all'ultima versione (${res.latestTag})"
                                }
                            }.onFailure {
                                updateStatus = "Errore controllo: ${it.message}"
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Controlla aggiornamenti")
                }

                OutlinedButton(onClick = { showLogDialog = true }) {
                    BadgedBox(
                        badge = {
                            if (errorCount > 0) {
                                Badge { Text(errorCount.toString()) }
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = "Log diagnostico")
                    }
                    Text("  Log diagnostico")
                }
            }

            updateStatus?.let {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showLogDialog) {
        LogViewerDialog(onDismiss = { showLogDialog = false })
    }
}
