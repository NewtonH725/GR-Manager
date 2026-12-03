package com.grmanager.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Downscales a JPEG to a max long edge of 2048px (~3MP, quality 90%)
 * while preserving EXIF metadata including TAG_ORIENTATION.
 */
object JpegLocalResizer {

    private const val MAX_LONG_EDGE = 2048
    private const val JPEG_QUALITY = 90

    fun resizeTo3Mp(sourceFile: File, destFile: File) {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, boundsOpts)

        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) {
            sourceFile.copyTo(destFile, overwrite = true)
            return
        }

        val longEdge = max(srcW, srcH)
        if (longEdge <= MAX_LONG_EDGE) {
            sourceFile.copyTo(destFile, overwrite = true)
            return
        }

        var sampleSize = 1
        while (longEdge / (sampleSize * 2) >= MAX_LONG_EDGE) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
            ?: run {
                sourceFile.copyTo(destFile, overwrite = true)
                return
            }

        val scale = MAX_LONG_EDGE.toFloat() / max(decoded.width, decoded.height).toFloat()
        val targetW = (decoded.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (decoded.height * scale).roundToInt().coerceAtLeast(1)

        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        FileOutputStream(destFile).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        }
        scaled.recycle()

        copyExif(sourceFile, destFile)
    }

    private fun copyExif(src: File, dst: File) {
        runCatching {
            val srcExif = ExifInterface(src.absolutePath)
            val dstExif = ExifInterface(dst.absolutePath)
            val tags = listOf(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.TAG_DATETIME,
                ExifInterface.TAG_DATETIME_ORIGINAL,
                ExifInterface.TAG_MAKE,
                ExifInterface.TAG_MODEL,
                ExifInterface.TAG_F_NUMBER,
                ExifInterface.TAG_EXPOSURE_TIME,
                ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
                ExifInterface.TAG_FOCAL_LENGTH,
                ExifInterface.TAG_GPS_LATITUDE,
                ExifInterface.TAG_GPS_LONGITUDE,
                ExifInterface.TAG_GPS_LATITUDE_REF,
                ExifInterface.TAG_GPS_LONGITUDE_REF
            )
            for (tag in tags) {
                srcExif.getAttribute(tag)?.let { dstExif.setAttribute(tag, it) }
            }
            dstExif.saveAttributes()
        }
    }
}
