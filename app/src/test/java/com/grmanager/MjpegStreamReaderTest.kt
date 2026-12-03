package com.grmanager

import com.grmanager.transport.wifi.MjpegStreamReader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream

class MjpegStreamReaderTest {

    @Test
    fun extractsJpegFramesAcrossMultipartBoundaries() = runBlocking {
        val frame1 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())
        val frame2 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x03, 0x04, 0x05, 0xFF.toByte(), 0xD9.toByte())
        val header = "--frame\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray()
        val payload = header + frame1 + "\r\n".toByteArray() + header + frame2 + "\r\n".toByteArray()

        val extracted = mutableListOf<ByteArray>()
        val reader = MjpegStreamReader()
        reader.readStream(ByteArrayInputStream(payload)) { bytes ->
            extracted.add(bytes)
        }

        assertEquals(2, extracted.size)
        assertEquals(frame1.toList(), extracted[0].toList())
        assertEquals(frame2.toList(), extracted[1].toList())
    }
}
