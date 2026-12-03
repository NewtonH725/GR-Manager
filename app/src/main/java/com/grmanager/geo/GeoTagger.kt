package com.grmanager.geo

import androidx.exifinterface.media.ExifInterface
import com.grmanager.diagnostics.SessionLogBuffer
import java.io.File

object GeoTagger {

    fun tagJpegFile(jpegFile: File, location: GeoLocation) {
        runCatching {
            val exif = ExifInterface(jpegFile.absolutePath)
            exif.setLatLong(location.lat, location.lon)
            location.ele?.let { exif.setAltitude(it) }
            exif.saveAttributes()
            SessionLogBuffer.info("GEO", "Tagged ${jpegFile.name} (${location.lat}, ${location.lon})")
        }.onFailure {
            SessionLogBuffer.warn("GEO", "Failed to tag ${jpegFile.name}: ${it.message}")
        }
    }
}
