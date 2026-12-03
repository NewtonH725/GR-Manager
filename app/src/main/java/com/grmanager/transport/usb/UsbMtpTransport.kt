package com.grmanager.transport.usb

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.mtp.MtpConstants
import android.mtp.MtpDevice
import android.os.ParcelFileDescriptor
import com.grmanager.diagnostics.SessionLogBuffer
import com.grmanager.transport.CameraInfo
import com.grmanager.transport.CameraPhoto
import com.grmanager.transport.GrStorageTarget
import com.grmanager.transport.GrTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.util.Locale

class UsbMtpTransport(
    private val context: Context,
    private val usbDevice: UsbDevice
) : GrTransport {

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private var connection: UsbDeviceConnection? = null
    private var mtpDevice: MtpDevice? = null
    private var storageMap: Map<GrStorageTarget, Int> = emptyMap()
    private val handleIndex = mutableMapOf<String, Int>() // "dir/file" -> objectHandle

    override suspend fun connect(): Result<CameraInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = usbManager.openDevice(usbDevice)
                ?: throw IllegalStateException("Impossibile aprire il dispositivo USB")
            val mtp = MtpDevice(usbDevice)
            if (!mtp.open(conn)) {
                conn.close()
                throw IllegalStateException("MtpDevice.open() fallito")
            }
            connection = conn
            mtpDevice = mtp
            SessionLogBuffer.info("MTP", "Opened MTP device: ${usbDevice.productName}")
            getCameraInfo().getOrThrow()
        }.onFailure {
            SessionLogBuffer.error("MTP", "connect() failed", it)
            disconnect()
        }
    }

    override suspend fun getCameraInfo(): Result<CameraInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val mtp = mtpDevice ?: throw IllegalStateException("MTP non connesso")
            val devInfo = mtp.deviceInfo
            val storageIds = mtp.storageIds ?: IntArray(0)
            val map = mutableMapOf<GrStorageTarget, Int>()

            for (sid in storageIds) {
                val info = mtp.getStorageInfo(sid)
                val desc = info?.description.orEmpty()
                val target = if (desc.contains("sd", ignoreCase = true) ||
                    desc.contains("card", ignoreCase = true) ||
                    map.containsKey(GrStorageTarget.INTERNAL)
                ) {
                    GrStorageTarget.SD_CARD
                } else {
                    GrStorageTarget.INTERNAL
                }
                map[target] = sid
            }
            if (map.isEmpty() && storageIds.isNotEmpty()) {
                map[GrStorageTarget.SD_CARD] = storageIds.first()
            }
            storageMap = map

            CameraInfo(
                model = devInfo?.model ?: usbDevice.productName ?: "Ricoh GR (USB)",
                firmware = devInfo?.version ?: "MTP",
                batteryPercent = 100,
                availableStorages = map.keys.toList().ifEmpty { listOf(GrStorageTarget.SD_CARD) }
            )
        }.onFailure {
            SessionLogBuffer.error("MTP", "getCameraInfo() failed", it)
        }
    }

    override suspend fun listPhotos(target: GrStorageTarget): Result<List<CameraPhoto>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val mtp = mtpDevice ?: throw IllegalStateException("MTP non connesso")
                val storageId = storageMap[target] ?: storageMap.values.firstOrNull()
                    ?: return@runCatching emptyList()

                val grouped = linkedMapOf<String, MutableList<MtpEntry>>()
                val visitedDirs = mutableSetOf<Int>()

                fun scanFolder(parentHandle: Int, folderName: String) {
                    if (!visitedDirs.add(parentHandle)) return
                    val handles = mtp.getObjectHandles(storageId, 0, parentHandle) ?: return
                    for (handle in handles) {
                        val info = mtp.getObjectInfo(handle) ?: continue
                        val name = info.name ?: continue
                        if (info.format == MtpConstants.FORMAT_ASSOCIATION) {
                            scanFolder(handle, name)
                            continue
                        }
                        val ext = name.substringAfterLast('.', "").uppercase(Locale.US)
                        if (ext != "JPG" && ext != "JPEG" && ext != "DNG") continue

                        val basename = name.substringBeforeLast('.')
                        handleIndex["$folderName/$name"] = handle
                        grouped.getOrPut("$folderName/$basename") { mutableListOf() }.add(
                            MtpEntry(
                                dirName = folderName,
                                fileName = name,
                                basename = basename,
                                ext = ext,
                                size = info.compressedSize.toLong(),
                                dateMillis = info.dateCreated
                            )
                        )
                    }
                }

                // 0 = root directory on MTP; traverse DCIM/100RICOH recursively
                scanFolder(0, "MTP_$storageId")
                if (grouped.isEmpty()) {
                    // Fallback: -1 (0xFFFFFFFF) requests all objects flat on some MTP stacks
                    scanFolder(-1, "MTP_$storageId")
                }
                SessionLogBuffer.info("MTP", "listPhotos($target, storage=$storageId) -> ${grouped.size} items")

                grouped.map { (key, list) ->
                    val jpg = list.firstOrNull { it.ext == "JPG" || it.ext == "JPEG" }
                    val dng = list.firstOrNull { it.ext == "DNG" }
                    val primary = jpg ?: dng ?: list.first()
                    CameraPhoto(
                        id = key,
                        storage = target,
                        dirName = primary.dirName,
                        fileName = primary.fileName,
                        basename = primary.basename,
                        hasJpeg = jpg != null,
                        hasRaw = dng != null,
                        jpegFileName = jpg?.fileName,
                        rawFileName = dng?.fileName,
                        sizeBytes = list.sumOf { it.size },
                        captureDateMillis = list.maxOf { it.dateMillis },
                        isReservedForTransfer = false,
                        isAlreadyDownloaded = false
                    )
                }.sortedByDescending { it.captureDateMillis }
            }.onFailure {
                SessionLogBuffer.error("MTP", "listPhotos($target) failed", it)
            }
        }

    override suspend fun listReservedPhotoIds(): Result<Set<String>> = Result.success(emptySet())

    override suspend fun fetchThumbnail(photo: CameraPhoto): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val mtp = mtpDevice ?: throw IllegalStateException("MTP non connesso")
                val targetFile = photo.jpegFileName ?: photo.rawFileName ?: photo.fileName
                val handle = handleIndex["${photo.dirName}/$targetFile"]
                    ?: throw IllegalArgumentException("Handle MTP non trovato per $targetFile")
                mtp.getThumbnail(handle) ?: throw IllegalStateException("Thumbnail MTP nulla")
            }
        }

    override suspend fun fetchPreview(photo: CameraPhoto): Result<ByteArray> = fetchThumbnail(photo)

    override suspend fun fetchPhotoInfo(photo: CameraPhoto): Result<Map<String, String>> =
        Result.success(mapOf("storage" to photo.storage.label, "file" to photo.fileName))

    override suspend fun streamFile(
        dirName: String,
        fileName: String,
        outputStream: OutputStream,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val mtp = mtpDevice ?: throw IllegalStateException("MTP non connesso")
            val handle = handleIndex["$dirName/$fileName"]
                ?: throw IllegalArgumentException("Handle MTP non trovato per $dirName/$fileName")

            val tempFile = File.createTempFile("mtp_import_", "_$fileName", context.cacheDir)
            try {
                ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_WRITE).use { pfd ->
                    if (!mtp.importFile(handle, pfd)) {
                        throw IllegalStateException("MtpDevice.importFile() fallito per $fileName")
                    }
                }
                val total = tempFile.length()
                var copied = 0L
                tempFile.inputStream().use { input ->
                    val buf = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        outputStream.write(buf, 0, read)
                        copied += read
                        onProgress(copied, total)
                    }
                }
                outputStream.flush()
                copied
            } finally {
                tempFile.delete()
            }
        }.onFailure {
            SessionLogBuffer.error("MTP", "streamFile($dirName/$fileName) failed", it)
        }
    }

    override suspend fun powerOffCamera(): Result<Unit> = Result.success(Unit)

    override suspend fun disconnect() {
        try {
            mtpDevice?.close()
        } catch (_: Throwable) {
        } finally {
            mtpDevice = null
            try {
                connection?.close()
            } catch (_: Throwable) {
            } finally {
                connection = null
            }
        }
        SessionLogBuffer.info("MTP", "MTP device closed")
    }

    private data class MtpEntry(
        val dirName: String,
        val fileName: String,
        val basename: String,
        val ext: String,
        val size: Long,
        val dateMillis: Long
    )
}
