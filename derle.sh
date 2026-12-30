#!/bin/bash
# Motoru ve APK'yı derler (Windows, Git Bash). Gerekenler README.md'de.
set -e
cd "$(dirname "$0")"
# SDK yolu: ANDROID_HOME ya da local.properties içindeki sdk.dir
SDK="${ANDROID_HOME:-$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null | tr -d '\r' | sed 's/\\\\/\//g; s/\\:/:/g')}"
[ -d "$SDK" ] || { echo "Android SDK bulunamadı. ANDROID_HOME'u ayarla ya da local.properties dosyasına sdk.dir=... yaz."; exit 1; }
NDK="$SDK/ndk/28.2.13676358/toolchains/llvm/prebuilt/windows-x86_64/bin"
[ -d "$NDK" ] || { echo "NDK 28.2.13676358 bulunamadı: $NDK"; exit 1; }
for h in "aarch64 arm64-v8a" "x86_64 x86_64"; do
  set -- $h; T=$(echo $1 | tr a-z A-Z)
  export "CARGO_TARGET_${T}_LINUX_ANDROID_LINKER=$NDK/$1-linux-android29-clang.cmd"
  cargo build --release --manifest-path motor/Cargo.toml --target $1-linux-android
  mkdir -p app/src/main/jniLibs/$2; cp motor/target/$1-linux-android/release/libsesmotoru.so app/src/main/jniLibs/$2/
done
./gradlew -q --parallel --build-cache assembleRelease lintRelease
ls -l app/build/outputs/apk/release/*.apk
