package com.grmanager.transport

import java.io.OutputStream

enum class GrStorageTarget(val label: String) {
    SD_CARD("SD"),
    INTERNAL("Memoria Interna")
}

enum class GalleryFilter(val label: String) {
    ALL("Tutti"),
    ONLY_JPEG("Solo JPEG"),
    ONLY_RAW("Solo RAW"),
    NOT_DOWNLOADED("Non scaricate"),
    RESERVED("Prenotate")
}

enum class DownloadFormat(val label: String) {
    JPG_ORIGINAL("JPG Originale"),
    JPG_3MP("JPG Ridotto 3MP"),
    DNG_RAW("RAW DNG"),
    JPG_AND_DNG("JPG + DNG")
}

data class CameraInfo(
    val model: String,
    val firmware: String,
    val batteryPercent: Int,
    val availableStorages: List<GrStorageTarget> = listOf(GrStorageTarget.SD_CARD),
    val storageNames: Map<GrStorageTarget, String> = emptyMap()
)

data class CameraPhoto(
    val id: String,
    val storage: GrStorageTarget,
    val dirName: String,
    val fileName: String,
    val basename: String,
    val hasJpeg: Boolean,
    val hasRaw: Boolean,
    val jpegFileName: String? = null,
    val rawFileName: String? = null,
    val sizeBytes: Long = 0L,
    val captureDateMillis: Long = 0L,
    val isReservedForTransfer: Boolean = false,
    val isAlreadyDownloaded: Boolean = false
)

interface GrTransport {
    suspend fun connect(): Result<CameraInfo>
    suspend fun getCameraInfo(): Result<CameraInfo>
    suspend fun listPhotos(target: GrStorageTarget): Result<List<CameraPhoto>>
    suspend fun listReservedPhotoIds(): Result<Set<String>>
    suspend fun fetchThumbnail(photo: CameraPhoto): Result<ByteArray>
    suspend fun fetchPreview(photo: CameraPhoto): Result<ByteArray>
    suspend fun fetchPhotoInfo(photo: CameraPhoto): Result<Map<String, String>>
    suspend fun streamFile(
        dirName: String,
        fileName: String,
        outputStream: OutputStream,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<Long>
    suspend fun powerOffCamera(): Result<Unit>
    suspend fun disconnect()
}
