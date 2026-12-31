#!/bin/bash
# Açık emülatörde önce cihaz testlerini çalıştırır (gerçek dil paketlerini kurarlar), sonra x86_64 yayın APK'sını
# üstüne kurup açar: güncellemeden sonra dil kurulu kalmalı, motor hazır olmalı, uygulama çökmemeli.
# Önce: motor/derle.sh x86_64
#       ./gradlew -Pabi=x86_64 -PdenemeImzasi assembleRelease assembleDebug assembleDebugAndroidTest
#       bash araclar/emulator.sh indir   (paketler/ klasörüne tr-az, zh ve Çince ses)
set -e
cd "$(dirname "$0")/.."
if [ "$1" = indir ]; then
  A="$(grep -o 'https://raw[^$"]*' app/src/main/java/tr/sestenmetne/Paketler.kt)"
  mkdir -p paketler
  for p in tr-az zh; do curl -fsSL --retry 3 -o paketler/$p.tzf.gz "$A$p.tzf.gz"; done
  # Gerçek Çince konuşma: FLEURS (Google, CC BY 4.0), sabit sürüm. Arşivin yalnızca başı iner.
  F=dev/10149760684641961155.wav
  curl -fsSL --retry 3 https://huggingface.co/datasets/google/fleurs/resolve/70bb2e84b976b7e960aa89f1c648e09c59f894dd/data/cmn_hans_cn/audio/dev.tar.gz \
    | tar -xzO --occurrence=1 $F > paketler/cince.wav || true
  echo "577a635c2261680c61dda5fecbc4f83bff6f37f453665b8d9d1a68f210f57c0a  paketler/cince.wav" | sha256sum -c
  ls -l paketler; exit
fi
P=io.github.ilko0.sestenmetne; C=emulator-cikti; mkdir -p $C
# Şu anki süreç motoru hazırladı mı? Günlük silinemeyebildiği için eski süreçlerin satırları sayılmaz.
hazirMi(){ local p; p="$(adb shell pidof $P)" && adb logcat -d --pid="$p" -s SestenMetne:I | grep 'motor hazır: tr'; }
hazirBekle(){ for _ in $(seq 90); do hazirMi && return 0; sleep 1; done; return 1; }
hata(){ echo "::error::$1"; [ ! -f $C/cokme.txt ] || cat $C/cokme.txt; exit 1; }

# Emülatörün kendi uygulamalarının "yanıt vermiyor" pencereleri ekranı örtmesin; bizimki günlükten denetlenir.
adb shell settings put global hide_error_dialogs 1
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb push paketler /data/local/tmp/
adb shell chmod -R a+rX /data/local/tmp/paketler
if [ -n "$TANITIM" ]; then bash araclar/gorsel.sh cek || hata "Tanıtım görüntüleri alınamadı"; fi
adb logcat -b all -c || true
# Önce ekranlar (dilsiz telefondan başlar, ardını temizler), sonra motor (dilleri kurulu bırakır).
for t in EkranTest MotorTest; do
  adb shell am instrument -w --no-hidden-api-checks -e class tr.sestenmetne.$t $P.test/androidx.test.runner.AndroidJUnitRunner | tee $C/$t.txt
done
adb logcat -d > $C/test-gunluk.txt
adb logcat -d -v raw -s MotorTest:I EkranTest:I
adb logcat -b crash -d > $C/cokme.txt
adb pull /sdcard/Android/data/$P/files/ekranlar $C/ || true
# am instrument, test kalsa da 0 döndürür.
for t in EkranTest MotorTest; do grep -qE '^OK \([1-9][0-9]* tests?\)' $C/$t.txt || hata "Cihaz testleri geçmedi: $t"; done

adb install -r app/build/outputs/apk/release/app-release.apk
adb logcat -b all -c || true
adb shell am start -W -n $P/tr.sestenmetne.AnaEkran | tee $C/acilis.txt
once="$(adb shell pidof $P || true)"
# Model yüklenene dek bekle.
hazirBekle || hazir=yok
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
grep -E 'topResumedActivity|mResumedActivity' $C/etkinlik.txt | grep -qF "$P/" || hata "Uygulama ekranda değil"
[ -z "$hazir" ] || hata "Motor 90 saniyede hazır olmadı"
echo "Uygulama açık, motor hazır (süreç $sonra)"

# --- İlk kurulum, tarayıcıdayken ölen süreç ve gerçek dosya seçici (telefon EkranTest'ten beri Türkçe) ---
E=$C/ekranlar; mkdir -p $E
cek(){ adb exec-out screencap -p > $E/$1.png; }
# Yazısı, açıklaması ya da sınıfı verilen kalıba (düzenli ifade) uyan ilk görünümün ortasını yazar; [2] deneme sayısı.
yer(){
  for _ in $(seq ${2:-20}); do
    adb shell uiautomator dump /sdcard/pencere.xml >/dev/null 2>&1 && adb exec-out cat /sdcard/pencere.xml > $C/pencere.xml && python3 -I - "$C/pencere.xml" "$1" <<'PY' && return 0
import re, sys
import xml.etree.ElementTree as E
for n in E.parse(sys.argv[1]).iter("node"):
    if any(re.fullmatch(sys.argv[2], re.sub("[\u2068\u2069]", "", n.get(k, ""))) for k in ("text", "content-desc", "class")):
        a, b, c, d = map(int, re.findall(r"-?\d+", n.get("bounds")))
        print((a + c) // 2, (b + d) // 2); sys.exit(0)
sys.exit(1)
PY
    sleep 1
  done; return 1
}
dokun(){ local y; y="$(yer "$1" $2)" || { cek hata; hata "Ekranda yok: $1"; }; adb shell input tap $y; }
# -W yok: Android 10'da, öldürülmüş uygulama geri açılırken hiç dönmedi.
ac(){ adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $P/tr.sestenmetne.AnaEkran >/dev/null; }

adb push paketler/tr-az.tzf.gz /sdcard/Download/ >/dev/null
adb shell pm clear $P
adb logcat -b all -c || true
ac; dokun "Dil ara"; adb shell input text turkce; dokun "Türkçe"
dokun "İndir"; sleep 5; cek 50-tarayici
adb shell input keyevent HOME; sleep 2
adb shell am kill $P; sleep 1
[ -z "$(adb shell pidof $P || true)" ] || hata "Süreç arka planda öldürülemedi"
ac; dokun "Dosyayı seç"; sleep 3; cek 51-secici
if ! yer tr-az.tzf.gz 4 >/dev/null; then dokun "Kök.* göster|Show roots"; sleep 1; dokun "İndirilenler|İndirme.*|Downloads"; sleep 1; fi
cek 52-secici-indirilenler
dokun tr-az.tzf.gz
yer "Türkçe hazır" 60 >/dev/null || { cek hata; hata "Seçilen dosya kurulmadı"; }
cek 53-kuruldu
dokun "Devam"
hazirBekle || hata "Kurulumdan sonra motor hazır olmadı"
sleep 1; cek 54-ana-ekran
adb logcat -b crash -d > $C/cokme2.txt; ! grep -qF "$P" $C/cokme2.txt || { cat $C/cokme2.txt; hata "Günlükte çökme var"; }
echo "İlk kurulum tamam"

# --- Klavye, dili Türkçe olan eski alt türüyle seçiliyken güncelleme (eski.apk varsa) ---
[ -f eski.apk ] || exit 0
K=$P/tr.sestenmetne.SesKlavyesi
adb shell pm grant $P android.permission.RECORD_AUDIO
adb install -r -d eski.apk; sleep 2 # sürüm kodu daha küçük
adb shell ime enable $K; adb shell ime set $K
eski="$(adb shell ime list -a | tr -d '\r' | awk -v p="mId=$K" 'index($0, p) {v=1} v' | grep -om1 'mSubtypeHashCode=[-0-9]*' | cut -d= -f2 || true)"
[ -n "$eski" ] || eski="$(adb shell dumpsys input_method | tr -d '\r' | grep -A60 "mId=$K" | grep -om1 'mSubtypeHashCode=[-0-9]*' | cut -d= -f2 || true)"
echo "Eski alt tür: ${eski:-okunamadı}"
# Kullanıcı eski alt türü ayarlardan elle seçmiş gibi.
if [ -n "$eski" ]; then
  adb shell settings put secure enabled_input_methods "'$(adb shell settings get secure enabled_input_methods | tr -d '\r' | sed "s|$K[;0-9-]*|$K;$eski|")'"
  adb shell settings put secure selected_input_method_subtype "$eski"
fi
adb shell settings get secure enabled_input_methods
adb install -r app/build/outputs/apk/release/app-release.apk; sleep 3
adb logcat -b all -c || true
adb shell ime list -s | tr -d '\r' | grep -qxF "$K" || hata "Güncellemeden sonra klavye etkin değil"
adb shell settings get secure default_input_method | tr -d '\r' | grep -qxF "$K" || hata "Güncellemeden sonra klavye seçili değil"
adb shell dumpsys input_method > $C/klavye.txt; grep -A40 "mId=$K" $C/klavye.txt | grep -i subtype | head -5 || true
adb shell am start -n $P.test/tr.sestenmetne.AlanEkrani >/dev/null; sleep 3
dokun android.widget.EditText
hazirBekle || { cek hata; hata "Güncellenen klavye dinlemeye başlamadı"; }
sleep 1; cek 90-klavye-guncelleme
adb logcat -b crash -d > $C/cokme3.txt; ! grep -qF "$P" $C/cokme3.txt || { cat $C/cokme3.txt; hata "Günlükte çökme var"; }
echo "Klavye güncellemeden sonra çalışıyor"
