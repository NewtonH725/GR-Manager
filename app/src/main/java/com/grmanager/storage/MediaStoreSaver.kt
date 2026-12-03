package com.grmanager.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.grmanager.diagnostics.SessionLogBuffer
import com.grmanager.geo.GeoLocation
import com.grmanager.geo.GeoTagger
import com.grmanager.geo.XmpSidecarWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class MediaStoreSaver(private val context: Context) {

    /**
     * Saves a downloaded temp file atomically to MediaStore (IS_PENDING = 1 -> 0).
     * - For .JPG: applies GeoLocation EXIF tags if provided.
     * - For .DNG: never modifies the .DNG; if GeoLocation is provided, writes a <basename>.xmp
     *   sidecar alongside the .DNG in SAF folder (if configured) or MediaStore.Downloads.
     */
    suspend fun saveFile(
        tempFile: File,
        displayName: String,
        isDng: Boolean,
        highIsoThreshold: Int,
        location: GeoLocation? = null,
        safTreeUri: String? = null
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val isHighIso = if (isDng && highIsoThreshold > 0) {
                val iso = readIso(tempFile)
                (iso != null && iso >= highIsoThreshold).also { matched ->
                    if (matched) {
                        SessionLogBuffer.info("STORAGE", "$displayName ISO=$iso >= $highIsoThreshold -> HighISO")
                    }
                }
            } else {
                false
            }

            if (!isDng && location != null) {
                GeoTagger.tagJpegFile(tempFile, location)
            }

            if (isDng && location != null) {
                val xmpContent = XmpSidecarWriter.buildXmpContent(location)
                val xmpName = "${displayName.substringBeforeLast('.')}.xmp"

                if (!safTreeUri.isNullOrBlank()) {
                    val treeUri = Uri.parse(safTreeUri)
                    val dngUri = writeToSafTree(treeUri, displayName, "image/x-adobe-dng", tempFile.readBytes())
                    writeToSafTree(treeUri, xmpName, "application/rdf+xml", xmpContent.toByteArray(Charsets.UTF_8))
                    SessionLogBuffer.info("STORAGE", "Saved $displayName + $xmpName to SAF folder")
                    return@runCatching dngUri
                } else {
                    val dlFolder = if (isHighIso) "Download/GRManager/HighISO" else "Download/GRManager"
                    val dngUri = writeToMediaStore(
                        collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        relativePath = dlFolder,
                        displayName = displayName,
                        mimeType = "image/x-adobe-dng",
                        bytes = tempFile.readBytes()
                    )
                    writeToMediaStore(
                        collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        relativePath = dlFolder,
                        displayName = xmpName,
                        mimeType = "application/rdf+xml",
                        bytes = xmpContent.toByteArray(Charsets.UTF_8)
                    )
                    SessionLogBuffer.info("STORAGE", "Saved $displayName + $xmpName to $dlFolder")
                    return@runCatching dngUri
                }
            }

            val subFolder = if (isHighIso) "Pictures/GRManager/HighISO" else "Pictures/GRManager"
            val mimeType = if (isDng) "image/x-adobe-dng" else "image/jpeg"
            val uri = writeToMediaStore(
                collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                relativePath = subFolder,
                displayName = displayName,
                mimeType = mimeType,
                bytes = tempFile.readBytes()
            )
            SessionLogBuffer.info("STORAGE", "Saved $displayName to $subFolder")
            uri
        }.onFailure {
            SessionLogBuffer.error("STORAGE", "Failed to save $displayName", it)
        }
    }

    private fun writeToMediaStore(
        collection: Uri,
        relativePath: String,
        displayName: String,
        mimeType: String,
        bytes: ByteArray
    ): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException("MediaStore insert returned null for $displayName")

        return try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
            } ?: throw IllegalStateException("Impossibile aprire OutputStream per $uri")

            val doneValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, doneValues, null, null)
            uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    private fun writeToSafTree(
        treeUri: Uri,
        displayName: String,
        mimeType: String,
        bytes: ByteArray
    ): Uri {
        val resolver = context.contentResolver
        val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val docUri = DocumentsContract.createDocument(resolver, parentDocUri, mimeType, displayName)
            ?: throw IllegalStateException("SAF createDocument returned null for $displayName")
        resolver.openOutputStream(docUri)?.use { out ->
            out.write(bytes)
        } ?: throw IllegalStateException("Impossibile aprire SAF OutputStream per $displayName")
        return docUri
    }

    suspend fun getDownloadedBasenames(): Set<String> = withContext(Dispatchers.IO) {
        val result = mutableSetOf<String>()
        val projection = arrayOf(MediaStore.Images.Media.DISPLAY_NAME)
        val selection = "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("${Environment.DIRECTORY_PICTURES}/GRManager%")

        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                null
            )?.use { cursor ->
                val idx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(idx) ?: continue
                    result.add(name.substringBeforeLast('.').uppercase(Locale.US))
                }
            }
        }.onFailure {
            SessionLogBuffer.warn("STORAGE", "Dedup query failed: ${it.message}")
        }
        result
    }

    private fun readIso(file: File): Int? = runCatching {
        val exif = ExifInterface(file.absolutePath)
        exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, -1)
            .takeIf { it > 0 }
    }.getOrNull()
}
