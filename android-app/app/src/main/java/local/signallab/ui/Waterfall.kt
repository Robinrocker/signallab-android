package local.signallab.ui

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import local.signallab.dsp.SPECTRUM_BINS

private const val ROWS = 160
private const val LOW_DB = -110f
private const val HIGH_DB = -15f

/** 瀑布图像素缓冲：一列一个 bin，一行一帧，最新行在顶部。只在主线程访问。 */
class Waterfall {
    private val palette = buildPalette()
    private val pixels = IntArray(SPECTRUM_BINS * ROWS) { palette[0] }
    private val bitmap = Bitmap.createBitmap(SPECTRUM_BINS, ROWS, Bitmap.Config.ARGB_8888)

    val image = bitmap.asImageBitmap()

    /** 绘制时读取它，使 Canvas 在位图更新后重绘。 */
    var version by mutableIntStateOf(0)
        private set

    init {
        upload()
    }

    fun push(bins: FloatArray) {
        if (bins.isEmpty()) return
        pixels.copyInto(pixels, SPECTRUM_BINS, 0, pixels.size - SPECTRUM_BINS)
        for (x in 0 until SPECTRUM_BINS) {
            val db = bins[x * bins.size / SPECTRUM_BINS]
            val t = ((db - LOW_DB) / (HIGH_DB - LOW_DB)).coerceIn(0f, 1f)
            pixels[x] = palette[(t * 255).toInt()]
        }
        upload()
        version++
    }

    private fun upload() {
        bitmap.setPixels(pixels, 0, SPECTRUM_BINS, 0, 0, SPECTRUM_BINS, ROWS)
    }

    private fun buildPalette(): IntArray {
        val stops = listOf(
            Background,
            androidx.compose.ui.graphics.Color(0xFF12355B),
            androidx.compose.ui.graphics.Color(0xFF0F766E),
            Teal,
            Amber,
            androidx.compose.ui.graphics.Color(0xFFFFF4D6),
        )
        return IntArray(256) { i ->
            val p = i / 255f * (stops.size - 1)
            val k = p.toInt().coerceAtMost(stops.size - 2)
            lerp(stops[k], stops[k + 1], p - k).toArgb()
        }
    }
}
