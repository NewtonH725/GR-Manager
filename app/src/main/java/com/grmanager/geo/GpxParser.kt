package com.grmanager.geo

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.time.Instant

data class GpxTrackPoint(
    val lat: Double,
    val lon: Double,
    val ele: Double?,
    val timeEpochMillis: Long
)

data class GeoLocation(
    val lat: Double,
    val lon: Double,
    val ele: Double?
)

object GpxParser {

    fun parse(inputStream: InputStream): List<GpxTrackPoint> {
        val points = mutableListOf<GpxTrackPoint>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(inputStream, null)

        var eventType = parser.eventType
        var currentLat: Double? = null
        var currentLon: Double? = null
        var currentEle: Double? = null
        var currentTimeMillis: Long? = null
        var currentTag: String? = null

        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    if (currentTag == "trkpt") {
                        currentLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull()
                        currentLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull()
                        currentEle = null
                        currentTimeMillis = null
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        when (currentTag) {
                            "ele" -> currentEle = text.toDoubleOrNull()
                            "time" -> currentTimeMillis = runCatching {
                                Instant.parse(text).toEpochMilli()
                            }.getOrNull()
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "trkpt") {
                        val lat = currentLat
                        val lon = currentLon
                        val time = currentTimeMillis
                        if (lat != null && lon != null && time != null) {
                            points.add(GpxTrackPoint(lat, lon, currentEle, time))
                        }
                        currentLat = null
                        currentLon = null
                        currentEle = null
                        currentTimeMillis = null
                    }
                    currentTag = null
                }
            }
            eventType = parser.next()
        }

        return points.sortedBy { it.timeEpochMillis }
    }

    /**
     * Binary-searches sorted trackpoints and linearly interpolates lat/lon/ele.
     * Returns null if outside track range or if gap to nearest point exceeds maxGapMinutes.
     */
    fun interpolateLocation(
        trackPoints: List<GpxTrackPoint>,
        photoTimestampUtc: Long,
        maxGapMinutes: Int = 15,
        cameraClockOffsetMinutes: Int = 0
    ): GeoLocation? {
        if (trackPoints.isEmpty()) return null
        val adjustedTime = photoTimestampUtc + cameraClockOffsetMinutes * 60_000L
        val maxGapMillis = maxGapMinutes * 60_000L

        if (adjustedTime < trackPoints.first().timeEpochMillis ||
            adjustedTime > trackPoints.last().timeEpochMillis
        ) {
            return null
        }

        var low = 0
        var high = trackPoints.size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val midTime = trackPoints[mid].timeEpochMillis
            when {
                midTime < adjustedTime -> low = mid + 1
                midTime > adjustedTime -> high = mid - 1
                else -> {
                    val exact = trackPoints[mid]
                    return GeoLocation(exact.lat, exact.lon, exact.ele)
                }
            }
        }

        // Now high < low: trackPoints[high] < adjustedTime < trackPoints[low]
        val before = trackPoints[high.coerceAtLeast(0)]
        val after = trackPoints[low.coerceAtMost(trackPoints.lastIndex)]
        val span = after.timeEpochMillis - before.timeEpochMillis
        if (span <= 0L) return GeoLocation(before.lat, before.lon, before.ele)

        val gapBefore = adjustedTime - before.timeEpochMillis
        val gapAfter = after.timeEpochMillis - adjustedTime
        if (gapBefore > maxGapMillis && gapAfter > maxGapMillis) {
            return null
        }

        val t = gapBefore.toDouble() / span.toDouble()
        val lat = before.lat + (after.lat - before.lat) * t
        val lon = before.lon + (after.lon - before.lon) * t
        val ele = if (before.ele != null && after.ele != null) {
            before.ele + (after.ele - before.ele) * t
        } else {
            before.ele ?: after.ele
        }
        return GeoLocation(lat, lon, ele)
    }
}
