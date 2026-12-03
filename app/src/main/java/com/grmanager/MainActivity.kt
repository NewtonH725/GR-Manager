package com.grmanager

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.grmanager.session.SessionState
import com.grmanager.transport.CameraPhoto
import com.grmanager.ui.components.UpdateDialog
import com.grmanager.ui.screens.ConnectScreen
import com.grmanager.ui.screens.GalleryScreen
import com.grmanager.ui.screens.RemoteShootScreen
import com.grmanager.ui.screens.SettingsLogSheet
import com.grmanager.ui.screens.ViewerScreen
import com.grmanager.ui.theme.GrManagerTheme
import com.grmanager.update.GitHubUpdater

class MainActivity : ComponentActivity() {

    private val usbPermissionAction = "com.grmanager.USB_PERMISSION"
    private lateinit var usbManager: UsbManager
    private var usbDevicesState = mutableStateOf<List<UsbDevice>>(emptyList())

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == usbPermissionAction) {
                val device = IntentCompat.getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                if (granted && device != null) {
                    (application as GrManagerApp).sessionController.connectUsb(device)
                }
            }
            refreshUsbDevices()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        usbManager = getSystemService(Context.USB_SERVICE) as UsbManager
        refreshUsbDevices()

        val filter = IntentFilter(usbPermissionAction).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(this, usbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        val controller = (application as GrManagerApp).sessionController

        setContent {
            GrManagerTheme {
                val uiState by controller.uiState.collectAsState()
                val updateState by GitHubUpdater.state.collectAsState()
                var showSettings by remember { mutableStateOf(false) }
                var showRemoteShoot by remember { mutableStateOf(false) }
                var viewerArgs by remember { mutableStateOf<Pair<List<CameraPhoto>, Int>?>(null) }

                LaunchedEffect(Unit) {
                    GitHubUpdater.checkOnStartupOnce()
                }

                when {
                    showRemoteShoot -> {
                        RemoteShootScreen(
                            controller = controller,
                            onBack = { showRemoteShoot = false }
                        )
                    }
                    viewerArgs != null -> {
                        val (photos, idx) = viewerArgs!!
                        ViewerScreen(
                            photos = photos,
                            initialIndex = idx,
                            controller = controller,
                            onBack = { viewerArgs = null }
                        )
                    }
                    uiState.sessionState is SessionState.Connected ||
                    uiState.sessionState is SessionState.Transferring -> {
                        GalleryScreen(
                            controller = controller,
                            onOpenViewer = { photos, idx -> viewerArgs = photos to idx },
                            onOpenRemoteShoot = { showRemoteShoot = true },
                            onOpenSettings = { showSettings = true }
                        )
                    }
                    else -> {
                        ConnectScreen(
                            controller = controller,
                            usbDevices = usbDevicesState.value,
                            onConnectUsb = { device -> requestUsbAndConnect(device) },
                            onOpenSettings = { showSettings = true }
                        )
                    }
                }

                if (showSettings) {
                    SettingsLogSheet(
                        credentialsStore = controller.credentialsStore,
                        onImportGpx = { uri, name -> controller.importGpx(uri, name) },
                        onClearGpx = { controller.clearGpx() },
                        onDismiss = { showSettings = false }
                    )
                }

                UpdateDialog(state = updateState)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(usbReceiver) }
    }

    private fun refreshUsbDevices() {
        usbDevicesState.value = usbManager.deviceList.values.toList()
    }

    private fun requestUsbAndConnect(device: UsbDevice) {
        if (usbManager.hasPermission(device)) {
            (application as GrManagerApp).sessionController.connectUsb(device)
        } else {
            val pi = PendingIntent.getBroadcast(
                this,
                0,
                Intent(usbPermissionAction).setPackage(packageName),
                PendingIntent.FLAG_IMMUTABLE
            )
            usbManager.requestPermission(device, pi)
        }
    }
}
