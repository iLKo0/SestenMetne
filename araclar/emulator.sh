#!/bin/bash
# Açık emülatörde önce cihaz testlerini çalıştırır (gerçek dil paketlerini kurarlar), sonra x86_64 yayın APK'sını
# üstüne kurup açar: güncellemeden sonra dil kurulu kalmalı, motor hazır olmalı, uygulama çökmemeli.
# Önce: motor/derle.sh x86_64
#       ./gradlew -Pabi=x86_64 -PdenemeImzasi assembleRelease assembleDebug assembleDebugAndroidTest
#       bash araclar/emulator.sh indir   (paketler/ klasörüne tr-az ve zh)
set -e
cd "$(dirname "$0")/.."
if [ "$1" = indir ]; then
  A="$(grep -o 'https://raw[^$"]*' app/src/main/java/tr/sestenmetne/Paketler.kt)"
  mkdir -p paketler
  for p in tr-az zh; do curl -fsSL --retry 3 -o paketler/$p.tzf.gz "$A$p.tzf.gz"; done
  ls -l paketler; exit
fi
P=io.github.ilko0.sestenmetne; C=emulator-cikti; mkdir -p $C
hata(){ echo "::error::$1"; [ ! -f $C/cokme.txt ] || cat $C/cokme.txt; exit 1; }

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb push paketler /data/local/tmp/
adb shell chmod -R a+rX /data/local/tmp/paketler
adb logcat -b all -c || true
adb shell am instrument -w $P.test/androidx.test.runner.AndroidJUnitRunner | tee $C/test.txt
adb logcat -d > $C/test-gunluk.txt
adb logcat -d -v raw -s MotorTest:I
adb logcat -b crash -d > $C/cokme.txt
# am instrument, test kalsa da 0 döndürür.
grep -qE '^OK \([1-9][0-9]* tests?\)' $C/test.txt || hata "Cihaz testleri geçmedi"

adb install -r app/build/outputs/apk/release/app-release.apk
adb logcat -b all -c || true
adb shell am start -W -n $P/tr.sestenmetne.AnaEkran | tee $C/acilis.txt
once="$(adb shell pidof $P || true)"
# Model yüklenene dek bekle.
for _ in $(seq 90); do adb logcat -d -s SestenMetne:I | grep -q 'motor hazır: tr' && break; sleep 1; done
adb logcat -d -s SestenMetne:I | grep 'motor hazır' || hazir=yok
sleep 2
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
[ -z "$hazir" ] || hata "Motor 90 saniyede hazır olmadı"
echo "Uygulama açık, motor hazır (süreç $sonra)"
