#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
ndk="${ANDROID_NDK_HOME:-$HOME/.cache/vt-android-tools/android-ndk-r28c}"
if [[ ! -d "$ndk" ]]; then ndk="$(ls -d "$sdk"/ndk/* | sort -V | tail -1)"; fi
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
export ANDROID_NDK_HOME="$ndk"
export CC_aarch64_linux_android="$bin/aarch64-linux-android26-clang"
export CXX_aarch64_linux_android="$bin/aarch64-linux-android26-clang++"
export AR_aarch64_linux_android="$bin/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"
if [[ -d "$HOME/.cache/vt-android-tools/rustup" ]]; then
    export RUSTUP_HOME="$HOME/.cache/vt-android-tools/rustup"
    export PATH="$HOME/.cache/vt-android-tools/cargo/bin:$PATH"
fi
cargo build --locked --release --target aarch64-linux-android
out=app/src/main/jniLibs/arm64-v8a
mkdir -p "$out"
"$bin/llvm-strip" -o "$out/libvocabulary_trainer.so" target/aarch64-linux-android/release/libvocabulary_trainer.so
cp "$bin/../sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" "$out/"
