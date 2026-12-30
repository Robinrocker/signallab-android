package local.signallab.dsp

import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

const val SAMPLE_RATE = 48_000
const val FRAME_SIZE = 4_096
const val SPECTRUM_BINS = 256
const val HEADER_SIZE = 7
const val MIN_FREQ = 20f
const val DB_FLOOR = -120f

/** analyzeFrame 打包数组的解析结果。 */
class AnalysisFrame(
    val rmsDb: Float,
    val splDb: Float,
    val peakFreqHz: Float,
    val pitchHz: Float,
    val midiNote: Float,
    val cents: Float,
    val bins: FloatArray,
) {
    val hasPitch: Boolean get() = pitchHz > 0f && midiNote >= 0f
    val peakDb: Float get() = bins.maxOrNull() ?: DB_FLOOR

    companion object {
        fun parse(raw: FloatArray): AnalysisFrame {
            check(raw.size >= HEADER_SIZE) { "analyzeFrame 返回长度 ${raw.size}，小于 $HEADER_SIZE" }
            val count = raw[6].toInt().coerceIn(0, raw.size - HEADER_SIZE)
            return AnalysisFrame(
                rmsDb = raw[0],
                splDb = raw[1],
                peakFreqHz = raw[2],
                pitchHz = raw[3],
                midiNote = raw[4],
                cents = raw[5],
                bins = raw.copyOfRange(HEADER_SIZE, HEADER_SIZE + count),
            )
        }
    }
}

/** 频谱 bin 与频率的对应关系（对数分布，20Hz..Nyquist）。 */
object SpectrumScale {
    const val NYQUIST = SAMPLE_RATE / 2f

    /** 频率在对数横轴上的位置 0..1。 */
    fun fraction(freqHz: Float): Float =
        (ln(freqHz.coerceIn(MIN_FREQ, NYQUIST) / MIN_FREQ) / ln(NYQUIST / MIN_FREQ))

    fun frequencyAt(fraction: Float): Float = MIN_FREQ * (NYQUIST / MIN_FREQ).pow(fraction)
}

private val NOTE_NAMES = arrayOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")

fun noteName(midiNote: Float): String {
    val n = midiNote.roundToInt()
    return NOTE_NAMES[n.mod(12)] + (n.floorDiv(12) - 1)
}
