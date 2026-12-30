# SignalLab Android 前端

接口契约见 `../CONTRACT.md`。

## 构建

需要 JDK 17、Android SDK 35。仓库未附带 `gradlew` 与 `gradle-wrapper.jar`，首次构建前在本目录执行一次
`gradle wrapper --gradle-version 8.9`（或用 Android Studio 直接打开）。

```
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Native 库

将 Rust 产物放到 `app/src/main/jniLibs/arm64-v8a/libsignallab_core.so`。
缺库或缺符号时应用进入「演示模式」：频谱/音高为 Kotlin 合成的模拟信号（不使用麦克风），
信号发生器改用 Kotlin 波形实现，顶部徽章显示当前状态。

## 联调注意

- 频谱 256 个 bin 按**对数频率**解释：第 i 个 bin 中心 = `20 * (Nyquist/20)^((i+0.5)/256)`。
  契约原文为「对数/线性压缩」，若 Rust 端实现不同，只需改 `dsp/AnalysisFrame.kt` 中的 `SpectrumScale`。
- 发生器以 `amplitude = 1.0` 调用 `generateWave`，增益与淡入淡出在 Kotlin 端施加。
- SPL 为未校准估算值。
