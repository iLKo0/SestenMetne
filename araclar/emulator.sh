#!/bin/bash
# Açık emülatöre x86_64 APK'yı kurar, açar ve çökmediğini denetler; varsa cihaz testlerini çalıştırır.
# Önce: motor/derle.sh x86_64 ve ./gradlew -Pabi=x86_64 -PdenemeImzasi assembleRelease
set -e
cd "$(dirname "$0")/.."
P=io.github.ilko0.sestenmetne; C=emulator-cikti; mkdir -p $C
hata(){ echo "::error::$1"; cat $C/cokme.txt; exit 1; }

adb install -r app/build/outputs/apk/release/app-release.apk
adb logcat -b all -c || true
adb shell am start -W -n $P/tr.sestenmetne.AnaEkran | tee $C/acilis.txt
once="$(adb shell pidof $P || true)"
sleep 30   # ilk açılışta model yüklenir ve hız ölçülür
sonra="$(adb shell pidof $P || true)"
adb exec-out screencap -p > $C/ekran.png
adb logcat -d > $C/gunluk.txt
adb logcat -b crash -d > $C/cokme.txt
adb shell dumpsys activity activities > $C/etkinlik.txt

grep -q '^Status: ok' $C/acilis.txt || hata "Uygulama açılmadı"
[ -n "$once" ] && [ "$once" = "$sonra" ] || hata "Süreç kapandı ya da yeniden başladı ($once -> $sonra)"
! grep -qF "$P" $C/cokme.txt || hata "Günlükte çökme var"
! grep -qE "ANR in $P|E SestenMetne" $C/gunluk.txt || { grep -E -A20 "ANR in $P|E SestenMetne" $C/gunluk.txt; hata "Günlükte hata var"; }
grep -E 'topResumedActivity' $C/etkinlik.txt | grep -qF "$P/" || hata "Uygulama ekranda değil"
echo "Uygulama açık (süreç $sonra)"

if [ -d app/src/androidTest ]; then ./gradlew -Pabi=x86_64 connectedDebugAndroidTest; fi
