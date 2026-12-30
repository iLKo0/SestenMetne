import java.util.Properties

plugins { id("com.android.application") }

// Yayın anahtarı depoda durmaz; imza.properties yoksa deneme anahtarı kullanılır.
val imza = Properties().apply { rootProject.file("imza.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "tr.sestenmetne"
    compileSdk = 36
    ndkVersion = "28.2.13676358"
    defaultConfig {
        applicationId = "tr.sestenmetne"
        minSdk = 29
        targetSdk = 36
        versionCode = 5
        versionName = "1.0.0"
    }
    signingConfigs {
        if (imza.isNotEmpty()) create("yayin") {
            storeFile = file(imza.getProperty("dosya")); storePassword = imza.getProperty("sifre")
            keyAlias = imza.getProperty("ad"); keyPassword = imza.getProperty("sifre")
        }
    }
    buildTypes { release { signingConfig = signingConfigs.findByName("yayin") ?: signingConfigs.getByName("debug") } }
    // Ayrı APK'lar yalnızca deneme içindir (x86_64: emülatör). Play'e AAB gider.
    val paket = gradle.startParameter.taskNames.any { "bundle" in it.lowercase() }
    splits { abi { isEnable = !paket; reset(); include("arm64-v8a", "x86_64"); isUniversalApk = false } }
}
