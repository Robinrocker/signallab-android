package local.signallab.nativebridge

/** JNI 桥接。签名与 CONTRACT.md 严格一致，修改前需同步 Rust 端。 */
object SignalLabNative {
    /** 库加载失败的原因；成功时为 null。加载异常在此吞掉，避免类初始化失败。 */
    val loadError: String? = try {
        System.loadLibrary("signallab_core")
        null
    } catch (e: UnsatisfiedLinkError) {
        e.message ?: "UnsatisfiedLinkError"
    } catch (e: SecurityException) {
        e.message ?: "SecurityException"
    }

    external fun analyzeFrame(samples: FloatArray, sampleRate: Int): FloatArray

    external fun generateWave(
        waveform: Int,
        freqHz: Float,
        amplitude: Float,
        sampleRate: Int,
        phaseIn: Double,
        outBuffer: FloatArray
    ): Double
}
