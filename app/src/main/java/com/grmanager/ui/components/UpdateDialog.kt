package com.grmanager.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.grmanager.ui.theme.GrAmber
import com.grmanager.ui.theme.GrOnPrimary
import com.grmanager.ui.theme.GrSurface
import com.grmanager.update.GitHubUpdater
import com.grmanager.update.UpdateState
import java.util.Locale

@Composable
fun UpdateDialog(state: UpdateState) {
    val context = LocalContext.current

    when (state) {
        is UpdateState.UpdateAvailable -> {
            AlertDialog(
                onDismissRequest = { GitHubUpdater.dismiss() },
                containerColor = GrSurface,
                title = { Text("Aggiornamento disponibile") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "v${state.currentVersion} → v${state.latestVersion}",
                            color = GrAmber,
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (state.assetSizeBytes > 0L) {
                            Text(
                                text = "Dimensione: ${formatMb(state.assetSizeBytes)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (state.releaseNotes.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = state.releaseNotes,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { GitHubUpdater.startDownload(context, state) },
                        colors = ButtonDefaults.buttonColors(containerColor = GrAmber, contentColor = GrOnPrimary)
                    ) {
                        Text("Aggiorna ora")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { GitHubUpdater.dismiss() }) {
                        Text("Più tardi")
                    }
                }
            )
        }

        is UpdateState.Downloading -> {
            AlertDialog(
                onDismissRequest = {},
                properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
                containerColor = GrSurface,
                title = { Text("Download v${state.latestVersion}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (state.progress != null) {
                            LinearProgressIndicator(
                                progress = { state.progress },
                                color = GrAmber,
                                trackColor = Color(0xFF2C2F34),
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(
                                color = GrAmber,
                                trackColor = Color(0xFF2C2F34),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val pctText = state.progress?.let { "${(it * 100).toInt()}%" } ?: "..."
                            val bytesText = if (state.totalBytes > 0L) {
                                "${formatMb(state.bytesRead)} / ${formatMb(state.totalBytes)}"
                            } else {
                                formatMb(state.bytesRead)
                            }
                            Text(pctText, style = MaterialTheme.typography.bodySmall, color = GrAmber)
                            Text(bytesText, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { GitHubUpdater.cancelDownload() }) {
                        Text("Annulla")
                    }
                }
            )
        }

        is UpdateState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = { GitHubUpdater.dismiss() },
                containerColor = GrSurface,
                title = { Text("Download completato") },
                text = {
                    Column {
                        Text("GR Manager v${state.latestVersion} è pronto per l'installazione.")
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { GitHubUpdater.installApk(context, state.apkFile) },
                        colors = ButtonDefaults.buttonColors(containerColor = GrAmber, contentColor = GrOnPrimary)
                    ) {
                        Text("Installa ora")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { GitHubUpdater.dismiss() }) {
                        Text("Chiudi")
                    }
                }
            )
        }

        is UpdateState.Error -> {
            AlertDialog(
                onDismissRequest = { GitHubUpdater.dismiss() },
                containerColor = GrSurface,
                title = { Text("Errore aggiornamento") },
                text = { Text(state.message, style = MaterialTheme.typography.bodySmall) },
                confirmButton = {
                    if (state.retryableUpdate != null) {
                        Button(
                            onClick = { GitHubUpdater.startDownload(context, state.retryableUpdate) },
                            colors = ButtonDefaults.buttonColors(containerColor = GrAmber, contentColor = GrOnPrimary)
                        ) {
                            Text("Riprova")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { GitHubUpdater.dismiss() }) {
                        Text("Chiudi")
                    }
                }
            )
        }

        UpdateState.Idle, UpdateState.Checking -> Unit
    }
}

private fun formatMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.ITALIAN, "%.1f MB", mb)
}
