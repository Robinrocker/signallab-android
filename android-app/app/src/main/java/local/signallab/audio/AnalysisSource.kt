package local.signallab.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import local.signallab.dsp.AnalysisFrame
import local.signallab.dsp.DemoSignal
import local.signallab.dsp.DspEngine
import local.signallab.dsp.FRAME_SIZE
import local.signallab.dsp.SAMPLE_RATE

/** 50% 重叠：每读入半帧就分析最近的 4096 点，约 23 帧/秒。 */
private const val HOP = FRAME_SIZE / 2

/** 冷流；取消收集即释放 AudioRecord。调用前必须已授予 RECORD_AUDIO。 */
@SuppressLint("MissingPermission")
fun microphoneFrames(context: Context, engine: DspEngine): Flow<AnalysisFrame> = flow {
    val minBytes = AudioRecord.getMinBufferSize(
        SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_FLOAT,
    )
    check(minBytes > 0) { "设备不支持 48kHz float 单声道录音" }

    // UNPROCESSED / VOICE_RECOGNITION 尽量绕开 AGC 与降噪，读数更接近原始声压
    val audioManager = context.getSystemService(AudioManager::class.java)
    val unprocessed = audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
    val record = AudioRecord.Builder()
        .setAudioSource(
            if (unprocessed) MediaRecorder.AudioSource.UNPROCESSED
            else MediaRecorder.AudioSource.VOICE_RECOGNITION,
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .build(),
        )
        .setBufferSizeInBytes(maxOf(minBytes, FRAME_SIZE * Float.SIZE_BYTES * 2))
        .build()

    try {
        check(record.state == AudioRecord.STATE_INITIALIZED) { "麦克风初始化失败" }
        record.startRecording()
        check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "麦克风被占用，无法开始录音" }

        val window = FloatArray(FRAME_SIZE)
        var filled = 0
        while (currentCoroutineContext().isActive) {
            window.copyInto(window, 0, HOP, FRAME_SIZE)
            var got = 0
            while (got < HOP) {
                val n = record.read(window, FRAME_SIZE - HOP + got, HOP - got, AudioRecord.READ_BLOCKING)
                check(n > 0) { "录音读取失败（$n）" }
                got += n
            }
            filled = minOf(FRAME_SIZE, filled + HOP)
            if (filled == FRAME_SIZE) {
                emit(AnalysisFrame.parse(engine.analyzeFrame(window, SAMPLE_RATE)))
            }
        }
    } finally {
        record.release()
    }
}.flowOn(Dispatchers.IO)

/** 演示模式数据源，不访问麦克风。 */
fun demoFrames(engine: DspEngine): Flow<AnalysisFrame> = flow {
    val signal = DemoSignal()
    val window = FloatArray(FRAME_SIZE)
    signal.fill(window, 0, FRAME_SIZE)
    while (currentCoroutineContext().isActive) {
        emit(AnalysisFrame.parse(engine.analyzeFrame(window, SAMPLE_RATE)))
        delay(HOP * 1000L / SAMPLE_RATE)
        window.copyInto(window, 0, HOP, FRAME_SIZE)
        signal.fill(window, FRAME_SIZE - HOP, HOP)
    }
}.flowOn(Dispatchers.Default)
