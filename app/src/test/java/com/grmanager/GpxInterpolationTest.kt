package com.grmanager

import com.grmanager.geo.GpxParser
import com.grmanager.geo.GpxTrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GpxInterpolationTest {

    @Test
    fun interpolatesLinearlyAndRespectsGapAndOffset() {
        val t0 = 1_700_000_000_000L
        val t1 = t0 + 10 * 60_000L // +10 min
        val points = listOf(
            GpxTrackPoint(45.0, 9.0, 100.0, t0),
            GpxTrackPoint(45.1, 9.2, 200.0, t1)
        )

        // Exact midpoint (+5 min)
        val mid = GpxParser.interpolateLocation(points, t0 + 5 * 60_000L)
        assertNotNull(mid)
        assertEquals(45.05, mid!!.lat, 0.0001)
        assertEquals(9.1, mid.lon, 0.0001)
        assertEquals(150.0, mid.ele!!, 0.01)

        // With camera clock offset (-5 min): photo at t1 -> adjusted to t0 + 5 min
        val withOffset = GpxParser.interpolateLocation(
            points,
            photoTimestampUtc = t1,
            cameraClockOffsetMinutes = -5
        )
        assertNotNull(withOffset)
        assertEquals(45.05, withOffset!!.lat, 0.0001)

        // Outside range -> null
        assertNull(GpxParser.interpolateLocation(points, t0 - 1_000L))
        assertNull(GpxParser.interpolateLocation(points, t1 + 1_000L))

        // Gap > maxGapMinutes -> null
        val widePoints = listOf(
            GpxTrackPoint(45.0, 9.0, 100.0, t0),
            GpxTrackPoint(45.1, 9.2, 200.0, t0 + 60 * 60_000L)
        )
        assertNull(GpxParser.interpolateLocation(widePoints, t0 + 30 * 60_000L, maxGapMinutes = 15))
    }
}
