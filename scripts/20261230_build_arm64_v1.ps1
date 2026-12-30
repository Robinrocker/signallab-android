#requires -Version 7.0
[CmdletBinding()]
param([string]$Ndk = ($env:ANDROID_NDK_HOME ?? $env:ANDROID_NDK_ROOT ?? $env:NDK_HOME))
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath "$PSScriptRoot/../rust-core").Path
$target = 'aarch64-linux-android'
if (!$Ndk) {
    $sdk = $env:ANDROID_HOME ?? $env:ANDROID_SDK_ROOT ?? "$env:LOCALAPPDATA/Android/Sdk"
    $Ndk = Get-ChildItem -LiteralPath "$sdk/ndk" -Directory -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -as [version] } | Sort-Object { [version]$_.Name } -Descending |
        Select-Object -First 1 -ExpandProperty FullName
}
$bin = "$Ndk/toolchains/llvm/prebuilt/windows-x86_64/bin"
$missing = @()
if ($target -notin (rustup target list --installed)) { $missing += "rustup target add $target" }
if (!$Ndk -or !(Test-Path -LiteralPath "$bin/aarch64-linux-android29-clang.cmd")) {
    $missing += 'Provide -Ndk <path> or install with sdkmanager "ndk;28.2.13676358"'
}
if ($missing) { throw ($missing -join [Environment]::NewLine) }

$oldLinker = $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER
$oldHome = $env:CARGO_HOME
try {
    $env:CARGO_HOME = "$root/target/cargo-home"
    $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = "$bin/aarch64-linux-android29-clang.cmd"
    cargo build --manifest-path "$root/Cargo.toml" --target-dir "$root/target" --locked --release --target $target
    if ($LASTEXITCODE) { throw 'Cargo build failed' }
    $so = "$root/target/$target/release/libsignallab_core.so"
    $exports = & "$bin/llvm-nm.exe" -D --defined-only $so
    if ($LASTEXITCODE) { throw 'Cannot inspect library' }
    foreach ($method in 'analyzeFrame','generateWave') {
        if (!($exports -match " Java_local_signallab_nativebridge_SignalLabNative_$method$")) {
            throw "Missing JNI export $method"
        }
    }
    $dist = New-Item -ItemType Directory -Force -Path "$root/dist/arm64-v8a"
    Copy-Item -LiteralPath $so -Destination $dist.FullName
    Get-FileHash -LiteralPath "$dist/libsignallab_core.so"
} finally {
    $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $oldLinker
    $env:CARGO_HOME = $oldHome
}
