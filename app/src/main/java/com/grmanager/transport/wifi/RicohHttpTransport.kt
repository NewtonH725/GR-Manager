package com.grmanager.transport.wifi

import com.grmanager.diagnostics.SessionLogBuffer
import com.grmanager.transport.CameraInfo
import com.grmanager.transport.CameraPhoto
import com.grmanager.transport.GrStorageTarget
import com.grmanager.transport.GrTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class RicohHttpTransport(
    private val client: OkHttpClient,
    private val baseUrl: String = "http://192.168.0.1",
    private val onDisconnect: () -> Unit = {}
) : GrTransport {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private var cachedInfo: CameraInfo? = null

    override suspend fun connect(): Result<CameraInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val pingReq = Request.Builder().url("$baseUrl/v1/ping").get().build()
            client.newCall(pingReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("Ping failed with HTTP ${resp.code}")
                }
            }
            SessionLogBuffer.info("HTTP", "GET /v1/ping OK")
            getCameraInfo().getOrThrow()
        }.onFailure {
            SessionLogBuffer.error("HTTP", "connect() failed", it)
        }
    }

    override suspend fun getCameraInfo(): Result<CameraInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$baseUrl/v1/props").get().build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("GET /v1/props HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
            val root = json.parseToJsonElement(body).jsonObject
            val model = root["model"]?.jsonPrimitive?.contentOrNull ?: "Ricoh GR"
            val firmware = root["firmwareVersion"]?.jsonPrimitive?.contentOrNull
                ?: root["firmware"]?.jsonPrimitive?.contentOrNull ?: "Unknown"
            val battery = root["battery"]?.jsonPrimitive?.intOrNull ?: 100

            val storageNames = mutableMapOf<GrStorageTarget, String>()
            val available = mutableListOf<GrStorageTarget>()
            val storagesArr = root["storages"]?.jsonArray
            if (storagesArr != null) {
                for (el in storagesArr) {
                    val obj = el.jsonObject
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: continue
                    val target = if (name.contains("sd", ignoreCase = true) ||
                        name.contains("ext", ignoreCase = true)
                    ) {
                        GrStorageTarget.SD_CARD
                    } else {
                        GrStorageTarget.INTERNAL
                    }
                    if (!available.contains(target)) available.add(target)
                    storageNames[target] = name
                }
            }
            if (available.isEmpty()) {
                available.add(GrStorageTarget.SD_CARD)
            }
            val info = CameraInfo(
                model = model,
                firmware = firmware,
                batteryPercent = battery,
                availableStorages = available,
                storageNames = storageNames
            )
            cachedInfo = info
            SessionLogBuffer.info("HTTP", "Camera: $model fw=$firmware bat=$battery% storages=$storageNames")
            info
        }.onFailure {
            SessionLogBuffer.error("HTTP", "getCameraInfo() failed", it)
        }
    }

    override suspend fun listPhotos(target: GrStorageTarget): Result<List<CameraPhoto>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val storageParam = cachedInfo?.storageNames?.get(target)
                val url = if (!storageParam.isNullOrBlank()) {
                    "$baseUrl/v1/photos?storage=$storageParam"
                } else {
                    "$baseUrl/v1/photos"
                }
                var body = executeGet(url)
                if (body == null && !storageParam.isNullOrBlank()) {
                    SessionLogBuffer.warn("HTTP", "Fallback to GET /v1/photos without storage param")
                    body = executeGet("$baseUrl/v1/photos")
                }
                val raw = body ?: throw IOException("Empty /v1/photos response")
                val reservedIds = listReservedPhotoIds().getOrDefault(emptySet())
                parsePhotosJson(raw, target, reservedIds)
            }.onFailure {
                SessionLogBuffer.error("HTTP", "listPhotos($target) failed", it)
            }
        }

    override suspend fun listReservedPhotoIds(): Result<Set<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("$baseUrl/v1/transfers").get().build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    SessionLogBuffer.warn("HTTP", "GET /v1/transfers HTTP ${resp.code}: $raw")
                    return@runCatching emptySet()
                }
                val ids = mutableSetOf<String>()
                val el = runCatching { json.parseToJsonElement(raw) }.getOrNull()
                if (el is JsonObject) {
                    val arr = el["transfers"] as? JsonArray ?: el["items"] as? JsonArray
                    arr?.forEach { item ->
                        val obj = item as? JsonObject ?: return@forEach
                        val dir = obj["dir"]?.jsonPrimitive?.contentOrNull
                        val file = obj["file"]?.jsonPrimitive?.contentOrNull
                            ?: obj["name"]?.jsonPrimitive?.contentOrNull
                        if (dir != null && file != null) {
                            ids.add("$dir/${file.substringBeforeLast('.')}")
                        }
                    }
                } else {
                    SessionLogBuffer.warn("HTTP", "Unexpected /v1/transfers payload: $raw")
                }
                ids
            }
        }
    }

    override suspend fun fetchThumbnail(photo: CameraPhoto): Result<ByteArray> =
        fetchImageBytes(photo, "thumb")

    override suspend fun fetchPreview(photo: CameraPhoto): Result<ByteArray> =
        fetchImageBytes(photo, "view")

    private suspend fun fetchImageBytes(photo: CameraPhoto, size: String): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val targetFile = photo.jpegFileName ?: photo.rawFileName ?: photo.fileName
                val req = Request.Builder()
                    .url("$baseUrl/v1/photos/${photo.dirName}/$targetFile?size=$size")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $targetFile?size=$size")
                    resp.body?.bytes() ?: throw IOException("Empty body")
                }
            }
        }

    override suspend fun fetchPhotoInfo(photo: CameraPhoto): Result<Map<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val targetFile = photo.jpegFileName ?: photo.rawFileName ?: photo.fileName
                val raw = executeGet("$baseUrl/v1/photos/${photo.dirName}/$targetFile/info")
                    ?: throw IOException("Empty info response")
                val obj = json.parseToJsonElement(raw).jsonObject
                obj.entries.associate { (k, v) -> k to (v.jsonPrimitive.contentOrNull ?: v.toString()) }
            }
        }

    override suspend fun streamFile(
        dirName: String,
        fileName: String,
        outputStream: OutputStream,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/v1/photos/$dirName/$fileName")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Download HTTP ${resp.code} for $dirName/$fileName")
                val body = resp.body ?: throw IOException("Empty response body")
                val total = body.contentLength()
                var readTotal = 0L
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        outputStream.write(buffer, 0, read)
                        readTotal += read
                        onProgress(readTotal, total)
                    }
                }
                outputStream.flush()
                readTotal
            }
        }.onFailure {
            SessionLogBuffer.error("HTTP", "streamFile($dirName/$fileName) failed", it)
        }
    }

    override suspend fun powerOffCamera(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/v1/device/finish")
                .post("{}".toRequestBody())
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("POST /v1/device/finish HTTP ${resp.code}")
            }
            SessionLogBuffer.info("HTTP", "Camera power-off command sent")
        }.onFailure {
            SessionLogBuffer.error("HTTP", "powerOffCamera() failed", it)
        }
    }

    override suspend fun disconnect() {
        onDisconnect()
    }

    fun openLiveViewStream(): Response {
        val primary = Request.Builder().url("$baseUrl/v1/liveview").get().build()
        val resp = client.newCall(primary).execute()
        if (resp.code == 404) {
            resp.close()
            SessionLogBuffer.info("HTTP", "/v1/liveview returned 404, falling back to /v1/display")
            val fallback = Request.Builder().url("$baseUrl/v1/display").get().build()
            val fbResp = client.newCall(fallback).execute()
            SessionLogBuffer.info("HTTP", "Live View active endpoint: /v1/display (HTTP ${fbResp.code})")
            return fbResp
        }
        SessionLogBuffer.info("HTTP", "Live View active endpoint: /v1/liveview (HTTP ${resp.code})")
        return resp
    }

    suspend fun touchFocus(xPercent: Int, yPercent: Int): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = FormBody.Builder()
                .add("pos", "${xPercent.coerceIn(0, 100)},${yPercent.coerceIn(0, 100)}")
                .build()
            val req = Request.Builder().url("$baseUrl/v1/lens/focus").post(body).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    SessionLogBuffer.warn("HTTP", "touchFocus HTTP ${resp.code}")
                }
            }
        }.onFailure {
            SessionLogBuffer.warn("HTTP", "touchFocus failed: ${it.message}")
        }
    }

    suspend fun triggerShutter(af: Boolean = true): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = FormBody.Builder()
                .add("af", if (af) "on" else "off")
                .build()
            val req = Request.Builder().url("$baseUrl/v1/camera/shoot").post(body).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("POST /v1/camera/shoot HTTP ${resp.code}")
            }
            SessionLogBuffer.info("HTTP", "Shutter triggered (af=$af)")
        }.onFailure {
            SessionLogBuffer.error("HTTP", "triggerShutter failed", it)
        }
    }

    private fun executeGet(url: String): String? {
        val req = Request.Builder().url(url).get().build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                SessionLogBuffer.warn("HTTP", "GET $url -> HTTP ${resp.code}")
                null
            } else {
                resp.body?.string()
            }
        }
    }

    companion object {
        private val DATE_FORMAT = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }

        fun parsePhotosJson(
            rawJson: String,
            storage: GrStorageTarget,
            reservedIds: Set<String> = emptySet()
        ): List<CameraPhoto> {
            val parser = Json { ignoreUnknownKeys = true; isLenient = true }
            val root = parser.parseToJsonElement(rawJson).jsonObject
            val dirs = root["dirs"]?.jsonArray ?: return emptyList()

            val grouped = linkedMapOf<String, MutableList<RawFileEntry>>()
            for (dirEl in dirs) {
                val dirObj = dirEl.jsonObject
                val dirName = dirObj["name"]?.jsonPrimitive?.contentOrNull ?: continue
                val files = dirObj["files"]?.jsonArray ?: continue
                for (fileEl in files) {
                    val fileName: String
                    var size = 0L
                    var dateMillis = 0L
                    var reservedFlag = false

                    if (fileEl is JsonObject) {
                        fileName = fileEl["name"]?.jsonPrimitive?.contentOrNull ?: continue
                        size = fileEl["size"]?.jsonPrimitive?.longOrNull ?: 0L
                        dateMillis = parseDate(fileEl["datetime"]?.jsonPrimitive?.contentOrNull)
                        reservedFlag = fileEl["reserved"]?.jsonPrimitive?.booleanOrNull == true ||
                            fileEl["transfer"]?.jsonPrimitive?.booleanOrNull == true
                    } else {
                        fileName = fileEl.jsonPrimitive.contentOrNull ?: continue
                    }

                    val ext = fileName.substringAfterLast('.', "").uppercase(Locale.US)
                    if (ext != "JPG" && ext != "JPEG" && ext != "DNG") continue

                    val basename = fileName.substringBeforeLast('.')
                    val key = "$dirName/$basename"
                    grouped.getOrPut(key) { mutableListOf() }.add(
                        RawFileEntry(dirName, fileName, basename, ext, size, dateMillis, reservedFlag)
                    )
                }
            }

            return grouped.map { (key, entries) ->
                val jpg = entries.firstOrNull { it.ext == "JPG" || it.ext == "JPEG" }
                val dng = entries.firstOrNull { it.ext == "DNG" }
                val primary = jpg ?: dng ?: entries.first()
                CameraPhoto(
                    id = key,
                    storage = storage,
                    dirName = primary.dirName,
                    fileName = primary.fileName,
                    basename = primary.basename,
                    hasJpeg = jpg != null,
                    hasRaw = dng != null,
                    jpegFileName = jpg?.fileName,
                    rawFileName = dng?.fileName,
                    sizeBytes = entries.sumOf { it.size },
                    captureDateMillis = entries.maxOf { it.dateMillis },
                    isReservedForTransfer = entries.any { it.reserved } || reservedIds.contains(key),
                    isAlreadyDownloaded = false
                )
            }.sortedByDescending { it.captureDateMillis }
        }

        private fun parseDate(raw: String?): Long {
            if (raw.isNullOrBlank()) return 0L
            return runCatching {
                synchronized(DATE_FORMAT) { DATE_FORMAT.parse(raw.take(19))?.time ?: 0L }
            }.getOrDefault(0L)
        }

        private data class RawFileEntry(
            val dirName: String,
            val fileName: String,
            val basename: String,
            val ext: String,
            val size: Long,
            val dateMillis: Long,
            val reserved: Boolean
        )
    }
}
