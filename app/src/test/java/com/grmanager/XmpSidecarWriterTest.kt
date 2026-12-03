package com.grmanager

import com.grmanager.geo.GeoLocation
import com.grmanager.geo.XmpSidecarWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XmpSidecarWriterTest {

    @Test
    fun formatsCoordinatesAndBuildsValidXmp() {
        assertEquals("45,30.0000N", XmpSidecarWriter.formatCoordinate(45.5, 'N', 'S'))
        assertEquals("12,15.0000S", XmpSidecarWriter.formatCoordinate(-12.25, 'N', 'S'))
        assertEquals("9,11.4000E", XmpSidecarWriter.formatCoordinate(9.19, 'E', 'W'))
        assertEquals("73,59.1000W", XmpSidecarWriter.formatCoordinate(-73.985, 'E', 'W'))

        val xmp = XmpSidecarWriter.buildXmpContent(GeoLocation(45.5, 9.19, 120.5))
        assertTrue(xmp.contains("<rdf:RDF"))
        assertTrue(xmp.contains("xmlns:exif=\"http://ns.adobe.com/exif/1.0/\""))
        assertTrue(xmp.contains("<exif:GPSVersionID>2.2.0.0</exif:GPSVersionID>"))
        assertTrue(xmp.contains("<exif:GPSLatitude>45,30.0000N</exif:GPSLatitude>"))
        assertTrue(xmp.contains("<exif:GPSLongitude>9,11.4000E</exif:GPSLongitude>"))
        assertTrue(xmp.contains("<exif:GPSAltitude>12050/100</exif:GPSAltitude>"))
        assertTrue(xmp.contains("<exif:GPSAltitudeRef>0</exif:GPSAltitudeRef>"))
    }
}
