# 01_SignalLab 接口契约（Rust DSP 核心 ↔ Kotlin/Compose 前端）

本项目是「手机软件 Rust 重写实验」第 1 站：**声学/信号随身仪（SignalLab）**，用于合并替代 Spectroid（频谱）、Frequency Generator（信号发生器）、Vocal Pitch Monitor（音高监测）与 Sound Meter（分贝计）。

## 目录分工
- 后端（Codex / Rust）：`rust-core/`（纯 Rust DSP 引擎 + JNI 导出 `libsignallab_core.so`）
- 前端（Claude / Android Compose）：`android-app/`（Jetpack Compose UI + AudioRecord/AudioTrack 采集播放 + JNI 桥接）

## 包名与 JNI 桥接类
- Android 包名：`local.signallab`
- Native 桥接单例：`local.signallab.nativebridge.SignalLabNative`
- 加载库名：`System.loadLibrary("signallab_core")`

## JNI 方法签名（双方严格对齐）

```kotlin
package local.signallab.nativebridge

object SignalLabNative {
    /**
     * 对一帧 PCM float32 音频（范围 -1.0..1.0，长度建议 2048 或 4096）执行：
     * - Hann 窗 + FFT 频谱（输出 N/2 个 dBFS 值，范围约 -120.0..0.0）
     * - 返回打包结果 float[]：
     *   [0] = rmsDb (dBFS, -120..0)
     *   [1] = approxSplDb (估算声压级 dB, 约 0..120, 可按 offset=94.0 映射)
     *   [2] = peakFreqHz (主峰频率 Hz, 静音时 0.0)
     *   [3] = pitchHz (自相关/YIN 基频 Hz, 无明确音高时 0.0)
     *   [4] = midiNote (浮点 MIDI 音高, 如 A4=69.0, 无明确音高时 -1.0)
     *   [5] = centsOffset (相对最近半音的音分偏差 -50..+50)
     *   [6] = binCount (后续频谱 bin 数量 = outputBins)
     *   [7 .. 7+binCount-1] = 对数/线性压缩后的频谱 dBFS（固定输出 256 个 bin，覆盖 20Hz..Nyquist，便于前端直接绘制瀑布图与频谱曲线）
     */
    external fun analyzeFrame(samples: FloatArray, sampleRate: Int): FloatArray

    /**
     * 生成一帧信号发生器 PCM float32 采样。
     * @param waveform 0=Sine, 1=Square, 2=Triangle, 3=Sawtooth, 4=WhiteNoise, 5=PinkNoise
     * @param freqHz 频率 (20.0 .. 20000.0)
     * @param amplitude 增益 (0.0 .. 1.0)
     * @param sampleRate 采样率 (如 48000)
     * @param phaseIn 上一帧结束相位 [0.0, 1.0)
     * @param outBuffer 输出缓冲（原地写入，减少 GC）
     * @return 新的相位 [0.0, 1.0)，用于下一帧无缝衔接
     */
    external fun generateWave(
        waveform: Int,
        freqHz: Float,
        amplitude: Float,
        sampleRate: Int,
        phaseIn: Double,
        outBuffer: FloatArray
    ): Double
}
```

## 约束与验收标准
1. 音频采样率默认 `48000 Hz`，单声道 `PCM_FLOAT`，FFT 帧长 `4096`（支持任意 `>= 256` 长度安全处理，不 panic）。
2. `rust-core` 必须有完整的 `cargo test` 单元测试（覆盖 440Hz/1000Hz 频谱峰值精度、音高识别、分贝计算、6 种波形生成与相位连续性）。
3. `android-app` 必须优雅处理 `UnsatisfiedLinkError`（库未编入时可切换 Mock 演示信号，不崩溃），且声明 `RECORD_AUDIO` 权限并在运行时申请。
4. 宿主机编译目标：`minSdk = 29`，`targetSdk = 35`，`arm64-v8a`，最终安装到Android arm64 真机实测。
