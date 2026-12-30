package local.signallab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.signallab.SignalLabViewModel
import local.signallab.dsp.DB_FLOOR
import local.signallab.dsp.SpectrumScale

private val FREQ_TICKS = listOf(
    50f to "50", 100f to "100", 200f to "200", 500f to "500",
    1000f to "1k", 2000f to "2k", 5000f to "5k", 10000f to "10k",
)

fun formatHz(hz: Float): String =
    if (hz >= 1000f) "%.2f kHz".format(hz / 1000f) else "%.1f Hz".format(hz)

@Composable
fun Readout(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.background(Panel, RoundedCornerShape(10.dp)).padding(10.dp)) {
        Text(label, color = TextDim, fontSize = 11.sp)
        Text(
            value,
            color = color,
            fontSize = 20.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
fun PauseButton(vm: SignalLabViewModel, modifier: Modifier = Modifier) {
    Button(onClick = { vm.paused = !vm.paused }, modifier = modifier) {
        Icon(if (vm.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, contentDescription = null)
        Text(if (vm.paused) "继续" else "暂停")
    }
}

@Composable
fun ColumnScope.SpectrumScreen(vm: SignalLabViewModel) {
    val frame = vm.frame
    val peakHz = frame?.peakFreqHz ?: 0f

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Readout("峰值频率", if (peakHz > 0f) formatHz(peakHz) else "—", Amber, Modifier.weight(1f))
        Readout("峰值 dBFS", frame?.let { "%.1f".format(it.peakDb) } ?: "—", Teal, Modifier.weight(1f))
        PauseButton(vm)
    }

    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = TextDim, fontSize = 10.sp)

    Canvas(Modifier.fillMaxWidth().weight(1f).background(Panel, RoundedCornerShape(10.dp))) {
        val w = size.width
        val h = size.height
        fun yOf(db: Float) = h * (db.coerceIn(DB_FLOOR, 0f) / DB_FLOOR)

        for (db in listOf(-20f, -40f, -60f, -80f, -100f)) {
            drawLine(GridLine, Offset(0f, yOf(db)), Offset(w, yOf(db)))
            drawText(measurer.measure("${db.toInt()}", labelStyle), topLeft = Offset(4f, yOf(db)))
        }
        for ((hz, label) in FREQ_TICKS) {
            val x = SpectrumScale.fraction(hz) * w
            drawLine(GridLine, Offset(x, 0f), Offset(x, h))
            drawText(measurer.measure(label, labelStyle), topLeft = Offset(x + 3f, h - 16.dp.toPx()))
        }

        val current = frame ?: return@Canvas
        val bins = current.bins
        if (bins.isEmpty()) return@Canvas
        val line = Path()
        bins.forEachIndexed { i, db ->
            val x = (i + 0.5f) / bins.size * w
            if (i == 0) line.moveTo(x, yOf(db)) else line.lineTo(x, yOf(db))
        }
        val area = Path().apply {
            addPath(line)
            lineTo((bins.size - 0.5f) / bins.size * w, h)
            lineTo(0.5f / bins.size * w, h)
            close()
        }
        clipRect {
            drawPath(area, Brush.verticalGradient(listOf(Teal.copy(alpha = 0.45f), Color.Transparent)))
            drawPath(line, Teal, style = Stroke(width = 1.5.dp.toPx()))
            if (peakHz > 0f) {
                val x = SpectrumScale.fraction(peakHz) * w
                val y = yOf(current.peakDb)
                drawLine(Amber.copy(alpha = 0.6f), Offset(x, 0f), Offset(x, h))
                drawCircle(Amber, 4.dp.toPx(), Offset(x, y))
                val text = measurer.measure(
                    "${formatHz(peakHz)}  ${"%.1f".format(current.peakDb)} dBFS",
                    TextStyle(color = Amber, fontSize = 11.sp),
                )
                val tx = (x + 6.dp.toPx()).coerceAtMost((w - text.size.width).coerceAtLeast(0f))
                val ty = (y - text.size.height - 4.dp.toPx()).coerceAtLeast(0f)
                drawText(text, topLeft = Offset(tx, ty))
            }
        }
    }

    Canvas(Modifier.fillMaxWidth().weight(1f)) {
        vm.waterfall.version // 订阅位图更新
        drawImage(
            image = vm.waterfall.image,
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.Low,
        )
    }
}
