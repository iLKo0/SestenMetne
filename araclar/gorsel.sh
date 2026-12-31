#!/bin/bash
# Sayfaların ve mağazanın ekran görüntüleri.
#   bash araclar/gorsel.sh ses                paketler/ klasörüne İngilizce paketi ve iki örnek sesi koyar
#   bash araclar/gorsel.sh cek                açık emülatörde (API 36) ham görüntüleri alır; araclar/emulator.sh çağırır
#   bash araclar/gorsel.sh cercevele <ham>    ImageMagick ile docs/gorsel ve fastlane görüntülerini üretir
# Ham görüntüler GitHub Actions'ta, iletisinde [tanıtım] geçen bir commit ile alınır (emulator-36 çıktısı, tanitim/).
set -e
cd "$(dirname "$0")/.."
P=io.github.ilko0.sestenmetne

ses(){
  mkdir -p paketler
  A="$(grep -o 'https://raw[^$"]*' app/src/main/java/tr/sestenmetne/Paketler.kt)"
  curl -fsSL --retry 3 -o paketler/en-ru-uk.tzf.gz "${A}en-ru-uk.tzf.gz"
  # Dörder cümle: FLEURS (Google, CC BY 4.0), sabit sürüm. Arşivlerin yalnızca başı iner.
  local t; t="$(mktemp -d)"
  al(){ local d=$1; shift; mkdir "$t/$d"; curl -fsSL --retry 3 "https://huggingface.co/datasets/google/fleurs/resolve/70bb2e84b976b7e960aa89f1c648e09c59f894dd/data/$d/audio/dev.tar.gz" \
    | tar -xz -C "$t/$d" --strip-components=1 --occurrence=1 "${@/#/dev/}" || true; }
  al en_us 10567709020684252271.wav 10010138729160973689.wav 10280794863324544626.wav 10846227846460802233.wav
  al tr_tr 112399268582570626.wav 10144333365962086877.wav 11965110121746871066.wav 11992941577356089478.wav
  (cd "$t" && sha256sum -c) <<'S'
952145e2808bf8ea6354ec0ea656652a0eeff61438a466fa4f0f3568f89c23a3  en_us/10567709020684252271.wav
048169439c0328b758349af74aeb54a82a7a476e309709eb791dced06db25d48  en_us/10010138729160973689.wav
d03181782ddc8d02a19653dd605fe416db520db60325888e908974df034bd3f5  en_us/10280794863324544626.wav
cd18277b92bd22d1c2827f6bee287a636cc227365fd9bc1d7e3ef5b81afe6ad3  en_us/10846227846460802233.wav
695a89a7d7c3f9aabc5501e22293be741143066b0a6e4fb10de8f20b9e33f7c3  tr_tr/112399268582570626.wav
0d8a1b9c0e8bd03491f97b00df438af64c10930ece0758016bba4208800bb447  tr_tr/10144333365962086877.wav
36fb69a5d371f0c71eb71f652ba5fc0b84f8d9b7e59b2b655867f034181d82df  tr_tr/11965110121746871066.wav
e4b053910cc1ecf514207d9ab571c0752cf2e224f07be6e8b0c7180ce52fc5db  tr_tr/11992941577356089478.wav
S
  # 32 bit kayan noktalı mono 16 kHz dosyaları, aralarına 0,7 sn sessizlik koyup 16 bit tek dosya yapar.
  python3 -I - "$t" <<'PY'
import array, struct, sys, wave
from pathlib import Path
SIRA = {"en": "10567709020684252271 10010138729160973689 10280794863324544626 10846227846460802233",
        "tr": "112399268582570626 10144333365962086877 11965110121746871066 11992941577356089478"}
for dil, adlar in SIRA.items():
    ham = array.array("h")
    for ad in adlar.split():
        b = (Path(sys.argv[1]) / {"en": "en_us", "tr": "tr_tr"}[dil] / f"{ad}.wav").read_bytes()
        i = 12
        while i < len(b):
            tur, n = b[i:i + 4], struct.unpack("<I", b[i + 4:i + 8])[0]
            if tur == b"fmt ": assert struct.unpack("<HHI", b[i + 8:i + 16]) == (3, 1, 16000)
            if tur == b"data":
                f = array.array("f"); f.frombytes(b[i + 8:i + 8 + n // 4 * 4])
                tepe = max(map(abs, f))
                ham.extend(int(x / tepe * 20000) for x in f); ham.extend([0] * 11200)
            i += 8 + n + n % 2
    with wave.open(f"paketler/tanitim-{dil}.wav", "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000); w.writeframes(ham.tobytes())
PY
  rm -r "$t"; ls -l paketler
}

cek(){
  local C=emulator-cikti; mkdir -p $C
  adb shell am instrument -w --no-hidden-api-checks -e tanitim evet -e class tr.sestenmetne.EkranTest#z_tanitim $P.test/androidx.test.runner.AndroidJUnitRunner | tee $C/tanitim.txt
  adb logcat -d -v raw -s EkranTest:I
  rm -rf $C/tanitim; adb pull /sdcard/Android/data/$P/files/ekranlar $C/tanitim
  # Sonraki testler hiç kullanılmamış uygulamayla başlasın.
  adb shell pm clear $P; adb shell settings delete secure spell_checker_enabled
  grep -qF 'OK (1 test)' $C/tanitim.txt
}

case "$1" in ses|cek|cercevele) "$@" ;; *) sed -n 2,6p "$0"; exit 1 ;; esac
