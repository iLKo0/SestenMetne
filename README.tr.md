[English](README.md) · **Türkçe**

<div align="center">
<img src="docs/gorsel/simge-512.png" width="112" alt="SestenMetne simgesi">

# SestenMetne

**Android için internetsiz sesli yazma, 73 dilde.**<br>
Her uygulamada konuşarak yaz; ses ve video dosyalarını metne ve SRT altyazıya çevir.

[İndir](https://github.com/iLKo0/SestenMetne/releases/latest) · [Tanıtım sayfası](https://ilko0.github.io/SestenMetne/tr/) · [Gizlilik](https://ilko0.github.io/SestenMetne/tr/gizlilik.html) · [Hata bildir](https://github.com/iLKo0/SestenMetne/issues)

<img src="docs/gorsel/ekran-1-tr.png" width="19%" alt="Klavyenin üstünde duran SestenMetne simgesi"> <img src="docs/gorsel/ekran-2-tr.png" width="19%" alt="Mesaj alanına sesle yazılmış metin"> <img src="docs/gorsel/ekran-3-tr.png" width="19%" alt="Ses dosyasından çıkarılmış metin"> <img src="docs/gorsel/ekran-4-tr.png" width="19%" alt="Aynı dosyanın SRT altyazısı"> <img src="docs/gorsel/ekran-5-tr.png" width="19%" alt="Konuşma dillerinin listesi">
</div>

## Özellikler

- **Her yerde sesli yazma:** Klavyenin üstündeki simgeye dokun ve konuş. Bitti deyince kendi klavyene dönersin.
- **Dosyadan metne:** Ses ya da video dosyasını seç veya başka uygulamadan paylaş.
- **SRT altyazı:** Aynı dosyadan zaman bilgili altyazı çıkar, kaydet ya da paylaş.
- **73 konuşma dili:** İstediklerini ekle, uygulamada ya da sesli klavyede aralarında geçiş yap.
- **İnternetsiz:** Uygulamanın internet izni yoktur. Ses telefonda işlenir, kaydedilmez.
- **Reklam ve izleme yok.**

## Kurulum

Android 10 ve üstü, 64 bit ARM işlemcili bir telefon gerekir.

1. [Son sürümden](https://github.com/iLKo0/SestenMetne/releases/latest) APK dosyasını indirip aç.
2. Uygulamayı aç ve [konuşacağın dili ekle](#dil-ekleme).
3. Uygulama sorunca mikrofon izni ver. Kayıt ve dosya çevirme için bu yeterli.
4. Her uygulamada sesli yazmak için **Baloncuğu kur**'a dokun ve adımları izle.

### Dil ekleme

Uygulamanın içinde hiçbir konuşma dili gelmez. Türkçe dahil her dili aynı yolla sen eklersin:

1. Listeden dili seç. İlk açılışta liste kendiliğinden gelir; sonra ana ekrandaki **Konuşma dili** düğmesine dokun.
2. **İndir**'e dokun. Tarayıcın açılır ve dil dosyasını indirir.
3. İndirme bitince uygulamaya dön, **Dosyayı seç**'e dokun ve inen dosyayı seç. Adı uygulamada yazar, örneğin `tr-az.tzf.gz`.

**Neden tarayıcı?** Uygulamanın internet izni yok, bu yüzden kendisi bir şey indiremez. Dosyalar GitHub'daki [tinyasr](https://github.com/dkaraush/tinyasr) deposundan gelir; uygulama her dosyayı kurmadan önce denetler.

Her dil dosyası yaklaşık 30–40 MB'tır ve bir kez indirilir. Sonra o dil internetsiz çalışır; indirdiğin dosyayı silebilirsin. Bazı diller aynı dosyayı kullanır (örneğin Türkçe ile Azerbaycanca); ikincisi için yeniden indirme gerekmez. Uygulamanın kendisi yaklaşık 6,5 MB'tır.

### Obtainium ile kur ve güncelle

[Obtainium](https://github.com/ImranR98/Obtainium), yeni sürümleri doğrudan GitHub'dan bulup kurmanı sağlar.

1. Obtainium'da **Uygulama ekle** bölümünü aç.
2. Şu adresi yapıştırıp ekle: `https://github.com/iLKo0/SestenMetne`
3. **Yükle**'ye dokun. Android sorarsa Obtainium'a uygulama yükleme izni ver.

<details>
<summary><b>"Uygulamanın erişimi reddedildi" ya da "Kısıtlanmış ayar" uyarısı çıkarsa</b></summary>

Android, mağaza dışından kurulan uygulamalara erişilebilirlik iznini ilk seferde vermez. Uyarıyı bir kez gördükten sonra:

1. Telefonun **Ayarlar > Uygulamalar > SestenMetne** sayfasını aç. SestenMetne'de **Baloncuğu kur**, sonra **Uygulama bilgisi** de aynı sayfayı açar.
2. Sağ üstteki üç noktaya dokun, **Kısıtlanmış ayarlara izin verme**'yi seç. Yazısı tersini düşündürebilir ama bu seçenek izni verir.
3. SestenMetne'ye dönüp **Baloncuğu kur** adımını yeniden dene.

Menü adları telefona göre biraz değişebilir.
</details>

<details>
<summary><b>Play Protect kurulumu engellerse</b></summary>

Play Protect, mağaza dışından gelen ve erişilebilirlik izni kullanan uygulamaları engelleyebilir. APK'yı yalnızca bu deponun sürümler sayfasından indir. Dilersen kaynak koddan kendin derleyebilirsin. Kurmak için Play Protect'i kapatırsan kurulumdan sonra yeniden açmayı unutma.
</details>

<details>
<summary><b>1.0.1 sürümünden güncelleme</b></summary>

Yeni sürümü eskisinin üstüne kur. 1.0.1 ile gelen Türkçe, yeniden indirmeden çalışmaya devam eder. Öteki dilleri yukarıdaki gibi eklersin.
</details>

<details>
<summary><b>1.0.0 sürümünden geçiş</b></summary>

Uygulama kimliği 1.0.1 ile değişti. Önce 1.0.0'ı kaldır, sonra yeni sürümü kurup izinleri yeniden ver.
</details>

## Diller

**Konuşma, 73 dil:** <!-- diller -->Afrikaanca, Almanca, Amharca, Arapça, Arnavutça, Assamca, Azerbaycan dili, Başkırtça, Belarusça, Bengalce, Birman dili, Boşnakça, Bulgarca, Çekçe, Çince, Danca, Endonezce, Ermenice, Estonca, Farsça, Felemenkçe, Fince, Fransızca, Güceratça, Gürcüce, Hırvatça, Hintçe, İbranice, İngilizce, İspanyolca, İsveççe, İtalyanca, İzlandaca, Japonca, Kannada dili, Kantonca, Kazakça, Khmer dili, Kırgızca, Korece, Kürtçe, Lao dili, Lehçe, Letonca, Litvanca, Macarca, Makedonca, Malayalam dili, Malayca, Marathi dili, Moğolca, Norveççe, Oriya dili, Özbekçe, Pencapça, Portekizce, Rumence, Rusça, Sırpça, Sinhali dili, Slovakça, Slovence, Tacikçe, Tamilce, Tatarca, Tayca, Telugu dili, Türkçe, Türkmence, Ukraynaca, Urduca, Vietnamca, Yunanca<!-- /diller -->.

Bazılarının uygulamada lehçe ya da yazı için birden çok seçeneği vardır: Arapça (11 bölgesel tür), Çince (Basitleştirilmiş, Geleneksel), Japonca (yalnız Hiragana ya da yalnız Katakana ile de), Kürtçe (Kurmanci, Sorani), Norveççe (Bokmål, Nynorsk), Sırpça (Kiril, Latin) ve Özbekçe (Latin, Kiril, Rusça sözlerle Latin).

**Arayüz, 20 dil:** Almanca, Arapça, Azerbaycanca, Basitleştirilmiş Çince, Endonezce, Farsça, Felemenkçe, Fransızca, Hintçe, İngilizce, İspanyolca, İtalyanca, Japonca, Korece, Lehçe, Portekizce, Rusça, Türkçe, Ukraynaca, Vietnamca. Uygulama telefonunun dilini izler; öteki dillerde İngilizce görünür.

Arayüz çevirileri, o dilleri ana dili olarak konuşan kişilerce denetlenmedi. Dilinde yanlış bir şey görürsen [bildir](https://github.com/iLKo0/SestenMetne/issues/new?template=hata.yml); istediğin dilde yazabilirsin.

## İzinler

| İzin | Neden |
|---|---|
| Mikrofon | Yalnızca kaydı ya da sesli yazmayı başlattığında dinlemek için |
| Erişilebilirlik (isteğe bağlı) | Klavyenin açık olup olmadığını ve yerini görmek, simgeyi göstermek ve dokununca sesli klavyeye geçmek için. Ekrandaki yazılar okunmaz. |

Erişilebilirlik iznini vermeden de sesli klavyeyi kullanabilirsin: **Hakkında > Baloncuksuz sesli klavye**.

## Doğruluk ve hız

Doğruluk dilden dile çok değişir. tinyasr, modelleri için kelime hata oranlarını yayımlar (düşük olan daha iyi). FLEURS test kümesindeki sayılarından birkaçı:

| İtalyanca | Türkçe | İngilizce | İbranice | Kürtçe (Sorani) |
|---|---|---|---|---|
| %4,9 | %7,5 | %7,8 | %20,3 | %27,8 |

Kaynak ve bütün diller: [tinyasr](https://github.com/dkaraush/tinyasr#models), [ayrıntılı ölçüm](https://dkaraush.github.io/tinyasr/benchmark.html). Bu sayılar tinyasr'ın kendi modelleri için verdiği sayılardır, uygulamada ayrıca ölçülmedi.

Hız yalnızca Türkçe ile ölçüldü: Uygulamadaki hız testinde Galaxy S23, sesi kendi süresinden 67 kat; Galaxy Z Flip 3 ise 47 kat hızlı çevirdi. Öteki dillerde farklı olabilir. Uzun dosyalarda telefon ısındıkça hız düşebilir.

**Sınırlar**

- Uygulama seçtiğin dili yazar; dili kendisi algılamaz, bir dilden ötekine çeviri yapmaz.
- Gürültülü kayıtlarda ve özel adlarda hata olabilir.
- Şifre alanlarında sesli yazma kapalıdır.
- Android 16'da sesli yazarken telefon açık ve koyu tema arasında geçerse kayıt durur, klavye de kaybolabilir. Geri tuşuna bas, sonra yazı alanına dokun; klavye geri gelir.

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
| `app/src/main/assets/` | Konuşma algılama ve paragraf modelleri, hız testinin sesi, gizlilik ve lisans metinleri |
| `motor/` | Android ile tinyasr arasındaki köprü ve SRT üretimi (Rust) |
| `motor/tinyasr/` | tinyasr kaynak kodu ([`c2e03f2`](https://github.com/dkaraush/tinyasr/commit/c2e03f2)), değiştirilmedi |
| `araclar/` | Dil listesi, denetimler ve ekran görüntüleri için betikler |
| `docs/` | Tanıtım ve gizlilik sayfaları |
| `fastlane/` | F-Droid mağaza metinleri ve görselleri |

## Lisans

SestenMetne [GPL-3.0-or-later](LICENSE) ile dağıtılır.

- [tinyasr](https://github.com/dkaraush/tinyasr) ve indirdiğin dil dosyaları dahil modelleri: Apache-2.0. Modeller ağırlıklı olarak [YODAS v3](https://huggingface.co/datasets/espnet/yodas3) (CC BY 3.0) ile eğitilmiştir.
- [Silero VAD](https://github.com/snakers4/silero-vad): MIT
- Hız testindeki ve ekran görüntülerindeki örnek ses: [FLEURS](https://huggingface.co/datasets/google/fleurs), CC BY 4.0
- Tüm bileşenler ve lisans metinleri: [lisanslar.txt](app/src/main/assets/lisanslar.txt)
