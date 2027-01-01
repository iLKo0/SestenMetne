**English** · [Türkçe](README.tr.md)

<div align="center">
<img src="docs/gorsel/simge-512.png" width="112" alt="SestenMetne icon">

# SestenMetne

**Offline voice typing for Android, in 73 languages.**<br>
Type by speaking in any app; turn audio and video files into text and SRT subtitles.

[Download](https://github.com/iLKo0/SestenMetne/releases/latest) · [Website](https://ilko0.github.io/SestenMetne/) · [Privacy](https://ilko0.github.io/SestenMetne/privacy.html) · [Report a problem](https://github.com/iLKo0/SestenMetne/issues)

<img src="docs/gorsel/ekran-1.png" width="19%" alt="The SestenMetne icon above the keyboard"> <img src="docs/gorsel/ekran-2.png" width="19%" alt="Text typed by voice in a message field"> <img src="docs/gorsel/ekran-3.png" width="19%" alt="Text taken from an audio file"> <img src="docs/gorsel/ekran-4.png" width="19%" alt="SRT subtitles of the same file"> <img src="docs/gorsel/ekran-5.png" width="19%" alt="The list of speech languages">
</div>

## Features

- **Voice typing anywhere:** Tap the icon above your keyboard and speak. Tap Done to return to your own keyboard.
- **Files to text:** Choose an audio or video file, or share one from another app.
- **SRT subtitles:** Make timed subtitles from the same file, then save or share them.
- **73 speech languages:** Add the ones you need and switch between them in the app or on the voice keyboard.
- **Offline:** The app has no internet permission. Speech is processed on the phone and is not recorded to a file.
- **No ads, no tracking.**

## Installation

You need a phone with Android 10 or later and a 64-bit ARM processor.

1. Download the APK from the [latest release](https://github.com/iLKo0/SestenMetne/releases/latest) and open it.
2. Open the app and [add the language you will speak](#adding-a-language).
3. Allow the microphone when the app asks. This is enough for recording and for converting files.
4. To type by voice in any app, tap **Set up bubble** and follow the steps.

### Adding a language

No speech language comes with the app. You add each one yourself, in the same way:

1. Choose the language in the list. When you open the app for the first time, the list is already open; later, tap **Speech language** on the main screen.
2. Tap **Download**. Your browser opens and downloads the language file.
3. When the download is done, return to the app, tap **Select the file** and choose the file. The app shows its name, for example `en-ru-uk.tzf.gz`.

**Why the browser?** The app has no internet permission, so it cannot download anything itself. The files come from the [tinyasr](https://github.com/dkaraush/tinyasr) repository on GitHub; the app checks each one before installing it.

Each language file is about 30–40 MB and is downloaded once. After that, the language works offline and you can delete the downloaded file. Some languages share a file (Turkish and Azerbaijani, for example); the second one needs no new download. The app itself is about 6.5 MB.

### Install and update with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) finds new versions directly on GitHub and installs them.

1. Open **Add app** in Obtainium.
2. Paste this address and add it: `https://github.com/iLKo0/SestenMetne`
3. Tap **Install**. If Android asks, allow Obtainium to install apps.

<details>
<summary><b>If you see "App was denied access" or "Restricted setting"</b></summary>

Android does not give the accessibility permission at first to apps installed from outside a store. After you have seen the message once:

1. Open **Settings > Apps > SestenMetne** on your phone. In SestenMetne, **Set up bubble**, then **App info** opens the same page.
2. Tap the three dots at the top right and choose **Allow restricted settings**.
3. Return to SestenMetne and try **Set up bubble** again.

Menu names can differ slightly between phones.
</details>

<details>
<summary><b>If Play Protect blocks the installation</b></summary>

Play Protect can block apps that come from outside the store and use the accessibility permission. Download the APK only from this repository's releases page. You can also build it from the source code yourself. If you turn off Play Protect to install the app, remember to turn it on again afterwards.
</details>

<details>
<summary><b>Updating from 1.0.1</b></summary>

Install the new version over the old one. Turkish, which came with 1.0.1, keeps working without a new download. Other languages are added as described above.
</details>

<details>
<summary><b>Moving from 1.0.0</b></summary>

The app ID changed with 1.0.1. Uninstall 1.0.0 first, then install the new version and give the permissions again.
</details>

## Languages

**Speech, 73 languages:** <!-- diller -->Afrikaans, Albanian, Amharic, Arabic, Armenian, Assamese, Azerbaijani, Bashkir, Belarusian, Bengali (Bangla), Bosnian, Bulgarian, Burmese, Cantonese, Chinese, Croatian, Czech, Danish, Dutch, English, Estonian, Finnish, French, Georgian, German, Greek, Gujarati, Hebrew, Hindi, Hungarian, Icelandic, Indonesian, Italian, Japanese, Kannada, Kazakh, Khmer, Korean, Kurdish, Kyrgyz, Lao, Latvian, Lithuanian, Macedonian, Malay, Malayalam, Marathi, Mongolian, Norwegian, Odia, Persian, Polish, Portuguese, Punjabi, Romanian, Russian, Serbian, Sinhala, Slovak, Slovenian, Spanish, Swedish, Tajik, Tamil, Tatar, Telugu, Thai, Turkish, Turkmen, Ukrainian, Urdu, Uzbek, Vietnamese<!-- /diller -->.

Some have more than one entry in the app, for a dialect or a script: Arabic (11 regional varieties), Chinese (Simplified, Traditional), Japanese (also only Hiragana or only Katakana), Kurdish (Kurmanji, Sorani), Norwegian (Bokmål, Nynorsk), Serbian (Cyrillic, Latin) and Uzbek (Latin, Cyrillic, Latin with Russian words).

**Interface, 20 languages:** Arabic, Azerbaijani, Chinese (Simplified), Dutch, English, French, German, Hindi, Indonesian, Italian, Japanese, Korean, Persian, Polish, Portuguese, Russian, Spanish, Turkish, Ukrainian, Vietnamese. The app follows your phone's language and uses English for the rest.

The interface translations have not been checked by native speakers. If something reads wrong in your language, please [report it](https://github.com/iLKo0/SestenMetne/issues/new?template=hata.yml); you can write in any language.

## Permissions

| Permission | Why |
|---|---|
| Microphone | To listen only when you start a recording or voice typing |
| Accessibility (optional) | To see whether the keyboard is open and where it is, to show the icon, and to switch to the voice keyboard when you tap it. The text on your screen is not read. |

You can use the voice keyboard without the accessibility permission: **About > Voice keyboard without the bubble**.

## Accuracy and speed

Accuracy differs a lot from language to language. tinyasr publishes word error rates (lower is better) for its models. A few of its figures for the FLEURS test set:

| Italian | Turkish | English | Hebrew | Kurdish (Sorani) |
|---|---|---|---|---|
| 4.9% | 7.5% | 7.8% | 20.3% | 27.8% |

Source and all languages: [tinyasr](https://github.com/dkaraush/tinyasr#models), [full benchmark](https://dkaraush.github.io/tinyasr/benchmark.html). These are tinyasr's own figures for its models; they were not measured in this app.

Speed was measured only with Turkish: in the app's speed test, a Galaxy S23 converted speech 67 times faster than its length, and a Galaxy Z Flip 3 47 times faster. Other languages can differ. With long files, the speed can drop as the phone warms up.

**Limits**

- The app writes the language you selected; it does not detect the language and does not translate.
- Noisy recordings and proper names can cause mistakes.
- Voice typing is off in password fields.
- On Android 16, if the phone switches between light and dark mode during voice typing, recording stops and the keyboard may disappear. Press Back, then tap the text field to bring it back.

## Building from source

You can build on Linux, or on Windows with Git Bash. You need:

- JDK 17 or later (with `JAVA_HOME` set)
- Android SDK 36 and NDK 28.2.13676358
- Rust 1.97.0 and the Android targets: `rustup target add aarch64-linux-android x86_64-linux-android`

```bash
echo 'sdk.dir=C:/Android/Sdk' > local.properties   # your own SDK path
bash derle.sh              # for phones (arm64-v8a)
bash derle.sh emulator     # for an x86_64 emulator
```

Result: `app/build/outputs/apk/release/app-release.apk`. For a Play bundle, run `./gradlew bundleRelease` after the phone build.

To sign with your own key, write the values `dosya` (key file), `ad` (key alias) and `sifre` (password) to `imza.properties`; the file is not added to the repository. Without it, `derle.sh` uses the debug key.

| Folder | Contents |
|---|---|
| `app/` | Interface, voice keyboard and bubble (Kotlin) |
| `app/src/main/assets/` | Speech detection and paragraph models, speed test audio, privacy and licence texts |
| `motor/` | The bridge between Android and tinyasr, and SRT output (Rust) |
| `motor/tinyasr/` | tinyasr source code ([`c2e03f2`](https://github.com/dkaraush/tinyasr/commit/c2e03f2)), unmodified |
| `araclar/` | Scripts for the language list, checks and screenshots |
| `docs/` | Website and privacy pages |
| `fastlane/` | F-Droid store texts and images |

## Licence

SestenMetne is distributed under [GPL-3.0-or-later](LICENSE).

- [tinyasr](https://github.com/dkaraush/tinyasr) and its models, including the language files you download: Apache-2.0. The models were trained primarily on [YODAS v3](https://huggingface.co/datasets/espnet/yodas3) (CC BY 3.0).
- [Silero VAD](https://github.com/snakers4/silero-vad): MIT
- Sample audio in the speed test and in the screenshots: [FLEURS](https://huggingface.co/datasets/google/fleurs), CC BY 4.0
- All components and licence texts: [lisanslar.txt](app/src/main/assets/lisanslar.txt)
