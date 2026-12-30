package local.signallab.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.core.content.ContextCompat
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import local.signallab.dsp.DspEngine
import local.signallab.dsp.SAMPLE_RATE

private const val CHUNK = 512

/** 每采样的增益平滑系数，淡入淡出约几十毫秒，避免爆音。 */
private const val RAMP = 0.004f

/** AudioTrack 流式发声。start/stop 只在主线程调用。 */
class ToneGenerator(private val context: Context, private val engine: DspEngine) {
    @Volatile var waveform = 0
    @Volatile var frequency = 440f
    @Volatile var gain = 0.2f

    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private class Session {
        @Volatile var running = true
    }

    private var session: Session? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(AudioManager::class.java)

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ change -> if (change < 0) stop() }, mainHandler)
        .build()

    /** 耳机拔出时立即静音，避免测试音从扬声器外放。 */
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = stop()
    }

    fun start() {
        if (session != null) return
        if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            _error.value = "无法获得音频焦点"
            return
        }
        ContextCompat.registerReceiver(
            context,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        _error.value = null
        val s = Session()
        session = s
        _playing.value = true
        thread(name = "tone-generator") { render(s) }
    }

    fun stop() {
        val s = session ?: return
        s.running = false
        session = null
        _playing.value = false
        context.unregisterReceiver(noisyReceiver)
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    private fun render(s: Session) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        var track: AudioTrack? = null
        try {
            val minBytes = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_FLOAT,
            )
            check(minBytes > 0) { "设备不支持 48kHz float 播放" }
            val t = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setBufferSizeInBytes(maxOf(minBytes, CHUNK * Float.SIZE_BYTES * 2))
                .build()
            track = t
            t.play()

            val buffer = FloatArray(CHUNK)
            var phase = 0.0
            var level = 0f
            while (s.running || level > 1e-4f) {
                phase = engine.generateWave(waveform, frequency, 1f, SAMPLE_RATE, phase, buffer)
                val target = if (s.running) gain.coerceIn(0f, 1f) else 0f
                for (i in buffer.indices) {
                    level += (target - level) * RAMP
                    buffer[i] = (buffer[i] * level).coerceIn(-1f, 1f)
                }
                val written = t.write(buffer, 0, buffer.size, AudioTrack.WRITE_BLOCKING)
                check(written >= 0) { "音频写入失败（$written）" }
            }
            t.stop()
        } catch (e: RuntimeException) {
            mainHandler.post {
                if (session === s) {
                    stop()
                    _error.value = e.message ?: "播放失败"
                }
            }
        } finally {
            track?.release()
        }
    }
}
