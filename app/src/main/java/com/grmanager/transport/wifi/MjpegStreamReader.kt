package com.grmanager.transport.wifi

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Reads an MJPEG (multipart/x-mixed-replace) stream, extracting JPEG frames
 * via SOI (0xFF 0xD8) and EOI (0xFF 0xD9) markers on a reusable buffer.
 */
class MjpegStreamReader {

    private val _frames = MutableStateFlow<ImageBitmap?>(null)
    val frames: StateFlow<ImageBitmap?> = _frames.asStateFlow()

    suspend fun readStream(
        inputStream: InputStream,
        onFrameBytes: (ByteArray) -> Unit = { bytes ->
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()?.let {
                _frames.value = it
            }
        }
    ) = withContext(Dispatchers.IO) {
        val frameBuffer = ByteArrayOutputStream(64 * 1024)
        val readBuf = ByteArray(8192)
        var inFrame = false
        var prevByte = -1

        while (isActive) {
            val count = inputStream.read(readBuf)
            if (count == -1) break

            for (i in 0 until count) {
                val b = readBuf[i].toInt() and 0xFF
                if (!inFrame) {
                    if (prevByte == 0xFF && b == 0xD8) {
                        frameBuffer.reset()
                        frameBuffer.write(0xFF)
                        frameBuffer.write(0xD8)
                        inFrame = true
                    }
                } else {
                    frameBuffer.write(b)
                    if (prevByte == 0xFF && b == 0xD9) {
                        inFrame = false
                        onFrameBytes(frameBuffer.toByteArray())
                    }
                }
                prevByte = b
            }
        }
    }

    fun clear() {
        _frames.value = null
    }
}
