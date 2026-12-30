#!/bin/bash
# Motoru ve APK'yı derler (Linux ya da Windows'ta Git Bash). Gerekenler README.md'de.
# Kullanım: bash derle.sh            telefon için
#           bash derle.sh emulator   x86_64 emülatör için
set -e
cd "$(dirname "$0")"
# SDK yolu: ANDROID_HOME ya da local.properties içindeki sdk.dir
export ANDROID_HOME="${ANDROID_HOME:-$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null | tr -d '\r' | sed 's/\\\\/\//g; s/\\:/:/g')}"
[ -d "$ANDROID_HOME" ] || { echo "Android SDK bulunamadı. ANDROID_HOME'u ayarla ya da local.properties dosyasına sdk.dir=... yaz."; exit 1; }
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
[ -d "$ANDROID_NDK_HOME" ] || { echo "NDK 28.2.13676358 bulunamadı: $ANDROID_NDK_HOME"; exit 1; }
if [ "$1" = emulator ]; then abi=x86_64; else abi=arm64-v8a; fi
bash motor/derle.sh $abi
# imza.properties yoksa kurulabilsin diye deneme anahtarıyla imzalanır.
./gradlew -q --parallel --build-cache -Pabi=$abi -PdenemeImzasi assembleRelease lintRelease
ls -l app/build/outputs/apk/release/*.apk
