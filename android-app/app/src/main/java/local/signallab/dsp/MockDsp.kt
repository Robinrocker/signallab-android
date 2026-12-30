package local.signallab.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Native 库不可用时的纯 Kotlin 替代实现，仅供演示，输出布局与契约一致。 */
object MockDsp {
    fun analyzeFrame(samples: FloatArray, sampleRate: Int): FloatArray {
        val out = FloatArray(HEADER_SIZE + SPECTRUM_BINS) { DB_FLOOR }
        var n = 1
        while (n * 2 <= samples.size) n *= 2

        var energy = 0.0
        for (s in samples) energy += s.toDouble() * s
        val rmsDb = toDb(sqrt(energy / max(1, samples.size)))

        val re = DoubleArray(n)
        val im = DoubleArray(n)
        for (i in 0 until n) re[i] = samples[i] * (0.5 - 0.5 * cos(2 * PI * i / (n - 1)))
        fft(re, im)

        // Hann 窗相干增益 0.5，满幅正弦约为 0 dBFS
        val half = n / 2
        val mag = DoubleArray(half) { sqrt(re[it] * re[it] + im[it] * im[it]) * 4.0 / n }

        var peak = 1
        for (i in 2 until half - 1) if (mag[i] > mag[peak]) peak = i
        var peakHz = 0f
        if (rmsDb > -90f) {
            val a = toDb(mag[peak - 1]).toDouble()
            val b = toDb(mag[peak]).toDouble()
            val c = toDb(mag[peak + 1]).toDouble()
            val d = a - 2 * b + c
            val shift = if (abs(d) > 1e-9) (0.5 * (a - c) / d).coerceIn(-0.5, 0.5) else 0.0
            peakHz = ((peak + shift) * sampleRate / n).toFloat()
        }

        val binHz = sampleRate.toFloat() / n
        for (i in 0 until SPECTRUM_BINS) {
            val lo = SpectrumScale.frequencyAt(i.toFloat() / SPECTRUM_BINS) / binHz
            val hi = SpectrumScale.frequencyAt((i + 1f) / SPECTRUM_BINS) / binHz
            val from = lo.toInt().coerceIn(0, half - 1)
            val to = hi.toInt().coerceIn(from, half - 1)
            var m = 0.0
            for (k in from..to) m = max(m, mag[k])
            out[HEADER_SIZE + i] = toDb(m)
        }

        val pitch = if (rmsDb > -55f) yin(samples, sampleRate) else 0f
        val midi = if (pitch > 0f) 69f + 12f * log2(pitch / 440f) else -1f

        out[0] = rmsDb
        out[1] = (rmsDb + 94f).coerceIn(0f, 120f)
        out[2] = peakHz
        out[3] = pitch
        out[4] = midi
        out[5] = if (pitch > 0f) (midi - midi.roundToInt()) * 100f else 0f
        out[6] = SPECTRUM_BINS.toFloat()
        return out
    }

    private fun toDb(amplitude: Double): Float =
        (20 * log10(max(amplitude, 1e-9))).toFloat().coerceIn(DB_FLOOR, 0f)

    /** 原地基 2 FFT，长度必须为 2 的幂。 */
    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2 * PI / len
            val wr = cos(angle)
            val wi = sin(angle)
            for (start in 0 until n step len) {
                var cr = 1.0
                var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = start + k
                    val b = a + len / 2
                    val tr = re[b] * cr - im[b] * ci
                    val ti = re[b] * ci + im[b] * cr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                    val next = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = next
                }
            }
            len *= 2
        }
    }

    /** 简化 YIN，范围约 50Hz..2kHz。 */
    private fun yin(x: FloatArray, sampleRate: Int): Float {
        val maxTau = min(sampleRate / 50, x.size / 2)
        val minTau = max(2, sampleRate / 2000)
        if (maxTau <= minTau) return 0f
        val window = min(x.size - maxTau, 2048)
        val d = DoubleArray(maxTau)
        var sum = 0.0
        for (tau in 1 until maxTau) {
            var acc = 0.0
            for (i in 0 until window) {
                val diff = (x[i] - x[i + tau]).toDouble()
                acc += diff * diff
            }
            sum += acc
            d[tau] = if (sum > 0) acc * tau / sum else 1.0
        }
        var tau = minTau
        while (tau < maxTau - 1) {
            if (d[tau] < 0.15) {
                while (tau < maxTau - 2 && d[tau + 1] < d[tau]) tau++
                val a = d[tau - 1]
                val b = d[tau]
                val c = d[tau + 1]
                val den = a - 2 * b + c
                val shift = if (abs(den) > 1e-12) (0.5 * (a - c) / den).coerceIn(-1.0, 1.0) else 0.0
                return (sampleRate / (tau + shift)).toFloat()
            }
            tau++
        }
        return 0f
    }

    private var b0 = 0.0
    private var b1 = 0.0
    private var b2 = 0.0

    fun generateWave(
        waveform: Int,
        freqHz: Float,
        amplitude: Float,
        sampleRate: Int,
        phaseIn: Double,
        outBuffer: FloatArray,
    ): Double {
        var phase = phaseIn
        val step = freqHz.toDouble() / sampleRate
        for (i in outBuffer.indices) {
            val v = when (waveform) {
                0 -> sin(2 * PI * phase)
                1 -> if (phase < 0.5) 1.0 else -1.0
                2 -> 1.0 - 4.0 * abs(((phase + 0.25) % 1.0) - 0.5)
                3 -> 2.0 * phase - 1.0
                4 -> Random.nextDouble(-1.0, 1.0)
                else -> {
                    val white = Random.nextDouble(-1.0, 1.0)
                    b0 = 0.99765 * b0 + white * 0.0990460
                    b1 = 0.96300 * b1 + white * 0.2965164
                    b2 = 0.57000 * b2 + white * 1.0526913
                    ((b0 + b1 + b2 + white * 0.1848) * 0.2).coerceIn(-1.0, 1.0)
                }
            }
            outBuffer[i] = (v * amplitude).toFloat()
            phase = (phase + step) % 1.0
        }
        return phase
    }
}

/** 演示信号：带谐波、轻微颤音和底噪的循环音符。 */
class DemoSignal {
    private val notes = floatArrayOf(440f, 523.25f, 659.25f, 392f, 261.63f)
    private var sampleIndex = 0L
    private var phase = 0.0

    fun fill(out: FloatArray, offset: Int, count: Int) {
        for (i in offset until offset + count) {
            val t = sampleIndex.toDouble() / SAMPLE_RATE
            val note = notes[((t / 2.5).toLong() % notes.size).toInt()]
            val cents = 22.0 * sin(2 * PI * 0.37 * t)
            val freq = note * Math.pow(2.0, cents / 1200.0)
            phase = (phase + freq / SAMPLE_RATE) % 1.0
            val level = 0.18 + 0.12 * sin(2 * PI * 0.21 * t)
            val tone = sin(2 * PI * phase) + 0.35 * sin(4 * PI * phase) + 0.15 * sin(6 * PI * phase)
            out[i] = (level * tone + Random.nextDouble(-0.004, 0.004)).toFloat()
            sampleIndex++
        }
    }
}
