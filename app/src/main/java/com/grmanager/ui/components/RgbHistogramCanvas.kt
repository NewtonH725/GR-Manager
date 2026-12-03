package com.grmanager.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

data class RgbHistogramData(
    val r: FloatArray,
    val g: FloatArray,
    val b: FloatArray,
    val luma: FloatArray,
    val hasShadowClip: Boolean,
    val hasHighlightClip: Boolean
)

suspend fun computeHistogram(bitmap: Bitmap): RgbHistogramData = withContext(Dispatchers.Default) {
    val rBins = IntArray(256)
    val gBins = IntArray(256)
    val bBins = IntArray(256)
    val lBins = IntArray(256)

    val w = bitmap.width
    val h = bitmap.height
    val step = max(1, max(w, h) / 256)
    val rowPixels = IntArray(w)

    var y = 0
    while (y < h) {
        bitmap.getPixels(rowPixels, 0, w, 0, y, w, 1)
        var x = 0
        while (x < w) {
            val px = rowPixels[x]
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val l = ((0.299f * r + 0.587f * g + 0.114f * b).toInt()).coerceIn(0, 255)
            rBins[r]++
            gBins[g]++
            bBins[b]++
            lBins[l]++
            x += step
        }
        y += step
    }

    var peak = 1
    for (i in 1..254) {
        peak = max(peak, max(max(rBins[i], gBins[i]), max(bBins[i], lBins[i])))
    }

    val rNorm = FloatArray(256) { (rBins[it].toFloat() / peak).coerceIn(0f, 1f) }
    val gNorm = FloatArray(256) { (gBins[it].toFloat() / peak).coerceIn(0f, 1f) }
    val bNorm = FloatArray(256) { (bBins[it].toFloat() / peak).coerceIn(0f, 1f) }
    val lNorm = FloatArray(256) { (lBins[it].toFloat() / peak).coerceIn(0f, 1f) }

    RgbHistogramData(
        r = rNorm,
        g = gNorm,
        b = bNorm,
        luma = lNorm,
        hasShadowClip = lBins[0] > peak * 0.15f,
        hasHighlightClip = lBins[255] > peak * 0.15f
    )
}

@Composable
fun RgbHistogramCanvas(
    data: RgbHistogramData,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .background(Color(0xBB111214), RoundedCornerShape(8.dp))
            .padding(6.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            fun drawChannel(bins: FloatArray, color: Color) {
                val path = Path()
                path.moveTo(0f, h)
                for (i in 0..255) {
                    val x = (i / 255f) * w
                    val y = h - (bins[i] * h)
                    path.lineTo(x, y)
                }
                path.lineTo(w, h)
                path.close()
                drawPath(path, color = color.copy(alpha = 0.22f))
                drawPath(path, color = color.copy(alpha = 0.8f), style = Stroke(width = 1.5f))
            }

            drawChannel(data.r, Color(0xFFEF4444))
            drawChannel(data.g, Color(0xFF22C55E))
            drawChannel(data.b, Color(0xFF3B82F6))
            drawChannel(data.luma, Color.White)

            if (data.hasShadowClip) {
                drawCircle(Color(0xFF60A5FA), radius = 4f, center = Offset(6f, 6f))
            }
            if (data.hasHighlightClip) {
                drawCircle(Color(0xFFF59E0B), radius = 4f, center = Offset(w - 6f, 6f))
            }
        }
    }
}
