# SignalLab

[![CI](https://github.com/Robinrocker/signallab-android/actions/workflows/ci.yml/badge.svg)](https://github.com/Robinrocker/signallab-android/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/Robinrocker/signallab-android)](https://github.com/Robinrocker/signallab-android/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

> Offline real-time acoustic spectrum analyzer, waterfall spectrogram, pitch/SPL meter & 6-waveform signal generator
>
> 离线实时声学频谱仪、瀑布图、音高/分贝计与 6 波形信号发生器（Rust DSP + Jetpack Compose）

## Screenshot / 真机实拍

<p align="center">
  <img src="docs/screenshot.png" alt="SignalLab Screenshot" width="320" />
</p>
## Highlights / 核心特性

- **Real-time FFT & Waterfall**: 4096-point Hann-windowed FFT mapped to 256 logarithmic bins (20 Hz – Nyquist) with zero-GC Rust DSP.
- **Pitch & SPL Meter**: Normalized autocorrelation pitch tracker (note name + cents offset) and RMS/SPL estimator.
- **6-Waveform Signal Generator**: Continuous-phase Sine, Square, Triangle, Sawtooth, White Noise & Pink Noise via AudioTrack.
- **Ultra-light R8 Release**: Only **2.66 MB** (rm64-v8a, bundled with native Rust .so).

## Download / 下载安装

Download the signed, R8-minified `arm64-v8a` APK directly from **[Releases](https://github.com/Robinrocker/signallab-android/releases/latest)** (Android 10+ / API 29+).

## Architecture / 架构说明

- `rust-core/` — Pure Rust computation/DSP/crypto engine compiled to `arm64-v8a` JNI library (`libsignallab_core.so`) with host unit tests (`cargo test`).
- `android-app/` — Native Android Jetpack Compose + Material 3 UI with automatic Demo Mode fallback when the native `.so` is absent.
- `CONTRACT.md` — Shared JNI method signatures and binary/JSON data layout.
- `scripts/` — Cross-compilation helper script for `aarch64-linux-android`.

## Build from Source / 从源码构建

`ash
# 1. Test Rust core
cd rust-core && cargo test

# 2. Cross-compile arm64-v8a .so (requires Android NDK & aarch64-linux-android target)
rustup target add aarch64-linux-android
cargo ndk -t arm64-v8a -o ../android-app/app/src/main/jniLibs build --release

# 3. Build Android APK
cd ../android-app
./gradlew :app:testDebugUnitTest :app:assembleRelease
`

## License

MIT License — see [LICENSE](LICENSE).