package com.grmanager.session

import android.content.Context
import android.hardware.usb.UsbDevice
import android.net.Uri
import com.grmanager.diagnostics.SessionLogBuffer
import com.grmanager.geo.GpxParser
import com.grmanager.geo.GpxTrackPoint
import com.grmanager.storage.CredentialsStore
import com.grmanager.storage.JpegLocalResizer
import com.grmanager.storage.LightroomHandoff
import com.grmanager.storage.MediaStoreSaver
import com.grmanager.storage.ThumbDiskCache
import com.grmanager.storage.UserSettings
import com.grmanager.transport.CameraInfo
import com.grmanager.transport.CameraPhoto
import com.grmanager.transport.DownloadFormat
import com.grmanager.transport.GalleryFilter
import com.grmanager.transport.GrStorageTarget
import com.grmanager.transport.GrTransport
import com.grmanager.transport.usb.UsbMtpTransport
import com.grmanager.transport.wifi.GrCameraEvent
import com.grmanager.transport.wifi.MjpegStreamReader
import com.grmanager.transport.wifi.RicohEventSocket
import com.grmanager.transport.wifi.RicohHttpTransport
import com.grmanager.transport.wifi.WifiNetworkConnector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

sealed interface SessionState {
    data object Disconnected : SessionState
    data class Connecting(val label: String) : SessionState
    data class Connected(val info: CameraInfo) : SessionState
    data class Transferring(
        val info: CameraInfo,
        val current: Int,
        val total: Int,
        val speedLabel: String
    ) : SessionState
    data class Error(val message: String) : SessionState
}

data class GalleryUiState(
    val sessionState: SessionState = SessionState.Disconnected,
    val selectedStorage: GrStorageTarget = GrStorageTarget.SD_CARD,
    val selectedFilter: GalleryFilter = GalleryFilter.ALL,
    val selectedFormat: DownloadFormat = DownloadFormat.JPG_ORIGINAL,
    val autoPowerOff: Boolean = false,
    val photos: List<CameraPhoto> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val lastDownloadedUris: List<Uri> = emptyList(),
    val isLoadingPhotos: Boolean = false,
    val statusBanner: String? = null,
    val isWifiTransport: Boolean = false,
    val tetherEnabled: Boolean = false,
    val tetherImportedCount: Int = 0
)

@OptIn(ExperimentalCoroutinesApi::class)
class CameraSessionController(
    private val context: Context,
    val credentialsStore: CredentialsStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cameraDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val wifiConnector = WifiNetworkConnector(context)
    private val thumbCache = ThumbDiskCache(context)
    private val mediaStoreSaver = MediaStoreSaver(context)

    private var transport: GrTransport? = null
    private var eventSocket: RicohEventSocket? = null
    private var eventJob: Job? = null
    private var liveViewJob: Job? = null
    private val mjpegReader = MjpegStreamReader()
    val liveViewFrames = mjpegReader.frames
    private var transferJob: Job? = null
    private val thumbJobs = mutableListOf<Job>()
    private var activeTrackPoints: List<GpxTrackPoint> = emptyList()

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    val settingsFlow = credentialsStore.settings

    init {
        CameraSessionService.onCancelRequested = { cancelTransfer() }
    }

    fun connectWifi(ssid: String, passphrase: String) {
        scope.launch {
            _uiState.update { it.copy(sessionState = SessionState.Connecting("Wi-Fi: $ssid"), statusBanner = null) }
            SessionLogBuffer.currentTransportState = "Connecting Wi-Fi ($ssid)"
            try {
                val (_, client) = wifiConnector.connectToCameraWifi(ssid, passphrase)
                val httpTransport = RicohHttpTransport(client) { wifiConnector.disconnect() }
                val info = withContext(cameraDispatcher) { httpTransport.connect().getOrThrow() }
                transport = httpTransport
                startEventSocket(client)
                SessionLogBuffer.currentTransportState = "Connected Wi-Fi (${info.model})"
                _uiState.update {
                    it.copy(
                        sessionState = SessionState.Connected(info),
                        selectedStorage = info.availableStorages.firstOrNull() ?: GrStorageTarget.SD_CARD,
                        isWifiTransport = true
                    )
                }
                loadPhotos()
            } catch (t: Throwable) {
                SessionLogBuffer.error("WIFI", "Connection failed", t)
                SessionLogBuffer.currentTransportState = "Error: ${t.message}"
                wifiConnector.disconnect()
                _uiState.update {
                    it.copy(sessionState = SessionState.Error(t.message ?: "Errore connessione Wi-Fi"))
                }
            }
        }
    }

    fun connectUsb(device: UsbDevice) {
        scope.launch {
            _uiState.update { it.copy(sessionState = SessionState.Connecting("USB OTG"), statusBanner = null) }
            SessionLogBuffer.currentTransportState = "Connecting USB (${device.productName})"
            try {
                val usbTransport = UsbMtpTransport(context, device)
                val info = withContext(cameraDispatcher) { usbTransport.connect().getOrThrow() }
                transport = usbTransport
                SessionLogBuffer.currentTransportState = "Connected USB (${info.model})"
                _uiState.update {
                    it.copy(
                        sessionState = SessionState.Connected(info),
                        selectedStorage = info.availableStorages.firstOrNull() ?: GrStorageTarget.SD_CARD
                    )
                }
                loadPhotos()
            } catch (t: Throwable) {
                SessionLogBuffer.error("MTP", "USB connection failed", t)
                SessionLogBuffer.currentTransportState = "Error: ${t.message}"
                _uiState.update {
                    it.copy(sessionState = SessionState.Error(t.message ?: "Errore connessione USB"))
                }
            }
        }
    }

    fun switchStorage(target: GrStorageTarget) {
        cancelThumbJobs()
        _uiState.update { it.copy(selectedStorage = target, selectedIds = emptySet()) }
        loadPhotos()
    }

    fun setFilter(filter: GalleryFilter) {
        cancelThumbJobs()
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun setFormat(format: DownloadFormat) {
        _uiState.update { it.copy(selectedFormat = format) }
    }

    fun setAutoPowerOff(enabled: Boolean) {
        _uiState.update { it.copy(autoPowerOff = enabled) }
    }

    fun togglePhotoSelection(photoId: String) {
        _uiState.update { state ->
            val next = state.selectedIds.toMutableSet()
            if (!next.add(photoId)) next.remove(photoId)
            state.copy(selectedIds = next)
        }
    }

    fun toggleDaySelection(photoIds: List<String>) {
        _uiState.update { state ->
            val allSelected = photoIds.all { it in state.selectedIds }
            val next = state.selectedIds.toMutableSet()
            if (allSelected) {
                next.removeAll(photoIds.toSet())
            } else {
                next.addAll(photoIds)
            }
            state.copy(selectedIds = next)
        }
    }

    fun loadPhotos() {
        val activeTransport = transport ?: return
        val target = _uiState.value.selectedStorage
        scope.launch {
            _uiState.update { it.copy(isLoadingPhotos = true) }
            try {
                val downloaded = mediaStoreSaver.getDownloadedBasenames()
                val rawPhotos = withContext(cameraDispatcher) {
                    activeTransport.listPhotos(target).getOrThrow()
                }
                val enriched = rawPhotos.map { photo ->
                    photo.copy(
                        isAlreadyDownloaded = downloaded.contains(photo.basename.uppercase(Locale.US))
                    )
                }
                _uiState.update { it.copy(photos = enriched, isLoadingPhotos = false) }
            } catch (t: Throwable) {
                SessionLogBuffer.error("SESSION", "loadPhotos failed", t)
                _uiState.update {
                    it.copy(isLoadingPhotos = false, statusBanner = "Errore caricamento foto: ${t.message}")
                }
            }
        }
    }

    suspend fun loadThumbnail(photo: CameraPhoto): ByteArray? {
        val key = "${photo.storage.name}_${photo.id}"
        thumbCache.get(key)?.let { return it }

        val activeTransport = transport ?: return null
        val job = Job(scope.coroutineContext[Job])
        synchronized(thumbJobs) { thumbJobs.add(job) }
        return try {
            withContext(cameraDispatcher + job) {
                val bytes = activeTransport.fetchThumbnail(photo).getOrNull()
                if (bytes != null) thumbCache.put(key, bytes)
                bytes
            }
        } finally {
            synchronized(thumbJobs) { thumbJobs.remove(job) }
        }
    }

    fun downloadSelected() {
        val ids = _uiState.value.selectedIds
        val targets = _uiState.value.photos.filter { it.id in ids }
        startDownload(targets)
    }

    fun downloadSingle(photo: CameraPhoto) {
        startDownload(listOf(photo))
    }

    suspend fun loadPreview(photo: CameraPhoto): ByteArray? {
        val activeTransport = transport ?: return null
        return withContext(cameraDispatcher) {
            activeTransport.fetchPreview(photo).getOrNull()
        }
    }

    suspend fun loadPhotoInfo(photo: CameraPhoto): Map<String, String> {
        val activeTransport = transport ?: return emptyMap()
        return withContext(cameraDispatcher) {
            activeTransport.fetchPhotoInfo(photo).getOrDefault(emptyMap())
        }
    }

    fun importGpx(uri: Uri, displayName: String) {
        scope.launch {
            runCatching {
                val points = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        GpxParser.parse(stream)
                    } ?: emptyList()
                }
                activeTrackPoints = points
                credentialsStore.saveActiveGpxName("$displayName (${points.size} pt)")
                SessionLogBuffer.info("GEO", "Imported GPX $displayName with ${points.size} trackpoints")
            }.onFailure {
                SessionLogBuffer.error("GEO", "GPX import failed", it)
            }
        }
    }

    fun clearGpx() {
        activeTrackPoints = emptyList()
        scope.launch { credentialsStore.saveActiveGpxName(null) }
    }

    fun setTetherEnabled(enabled: Boolean) {
        if (!_uiState.value.isWifiTransport) return
        _uiState.update { it.copy(tetherEnabled = enabled) }
        if (enabled) {
            CameraSessionService.updateProgress(context, _uiState.value.tetherImportedCount, 0, "Tether attivo")
        } else {
            CameraSessionService.stop(context)
        }
    }

    fun startLiveView() {
        val http = transport as? RicohHttpTransport ?: return
        if (liveViewJob?.isActive == true) return
        liveViewJob = scope.launch(Dispatchers.IO) {
            runCatching {
                http.openLiveViewStream().use { resp ->
                    val stream = resp.body?.byteStream() ?: return@use
                    mjpegReader.readStream(stream)
                }
            }.onFailure {
                SessionLogBuffer.warn("LIVEVIEW", "Stream ended: ${it.message}")
            }
        }
    }

    fun stopLiveView() {
        liveViewJob?.cancel()
        liveViewJob = null
        mjpegReader.clear()
    }

    fun touchFocus(xPercent: Int, yPercent: Int) {
        val http = transport as? RicohHttpTransport ?: return
        scope.launch { http.touchFocus(xPercent, yPercent) }
    }

    fun triggerShutter(af: Boolean = true) {
        val http = transport as? RicohHttpTransport ?: return
        scope.launch { http.triggerShutter(af) }
    }

    private fun startEventSocket(client: okhttp3.OkHttpClient) {
        eventSocket?.disconnect()
        eventJob?.cancel()
        val socket = RicohEventSocket(client)
        eventSocket = socket
        eventJob = scope.launch {
            socket.events.collect { ev ->
                when (ev) {
                    is GrCameraEvent.BatteryUpdated -> {
                        _uiState.update { s ->
                            val updatedSession = when (val st = s.sessionState) {
                                is SessionState.Connected -> st.copy(info = st.info.copy(batteryPercent = ev.percent))
                                is SessionState.Transferring -> st.copy(info = st.info.copy(batteryPercent = ev.percent))
                                else -> st
                            }
                            s.copy(sessionState = updatedSession)
                        }
                    }
                    is GrCameraEvent.PhotoCaptured -> {
                        val basename = ev.fileName.substringBeforeLast('.')
                        val isDng = ev.fileName.endsWith(".DNG", ignoreCase = true)
                        val newPhoto = CameraPhoto(
                            id = "${ev.dirName}/$basename",
                            storage = _uiState.value.selectedStorage,
                            dirName = ev.dirName,
                            fileName = ev.fileName,
                            basename = basename,
                            hasJpeg = !isDng,
                            hasRaw = isDng,
                            jpegFileName = if (!isDng) ev.fileName else null,
                            rawFileName = if (isDng) ev.fileName else null,
                            captureDateMillis = System.currentTimeMillis()
                        )
                        _uiState.update { s ->
                            val withoutDup = s.photos.filterNot { it.id == newPhoto.id }
                            s.copy(photos = listOf(newPhoto) + withoutDup)
                        }
                        if (_uiState.value.tetherEnabled) {
                            stopLiveView()
                            startDownload(listOf(newPhoto))
                            _uiState.update { it.copy(tetherImportedCount = it.tetherImportedCount + 1) }
                        }
                    }
                    is GrCameraEvent.StorageChanged -> loadPhotos()
                    is GrCameraEvent.RawUnknown -> Unit
                }
            }
        }
        socket.start()
    }

    fun downloadReserved() {
        val targets = _uiState.value.photos.filter { it.isReservedForTransfer }
        startDownload(targets)
    }

    private fun startDownload(targets: List<CameraPhoto>) {
        val activeTransport = transport ?: return
        val currentInfo = (_uiState.value.sessionState as? SessionState.Connected)?.info ?: return
        if (targets.isEmpty()) return

        cancelThumbJobs()
        transferJob?.cancel()
        transferJob = scope.launch {
            val settings: UserSettings = credentialsStore.settings.first()
            val format = _uiState.value.selectedFormat
            val savedUris = mutableListOf<Uri>()
            val total = targets.size

            _uiState.update {
                it.copy(
                    sessionState = SessionState.Transferring(currentInfo, 0, total, ""),
                    lastDownloadedUris = emptyList(),
                    statusBanner = null
                )
            }

            try {
                targets.forEachIndexed { index, photo ->
                    val startMs = System.currentTimeMillis()
                    var bytesMoved = 0L

                    val filesToDownload = buildList {
                        when (format) {
                            DownloadFormat.JPG_ORIGINAL, DownloadFormat.JPG_3MP -> {
                                photo.jpegFileName?.let { add(it to false) }
                            }
                            DownloadFormat.DNG_RAW -> {
                                photo.rawFileName?.let { add(it to true) }
                            }
                            DownloadFormat.JPG_AND_DNG -> {
                                photo.jpegFileName?.let { add(it to false) }
                                photo.rawFileName?.let { add(it to true) }
                            }
                        }
                    }

                    for ((fileName, isDng) in filesToDownload) {
                        val tempRaw = File.createTempFile("gr_dl_", "_$fileName", context.cacheDir)
                        val tempUpload = File.createTempFile("gr_up_", "_$fileName", context.cacheDir)
                        try {
                            bytesMoved += withContext(cameraDispatcher) {
                                FileOutputStream(tempRaw).use { out ->
                                    activeTransport.streamFile(photo.dirName, fileName, out).getOrThrow()
                                }
                            }
                            val fileToSave = if (!isDng && format == DownloadFormat.JPG_3MP) {
                                withContext(Dispatchers.Default) {
                                    JpegLocalResizer.resizeTo3Mp(tempRaw, tempUpload)
                                }
                                tempUpload
                            } else {
                                tempRaw
                            }
                            val location = GpxParser.interpolateLocation(
                                trackPoints = activeTrackPoints,
                                photoTimestampUtc = photo.captureDateMillis,
                                cameraClockOffsetMinutes = settings.cameraClockOffsetMinutes
                            )
                            val uri = mediaStoreSaver.saveFile(
                                tempFile = fileToSave,
                                displayName = fileName,
                                isDng = isDng,
                                highIsoThreshold = settings.highIsoThreshold,
                                location = location,
                                safTreeUri = settings.safTreeUri
                            ).getOrThrow()
                            savedUris.add(uri)
                        } finally {
                            tempRaw.delete()
                            tempUpload.delete()
                        }
                    }

                    val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000.0).coerceAtLeast(0.1)
                    val mbps = (bytesMoved / (1024.0 * 1024.0)) / elapsedSec
                    val speed = String.format(Locale.US, "%.1f MB/s", mbps)
                    val doneCount = index + 1
                    CameraSessionService.updateProgress(context, doneCount, total, speed)
                    _uiState.update {
                        it.copy(sessionState = SessionState.Transferring(currentInfo, doneCount, total, speed))
                    }
                }

                if (_uiState.value.autoPowerOff) {
                    withContext(cameraDispatcher) { activeTransport.powerOffCamera() }
                }

                CameraSessionService.stop(context)
                _uiState.update {
                    it.copy(
                        sessionState = SessionState.Connected(currentInfo),
                        selectedIds = emptySet(),
                        lastDownloadedUris = savedUris,
                        statusBanner = "Trasferite ${savedUris.size} immagini"
                    )
                }
                loadPhotos()
            } catch (t: Throwable) {
                CameraSessionService.stop(context)
                SessionLogBuffer.error("SESSION", "Download failed", t)
                _uiState.update {
                    it.copy(
                        sessionState = SessionState.Connected(currentInfo),
                        statusBanner = "Trasferimento interrotto: ${t.message}"
                    )
                }
            }
        }
    }

    fun cancelTransfer() {
        transferJob?.cancel()
        transferJob = null
        CameraSessionService.stop(context)
        val currentInfo = (_uiState.value.sessionState as? SessionState.Transferring)?.info
        if (currentInfo != null) {
            _uiState.update {
                it.copy(sessionState = SessionState.Connected(currentInfo), statusBanner = "Trasferimento annullato")
            }
        }
    }

    fun openLastInLightroom() {
        LightroomHandoff.openInLightroom(context, _uiState.value.lastDownloadedUris)
    }

    fun disconnect() {
        cancelThumbJobs()
        stopLiveView()
        eventJob?.cancel()
        eventSocket?.disconnect()
        eventSocket = null
        transferJob?.cancel()
        CameraSessionService.stop(context)
        scope.launch {
            withContext(cameraDispatcher) {
                transport?.disconnect()
                transport = null
            }
            wifiConnector.disconnect()
            SessionLogBuffer.currentTransportState = "Disconnected"
            _uiState.value = GalleryUiState()
        }
    }

    private fun cancelThumbJobs() {
        synchronized(thumbJobs) {
            thumbJobs.forEach { it.cancel() }
            thumbJobs.clear()
        }
    }
}
