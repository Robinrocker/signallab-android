package local.signallab.dsp

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import local.signallab.nativebridge.SignalLabNative

sealed interface DspMode {
    data object Native : DspMode
    data class Mock(val reason: String) : DspMode
}

/** 优先走 Native；库缺失或符号缺失时永久降级到 MockDsp。 */
class DspEngine {
    private val _mode = MutableStateFlow<DspMode>(
        SignalLabNative.loadError?.let { DspMode.Mock(it) } ?: DspMode.Native,
    )
    val mode: StateFlow<DspMode> = _mode.asStateFlow()

    fun analyzeFrame(samples: FloatArray, sampleRate: Int): FloatArray {
        if (_mode.value == DspMode.Native) {
            try {
                return SignalLabNative.analyzeFrame(samples, sampleRate)
            } catch (e: UnsatisfiedLinkError) {
                _mode.value = DspMode.Mock(e.message ?: "缺少 analyzeFrame 符号")
            }
        }
        return MockDsp.analyzeFrame(samples, sampleRate)
    }

    fun generateWave(
        waveform: Int,
        freqHz: Float,
        amplitude: Float,
        sampleRate: Int,
        phaseIn: Double,
        outBuffer: FloatArray,
    ): Double {
        if (_mode.value == DspMode.Native) {
            try {
                return SignalLabNative.generateWave(waveform, freqHz, amplitude, sampleRate, phaseIn, outBuffer)
            } catch (e: UnsatisfiedLinkError) {
                _mode.value = DspMode.Mock(e.message ?: "缺少 generateWave 符号")
            }
        }
        return MockDsp.generateWave(waveform, freqHz, amplitude, sampleRate, phaseIn, outBuffer)
    }
}
