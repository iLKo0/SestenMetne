<div align="center">
<img src="docs/gorsel/simge-512.png" width="112" alt="SestenMetne simgesi">

# SestenMetne

**Android için internetsiz Türkçe sesli yazma.**<br>
Her uygulamada konuşarak yaz; ses ve video dosyalarını metne ve SRT altyazıya çevir.

[İndir](https://github.com/iLKo0/SestenMetne/releases/latest) · [Tanıtım sayfası](https://ilko0.github.io/SestenMetne/) · [Gizlilik](https://ilko0.github.io/SestenMetne/gizlilik.html) · [Hata bildir](https://github.com/iLKo0/SestenMetne/issues)

<img src="docs/gorsel/ekran-1.png" width="23%" alt="Klavyenin üstünde duran SestenMetne simgesi"> <img src="docs/gorsel/ekran-2.png" width="23%" alt="Mesaj alanına sesle yazılmış metin"> <img src="docs/gorsel/ekran-3.png" width="23%" alt="Ses dosyasından çıkarılmış metin"> <img src="docs/gorsel/ekran-4.png" width="23%" alt="Aynı dosyanın SRT altyazısı">
</div>

## Özellikler

- **Her yerde sesli yazma:** Klavyenin üstündeki simgeye dokun ve konuş. Bitti deyince kendi klavyene dönersin.
- **Dosyadan metne:** Ses ya da video dosyasını seç veya başka uygulamadan paylaş.
- **SRT altyazı:** Aynı dosyadan zaman bilgili altyazı çıkar, kaydet ya da paylaş.
- **İnternetsiz:** Uygulamanın internet izni yoktur. Ses telefonda işlenir, kaydedilmez.
- **Reklam ve izleme yok.**

## Kurulum

Android 10 ve üstü, 64 bit ARM işlemcili bir telefon gerekir.

1. [Son sürümden](https://github.com/iLKo0/SestenMetne/releases/latest) APK dosyasını indirip aç.
2. Uygulamayı aç, mikrofon izni ver. Kayıt ve dosya çevirme için bu yeterli.
3. Her uygulamada sesli yazmak için **Baloncuğu kur**'a dokun ve adımları izle.

### Obtainium ile kur ve güncelle

[Obtainium](https://github.com/ImranR98/Obtainium), yeni sürümleri doğrudan GitHub'dan bulup kurmanı sağlar.

1. Obtainium'da **Uygulama Ekle** bölümünü aç.
2. Şu adresi yapıştırıp ekle: `https://github.com/iLKo0/SestenMetne`
3. **Yükle**'ye dokun. Android sorarsa Obtainium'a uygulama yükleme izni ver.

<details>
<summary><b>"Uygulamanın erişimi reddedildi" ya da "Kısıtlı ayar" uyarısı çıkarsa</b></summary>

Android, mağaza dışından kurulan uygulamalara erişilebilirlik iznini ilk seferde vermez. Uyarıyı bir kez gördükten sonra:

1. Telefonun **Ayarlar > Uygulamalar > SestenMetne** sayfasını aç.
2. Sağ üstteki üç noktaya dokun, **Kısıtlı ayarlara izin ver**'i seç.
3. SestenMetne'ye dönüp **Baloncuğu kur** adımını yeniden dene.

Menü adları telefona göre biraz değişebilir.
</details>

<details>
<summary><b>Play Protect kurulumu engellerse</b></summary>

Play Protect, mağaza dışından gelen ve erişilebilirlik izni kullanan uygulamaları engelleyebilir. APK'yı yalnızca bu deponun sürümler sayfasından indir. Dilersen kaynak koddan kendin derleyebilirsin. Kurmak için Play Protect'i kapatırsan kurulumdan sonra yeniden açmayı unutma.
</details>

<details>
<summary><b>1.0.0 sürümünden geçiş</b></summary>

Uygulama kimliği 1.0.1 ile değişti. Önce 1.0.0'ı kaldır, sonra yeni sürümü kurup izinleri yeniden ver.
</details>

## İzinler

| İzin | Neden |
|---|---|
| Mikrofon | Yalnızca kaydı ya da sesli yazmayı başlattığında dinlemek için |
| Erişilebilirlik (isteğe bağlı) | Klavyenin açık olup olmadığını ve yerini görmek, simgeyi göstermek ve dokununca sesli klavyeye geçmek için. Ekrandaki yazılar okunmaz. |

Erişilebilirlik iznini vermeden de sesli klavyeyi kullanabilirsin: **Hakkında > Baloncuksuz sesli klavye**.

## Doğruluk ve hız

tinyasr'ın kendi ölçümüne göre Türkçe kelime hata oranı (düşük olan daha iyi):

| Test kümesi | tinyasr | Google ML Kit | Apple Dikte |
|---|---|---|---|
| FLEURS | **%7,5** | %10,8 | %12,7 |
| Common Voice 17 | **%7,9** | %11,7 | %14,6 |

Kaynak: [tinyasr](https://github.com/dkaraush/tinyasr#models). Bu sayılar modelin kendisine aittir, uygulamada ayrıca ölçülmedi.

Uygulamadaki hız testinde Galaxy S23, sesi kendi süresinden 67 kat; Galaxy Z Flip 3 ise 47 kat hızlı çevirdi. Uzun dosyalarda telefon ısındıkça hız düşebilir.

**Sınırlar:** Yalnızca Türkçe konuşma çevrilir. Gürültülü kayıtlarda ve özel adlarda hata olabilir. Şifre alanlarında sesli yazma kapalıdır.

## Kaynak koddan derleme

Linux'ta ya da Windows'ta Git Bash ile derlenir. Gerekenler:

- JDK 17 veya üstü (`JAVA_HOME` ayarlı)
- Android SDK 36 ve NDK 28.2.13676358
- Rust 1.97.0 ve Android hedefleri: `rustup target add aarch64-linux-android x86_64-linux-android`

```bash
echo 'sdk.dir=C:/Android/Sdk' > local.properties   # kendi SDK yolun
bash derle.sh              # telefon için (arm64-v8a)
bash derle.sh emulator     # x86_64 emülatör için
```

Sonuç: `app/build/outputs/apk/release/app-release.apk`. Play paketi için telefon derlemesinden sonra `./gradlew bundleRelease` çalıştır.

Kendi anahtarınla imzalamak için `imza.properties` dosyasına `dosya`, `ad` ve `sifre` değerlerini yaz; dosya depoya eklenmez. Bu dosya yoksa `derle.sh` deneme anahtarını kullanır.

| Klasör | İçerik |
|---|---|
| `app/` | Arayüz, sesli klavye ve baloncuk (Kotlin) |
| `app/src/main/assets/` | Türkçe model, konuşma algılama ve paragraf modelleri |
| `motor/` | Android ile tinyasr arasındaki köprü ve SRT üretimi (Rust) |
| `motor/tinyasr/` | tinyasr kaynak kodu ([`c2e03f2`](https://github.com/dkaraush/tinyasr/commit/c2e03f2)), değiştirilmedi |
| `docs/` | Tanıtım ve gizlilik sayfaları |
| `fastlane/` | F-Droid mağaza metinleri ve görselleri |

## Lisans

SestenMetne [GPL-3.0-or-later](LICENSE) ile dağıtılır.

- [tinyasr](https://github.com/dkaraush/tinyasr) ve modelleri: Apache-2.0. Modeller ağırlıklı olarak [YODAS v3](https://huggingface.co/datasets/espnet/yodas3) (CC BY 3.0) ile eğitilmiştir.
- [Silero VAD](https://github.com/snakers4/silero-vad): MIT
- Hız testindeki örnek ses: [FLEURS](https://huggingface.co/datasets/google/fleurs), CC BY 4.0
- Tüm bileşenler ve lisans metinleri: [lisanslar.txt](app/src/main/assets/lisanslar.txt)

---

**English:** SestenMetne is a free, offline Turkish voice typing app for Android. It dictates into any app and turns audio and video files into text or SRT subtitles. It has no internet permission; speech is processed on the device with [tinyasr](https://github.com/dkaraush/tinyasr).
