package com.grmanager

import com.grmanager.transport.wifi.GrCameraEvent
import com.grmanager.transport.wifi.RicohEventSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RicohEventParserTest {

    @Test
    fun parsesBatteryPhotoStorageAndUnknownEvents() {
        val bat = RicohEventSocket.parseEvent("""{"battery": 85}""")
        assertTrue(bat is GrCameraEvent.BatteryUpdated)
        assertEquals(85, (bat as GrCameraEvent.BatteryUpdated).percent)

        val cap = RicohEventSocket.parseEvent("""{"dir": "100RICOH", "file": "R0001234.JPG"}""")
        assertTrue(cap is GrCameraEvent.PhotoCaptured)
        assertEquals("100RICOH", (cap as GrCameraEvent.PhotoCaptured).dirName)
        assertEquals("R0001234.JPG", cap.fileName)

        val storage = RicohEventSocket.parseEvent("""{"storages": []}""")
        assertTrue(storage is GrCameraEvent.StorageChanged)

        val unknown = RicohEventSocket.parseEvent("""{"foo": "bar"}""")
        assertTrue(unknown is GrCameraEvent.RawUnknown)
    }
}
