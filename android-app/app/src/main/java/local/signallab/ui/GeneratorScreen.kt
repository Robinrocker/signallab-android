package local.signallab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.ln
import kotlin.math.pow
import local.signallab.SignalLabViewModel

/** 下标即 JNI waveform 编号。 */
private val WAVEFORMS = listOf("正弦", "方波", "三角", "锯齿", "白噪", "粉噪")
private val PRESETS = listOf(100f to "100 Hz", 440f to "440 Hz", 1000f to "1 kHz", 4000f to "4 kHz", 10000f to "10 kHz")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.GeneratorScreen(vm: SignalLabViewModel) {
    val playing by vm.generator.playing.collectAsStateWithLifecycle()
    val error by vm.generator.error.collectAsStateWithLifecycle()
    val isNoise = vm.waveform >= 4
    val card = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(12.dp)

    Column(
        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(card) {
            Text("波形", color = TextDim, fontSize = 12.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WAVEFORMS.forEachIndexed { index, name ->
                    FilterChip(
                        selected = vm.waveform == index,
                        onClick = { vm.selectWaveform(index) },
                        label = { Text(name) },
                    )
                }
            }
        }

        Column(card, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (isNoise) "宽带噪声" else formatHz(vm.frequency),
                color = Amber,
                fontSize = 40.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
            // 对数刻度：0..1 映射 20Hz..20kHz
            Slider(
                value = ln(vm.frequency / 20f) / ln(1000f),
                onValueChange = { vm.changeFrequency(20f * 1000f.pow(it)) },
                enabled = !isNoise,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PRESETS.forEach { (hz, label) ->
                    FilterChip(
                        selected = vm.frequency == hz,
                        onClick = { vm.changeFrequency(hz) },
                        enabled = !isNoise,
                        label = { Text(label) },
                    )
                }
            }
        }

        Column(card) {
            Text("增益 ${(vm.gain * 100).toInt()}%", color = TextPrimary)
            Slider(value = vm.gain, onValueChange = vm::changeGain)
            Text("先调低系统媒体音量再播放；高频与方波在大音量下可能损伤听力或扬声器。", color = TextDim, fontSize = 12.sp)
        }

        error?.let { Text(it, color = Danger) }
    }

    // 固定在底部，任何滚动位置都能立即静音
    Button(
        onClick = { if (playing) vm.generator.stop() else vm.generator.start() },
        modifier = Modifier.fillMaxWidth().height(64.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (playing) Danger else Teal),
    ) {
        Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, contentDescription = null)
        Text(if (playing) "静音 / 停止" else "播放", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}
