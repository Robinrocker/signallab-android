package local.signallab

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlinx.coroutines.flow.conflate
import local.signallab.audio.ToneGenerator
import local.signallab.audio.demoFrames
import local.signallab.audio.microphoneFrames
import local.signallab.dsp.AnalysisFrame
import local.signallab.dsp.DspEngine
import local.signallab.dsp.DspMode
import local.signallab.ui.Waterfall

/** SPL 统计；avg 为能量平均（等效声级）。 */
data class SplStats(
    val min: Float = Float.POSITIVE_INFINITY,
    val max: Float = Float.NEGATIVE_INFINITY,
    val energySum: Double = 0.0,
    val count: Long = 0,
) {
    val avg: Float get() = if (count == 0L) 0f else (10 * log10(energySum / count)).toFloat()

    fun add(db: Float) = SplStats(
        min = min(min, db),
        max = max(max, db),
        energySum = energySum + 10.0.pow(db / 10.0),
        count = count + 1,
    )
}

class SignalLabViewModel(application: Application) : AndroidViewModel(application) {
    val engine = DspEngine()
    val generator = ToneGenerator(application, engine)
    val waterfall = Waterfall()

    var frame by mutableStateOf<AnalysisFrame?>(null)
        private set
    var stats by mutableStateOf(SplStats())
        private set
    var paused by mutableStateOf(false)
    var analysisError by mutableStateOf<String?>(null)
        private set
    var retryKey by mutableIntStateOf(0)
        private set

    var waveform by mutableIntStateOf(generator.waveform)
        private set
    var frequency by mutableFloatStateOf(generator.frequency)
        private set
    var gain by mutableFloatStateOf(generator.gain)
        private set

    fun selectWaveform(value: Int) {
        waveform = value
        generator.waveform = value
    }

    fun changeFrequency(value: Float) {
        frequency = value.coerceIn(20f, 20_000f)
        generator.frequency = frequency
    }

    fun changeGain(value: Float) {
        gain = value.coerceIn(0f, 1f)
        generator.gain = gain
    }

    fun resetStats() {
        stats = SplStats()
    }

    fun retry() {
        analysisError = null
        retryKey++
    }

    /** 挂起直到调用方取消（切后台、暂停、切页）。 */
    suspend fun runAnalysis(mode: DspMode) {
        analysisError = null
        try {
            val source =
                if (mode is DspMode.Mock) demoFrames(engine)
                else microphoneFrames(getApplication(), engine)
            source.conflate().collect {
                frame = it
                stats = stats.add(it.splDb)
                waterfall.push(it.bins)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            analysisError = e.message ?: e.javaClass.simpleName
        }
    }

    override fun onCleared() {
        generator.stop()
    }
}
