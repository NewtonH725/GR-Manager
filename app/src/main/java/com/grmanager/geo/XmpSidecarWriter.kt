package com.grmanager.geo

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Generates Adobe-compatible XMP sidecar XML for .DNG files.
 */
object XmpSidecarWriter {

    fun buildXmpContent(location: GeoLocation): String {
        val latStr = formatCoordinate(location.lat, posHemisphere = 'N', negHemisphere = 'S')
        val lonStr = formatCoordinate(location.lon, posHemisphere = 'E', negHemisphere = 'W')
        val altLine = location.ele?.let { ele ->
            val altRef = if (ele >= 0.0) 0 else 1
            val absAlt = abs(ele)
            val numerator = (absAlt * 100.0).roundToInt()
            """
            |      <exif:GPSAltitude>$numerator/100</exif:GPSAltitude>
            |      <exif:GPSAltitudeRef>$altRef</exif:GPSAltitudeRef>""".trimMargin()
        }.orEmpty()

        return """
            |<?xml version="1.0" encoding="UTF-8"?>
            |<x:xmpmeta xmlns:x="adobe:ns:meta/">
            |  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
            |    <rdf:Description rdf:about=""
            |        xmlns:exif="http://ns.adobe.com/exif/1.0/">
            |      <exif:GPSVersionID>2.2.0.0</exif:GPSVersionID>
            |      <exif:GPSLatitude>$latStr</exif:GPSLatitude>
            |      <exif:GPSLongitude>$lonStr</exif:GPSLongitude>
            |$altLine
            |    </rdf:Description>
            |  </rdf:RDF>
            |</x:xmpmeta>
        """.trimMargin().replace("\n\n", "\n")
    }

    /**
     * Formats decimal degrees as DD,MM.mmmmH (e.g., 45,27.8520N).
     */
    fun formatCoordinate(decimalDegrees: Double, posHemisphere: Char, negHemisphere: Char): String {
        val hemi = if (decimalDegrees >= 0.0) posHemisphere else negHemisphere
        val absVal = abs(decimalDegrees)
        val degrees = floor(absVal).toInt()
        val minutes = (absVal - degrees) * 60.0
        return String.format(Locale.US, "%d,%.4f%c", degrees, minutes, hemi)
    }
}
