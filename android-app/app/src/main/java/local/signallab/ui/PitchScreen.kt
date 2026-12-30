package local.signallab.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import local.signallab.SignalLabViewModel
import local.signallab.dsp.noteName

private const val IN_TUNE_CENTS = 5f
private const val SWEEP_DEGREES = 60f // 指针左右最大偏转角

@Composable
fun ColumnScope.PitchScreen(vm: SignalLabViewModel) {
    val frame = vm.frame
    val pitched = frame?.takeIf { it.hasPitch }
    val cents = pitched?.cents?.coerceIn(-50f, 50f) ?: 0f
    val noteColor = when {
        pitched == null -> TextDim
        abs(cents) <= IN_TUNE_CENTS -> Teal
        else -> Amber
    }

    Column(
        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                pitched?.let { noteName(it.midiNote) } ?: "—",
                fontSize = 84.sp,
                fontWeight = FontWeight.Black,
                color = noteColor,
            )
            Text(
                pitched?.let { "${formatHz(it.pitchHz)}   ${"%+.0f".format(cents)} cents" } ?: "无明确音高",
                color = TextDim,
                fontFamily = FontFamily.Monospace,
            )
            CentsGauge(cents, pitched != null)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("−50 偏低", color = TextDim, fontSize = 11.sp)
                Text("0", color = Teal, fontSize = 11.sp)
                Text("偏高 +50", color = TextDim, fontSize = 11.sp)
            }
        }

        val spl = frame?.splDb
        Column(
            Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("估算声压级（未校准）", color = TextDim, fontSize = 11.sp)
            Text(
                spl?.let { "%.1f dB".format(it) } ?: "— dB",
                fontSize = 52.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = if ((spl ?: 0f) >= 85f) Danger else TextPrimary,
            )
            val level by animateFloatAsState(((spl ?: 0f) / 120f).coerceIn(0f, 1f), label = "level")
            LinearProgressIndicator(
                progress = { level },
                modifier = Modifier.fillMaxWidth().height(12.dp),
                color = when {
                    level >= 85f / 120f -> Danger
                    level >= 70f / 120f -> Amber
                    else -> Teal
                },
                trackColor = PanelHigh,
                drawStopIndicator = {},
            )
            Text(
                "RMS ${frame?.let { "%.1f".format(it.rmsDb) } ?: "—"} dBFS",
                color = TextDim,
                fontSize = 12.sp,
            )
        }

        val stats = vm.stats
        val has = stats.count > 0
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Readout("Min", if (has) "%.1f".format(stats.min) else "—", Teal, Modifier.weight(1f))
            Readout("Avg (Leq)", if (has) "%.1f".format(stats.avg) else "—", TextPrimary, Modifier.weight(1f))
            Readout("Max", if (has) "%.1f".format(stats.max) else "—", Amber, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = vm::resetStats) { Text("重置统计") }
            PauseButton(vm)
        }
    }
}

@Composable
private fun CentsGauge(cents: Float, active: Boolean) {
    val needle by animateFloatAsState(cents, label = "cents")
    Canvas(Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp)) {
        val radius = min(size.height - 8.dp.toPx(), size.width / 2f)
        val pivot = Offset(size.width / 2f, size.height - 4.dp.toPx())
        val topLeft = Offset(pivot.x - radius, pivot.y - radius)
        val arc = Size(radius * 2, radius * 2)
        val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
        val inTune = SWEEP_DEGREES * IN_TUNE_CENTS / 50f

        drawArc(GridLine, 270f - SWEEP_DEGREES, SWEEP_DEGREES * 2, false, topLeft, arc, style = stroke)
        drawArc(Teal, 270f - inTune, inTune * 2, false, topLeft, arc, style = stroke)

        fun point(value: Float, r: Float): Offset {
            val rad = Math.toRadians((270f + value / 50f * SWEEP_DEGREES).toDouble()).toFloat()
            return Offset(pivot.x + r * cos(rad), pivot.y + r * sin(rad))
        }
        for (tick in -50..50 step 10) {
            val inner = if (tick == 0) 0.76f else 0.84f
            drawLine(TextDim, point(tick.toFloat(), radius * inner), point(tick.toFloat(), radius * 0.92f), 2.dp.toPx())
        }
        val color = if (!active) GridLine else if (abs(needle) <= IN_TUNE_CENTS) Teal else Amber
        drawLine(color, pivot, point(needle, radius * 0.9f), 4.dp.toPx(), StrokeCap.Round)
        drawCircle(color, 7.dp.toPx(), pivot)
    }
}
