package com.grmanager.ui.screens

import android.hardware.usb.UsbDevice
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.grmanager.session.CameraSessionController
import com.grmanager.session.SessionState
import com.grmanager.storage.UserSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectScreen(
    controller: CameraSessionController,
    usbDevices: List<UsbDevice>,
    onConnectUsb: (UsbDevice) -> Unit,
    onOpenSettings: () -> Unit
) {
    val uiState by controller.uiState.collectAsState()
    val settings by controller.settingsFlow.collectAsState(initial = UserSettings())

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("GR Manager") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Impostazioni")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Connetti Ricoh GR III / GR IIIx",
                style = MaterialTheme.typography.headlineSmall
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Tieni premuto il tasto Wireless sulla GR IIIx finché il LED lampeggia.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(24.dp))

            when (val state = uiState.sessionState) {
                is SessionState.Connecting -> {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Connessione in corso (${state.label})...")
                }
                is SessionState.Error -> {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Errore di connessione",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(state.message, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
                else -> Unit
            }

            Button(
                onClick = { controller.connectWifi(settings.wifiSsid, settings.wifiPassphrase) },
                modifier = Modifier.fillMaxWidth(),
                enabled = uiState.sessionState !is SessionState.Connecting
            ) {
                Icon(Icons.Rounded.Wifi, contentDescription = null)
                Text("  Connetti via Wi-Fi (${settings.wifiSsid})")
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (usbDevices.isNotEmpty()) {
                usbDevices.forEach { dev ->
                    OutlinedButton(
                        onClick = { onConnectUsb(dev) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Usb, contentDescription = null)
                        Text("  Connetti USB-C OTG (${dev.productName ?: "Ricoh GR"})")
                    }
                }
            } else {
                OutlinedButton(
                    onClick = { },
                    enabled = false,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Usb, contentDescription = null)
                    Text("  Collega cavo USB-C OTG per MTP")
                }
            }
        }
    }
}
