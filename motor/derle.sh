#!/bin/bash
# Motoru derleyip app/src/main/jniLibs altına koyar. Linux ve Windows (Git Bash).
# Kullanım: ANDROID_NDK_HOME=... bash motor/derle.sh arm64-v8a [x86_64]
set -e
cd "$(dirname "$0")"
case "$(uname -s)" in Linux) K=linux-x86_64 U= ;; MINGW*|MSYS*) K=windows-x86_64 U=.cmd ;; *) echo "Desteklenmeyen sistem: $(uname -s)"; exit 1 ;; esac
B="${ANDROID_NDK_HOME:?NDK klasörünü ANDROID_NDK_HOME ile bildir}/toolchains/llvm/prebuilt/$K/bin"
# Bilgisayara özgü yollar çıktıya girmesin: aynı kod her Linux'ta aynı dosyayı versin.
C="${CARGO_HOME:-$HOME/.cargo}"; P="$PWD"
if [ -n "$U" ]; then C="$(cygpath -w "$C")"; P="$(cygpath -w "$P")"; fi
export CARGO_ENCODED_RUSTFLAGS="--remap-path-prefix=$C=/cargo"$'\x1f'"--remap-path-prefix=$P=/motor"
for abi in "$@"; do
  case "$abi" in arm64-v8a) h=aarch64 ;; x86_64) h=x86_64 ;; *) echo "Bilinmeyen: $abi"; exit 1 ;; esac
  export "CARGO_TARGET_${h^^}_LINUX_ANDROID_LINKER=$B/$h-linux-android29-clang$U"
  cargo build --release --locked --target $h-linux-android
  mkdir -p ../app/src/main/jniLibs/$abi
  cp target/$h-linux-android/release/libsesmotoru.so ../app/src/main/jniLibs/$abi/
done
