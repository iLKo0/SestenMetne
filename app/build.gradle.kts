import java.util.Properties

plugins { id("com.android.application") }

// Yayın anahtarı depoda durmaz. imza.properties yoksa paket imzasız çıkar; -PdenemeImzasi deneme anahtarını kullanır.
val imza = Properties().apply { rootProject.file("imza.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "tr.sestenmetne"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    ndkVersion = "28.2.13676358"
    defaultConfig {
        applicationId = "io.github.ilko0.sestenmetne"
        minSdk = 29
        targetSdk = 36
        versionCode = 9
        versionName = "1.2.0-deneme"
        // Telefonlar arm64-v8a; -Pabi=x86_64 emülatör içindir.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += providers.gradleProperty("abi").getOrElse("arm64-v8a") }
    }
    signingConfigs {
        if (imza.isNotEmpty()) create("yayin") {
            storeFile = file(imza.getProperty("dosya")); storePassword = imza.getProperty("sifre")
            keyAlias = imza.getProperty("ad"); keyPassword = imza.getProperty("sifre")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("yayin") ?: signingConfigs.findByName("debug").takeIf { project.hasProperty("denemeImzasi") }
            vcsInfo.include = false
        }
    }
    // Google'a özel şifreli bağımlılık bilgisi eklenmez (F-Droid kabul etmez).
    dependenciesInfo { includeInApk = false; includeInBundle = false }
}

// Yalnızca testte; uygulamaya kütüphane girmez.
dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
}
