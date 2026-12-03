package com.grmanager

import com.grmanager.transport.GrStorageTarget
import com.grmanager.transport.wifi.RicohHttpTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RicohParserTest {

    @Test
    fun groupsJpgAndDngPairsAndSortsDescending() {
        val json = """
            {
              "dirs": [
                {
                  "name": "100RICOH",
                  "files": [
                    {"name": "R0001001.JPG", "size": 5000000, "datetime": "2026-12-01T10:00:00"},
                    {"name": "R0001001.DNG", "size": 25000000, "datetime": "2026-12-01T10:00:00"},
                    {"name": "R0001002.JPG", "size": 4500000, "datetime": "2026-12-02T14:30:00"}
                  ]
                }
              ]
            }
        """.trimIndent()

        val photos = RicohHttpTransport.parsePhotosJson(
            rawJson = json,
            storage = GrStorageTarget.SD_CARD,
            reservedIds = setOf("100RICOH/R0001002")
        )

        assertEquals(2, photos.size)
        // Sorted descending by date
        assertEquals("R0001002", photos[0].basename)
        assertTrue(photos[0].isReservedForTransfer)
        assertFalse(photos[0].hasRaw)

        assertEquals("R0001001", photos[1].basename)
        assertTrue(photos[1].hasJpeg)
        assertTrue(photos[1].hasRaw)
        assertEquals(30_000_000L, photos[1].sizeBytes)
    }
}
