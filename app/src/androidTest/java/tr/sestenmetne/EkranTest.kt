package tr.sestenmetne

import android.app.Activity
import android.app.Instrumentation
import android.app.UiAutomation
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runners.MethodSorters
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Ekranları gerçek dokunuşlarla dener ve görüntülerini files/ekranlar'a yazar. Testler birbirini izler; test aracı
 * her testten sonra ekranları kapattığı için her biri uygulamayı simgesinden açar.
 * Tarayıcı ve dosya seçici açılmaz; seçilen dosya aynı onActivityResult yolundan gelir.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EkranTest {
    private val i = InstrumentationRegistry.getInstrumentation()
    private val ui = i.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val c = i.targetContext
    private val d get() = Motor.depo(c)
    private val paketler = File("/data/local/tmp/paketler")
    private val klavyem = "${c.packageName}/tr.sestenmetne.SesKlavyesi"

    /** Başka uygulamaya giden istekler; [secilen] dosya seçicinin yanıtıdır. */
    private val istekler = ArrayList<Intent>()
    private var secilen: File? = null
    private var tarayiciVar = true
    /** Kaydetme seçicisinin yanıtı. */
    private val kaydedilen = File(c.cacheDir, "kaydedilen.srt")
    private val gozcu = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(n: Intent): Instrumentation.ActivityResult? = when (n.action) {
            Intent.ACTION_VIEW -> { istekler += n; if (!tarayiciVar) throw ActivityNotFoundException(); Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null) }
            Intent.ACTION_OPEN_DOCUMENT -> { istekler += n; Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(secilen!!))) }
            Intent.ACTION_CREATE_DOCUMENT -> { istekler += n; Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(kaydedilen))) }
            else -> null
        }
    }

    @get:Rule val kalan = object : TestWatcher() {
        override fun failed(e: Throwable, t: Description) { runCatching { cek("hata-${t.methodName}") } }
    }

    @Before fun hazirla() {
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        i.addMonitor(gozcu)
        kabuk("settings put secure show_ime_with_hard_keyboard 1") // emülatörün donanım klavyesi var
    }
    @After fun birak() { i.removeMonitor(gozcu) }

    // --- Yardımcılar ---
    private fun yaz(s: String) = Log.i("EkranTest", s)
    private fun kabuk(s: String) = ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(s)).use { it.readBytes().decodeToString() }

    private fun cek(ad: String) {
        SystemClock.sleep(700) // geçiş canlandırmaları
        val b = ui.takeScreenshot() ?: return
        File(c.getExternalFilesDir("ekranlar"), "$ad.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun <T> bekle(ne: String, sn: Int = 20, f: () -> T?): T {
        val son = SystemClock.uptimeMillis() + sn * 1000
        while (true) {
            f()?.let { return it }
            if (SystemClock.uptimeMillis() > son) throw AssertionError("Beklenen olmadı: $ne\nEkranda: ${dugumler().mapNotNull { it.text }.joinToString(" | ")}\nKlavyede: ${dugumler(true).mapNotNull { it.text }.joinToString(" | ")}\nPencereler: ${ui.windows.joinToString(" | ") { "${it.type} ${it.title} kök=${it.root != null}" }}")
            SystemClock.sleep(100)
        }
    }

    private fun dugumler(klavye: Boolean = false): List<AccessibilityNodeInfo> {
        val l = ArrayList<AccessibilityNodeInfo>()
        fun gez(n: AccessibilityNodeInfo?) { if (n == null) return; if (n.isVisibleToUser) l += n; for (k in 0 until n.childCount) gez(n.getChild(k)) }
        ui.windows.filter { (it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) == klavye }.forEach { gez(it.root) }
        return l
    }

    private fun ara(s: String, klavye: Boolean = false) = dugumler(klavye).firstOrNull { it.text?.toString() == s || it.contentDescription?.toString() == s }
    private fun gor(s: String, klavye: Boolean = false, sn: Int = 20) = bekle(s, sn) { ara(s, klavye) }
    private fun icerir(s: String, sn: Int = 20) = bekle(s, sn) { dugumler().firstOrNull { it.text?.contains(s) == true } }
    private fun y(id: Int, vararg a: Any) = c.getString(id, *a)

    private fun dokun(n: AccessibilityNodeInfo) {
        val r = Rect().also(n::getBoundsInScreen)
        val t = SystemClock.uptimeMillis()
        for (e in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val m = MotionEvent.obtain(t, SystemClock.uptimeMillis(), e, r.exactCenterX(), r.exactCenterY(), 0)
            m.source = InputDevice.SOURCE_TOUCHSCREEN; ui.injectInputEvent(m, true); m.recycle()
        }
    }
    private fun dokun(s: String, klavye: Boolean = false) {
        val acik = { ara(s, klavye)?.takeIf { it.isEnabled } }
        bekle(s) { acik() }; SystemClock.sleep(400) // yerleşim otursun
        dokun(bekle(s) { acik() })
    }

    private fun yazdir(s: String) {
        val alan = bekle("arama") { dugumler().firstOrNull { it.className == "android.widget.EditText" } }
        alan.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, s) })
        SystemClock.sleep(300)
    }

    private fun simgedenAc() = c.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(c, AnaEkran::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    private fun paylas(f: File) = c.startActivity(Intent(Intent.ACTION_SEND).setClass(c, AnaEkran::class.java).setType("audio/wav")
        .putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun dilleriSil() = File(c.noBackupFilesDir, "model").deleteRecursively()
    private fun kur(ad: String, dil: String) { File(paketler, "$ad.tzf.gz").inputStream().use { d.kur(it, dil) {} } }

    /** Uygulamadaki Türkçe örnek, WAV olarak. */
    private val turkce by lazy {
        File(c.cacheDir, "ornek-ses.wav").apply {
            val pcm = c.assets.open("ornek.pcm").use { it.readBytes() }
            val b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
                .putInt(16000).putInt(32000).putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size)
            writeBytes(b.array() + pcm)
        }
    }

    private fun kenarda(n: AccessibilityNodeInfo) {
        val r = Rect().also(n::getBoundsInScreen); val dp = c.resources.displayMetrics.density
        yaz("API ${Build.VERSION.SDK_INT}: \"${n.text}\" sol ${r.left / dp} dp, üst ${r.top / dp} dp")
        assertTrue("$r", r.left >= (15.5 * dp).toInt())
        assertTrue("$r", r.top >= (24 * dp).toInt()) // durum çubuğunun altında
        assertTrue("$r", r.left < 40 * dp && r.top < 110 * dp) // pay iki kez eklenmemiş
    }

    /** Telefonun dilini ayarlardaki gibi değiştirir; am instrument --no-hidden-api-checks ister. */
    private fun telefonDili(etiket: String) {
        val l = LocaleList.forLanguageTags(etiket)
        if (Resources.getSystem().configuration.locales[0] == l[0]) return
        kabuk("appops set ${c.packageName} WRITE_SETTINGS allow")
        ui.adoptShellPermissionIdentity()
        try { runCatching { Class.forName("com.android.internal.app.LocalePicker").getMethod("updateLocales", LocaleList::class.java).invoke(null, l) }.onFailure { Log.w("EkranTest", "dil", it) } }
        finally { ui.dropShellPermissionIdentity() }
        bekle("telefon dili $etiket") { true.takeIf { Resources.getSystem().configuration.locales[0] == l[0] } }
        SystemClock.sleep(1500)
    }

    /** Çalışan klavyeye motordan söz gelmiş gibi yapar; emülatörün mikrofonu sessizdir. */
    private fun soyle(duz: String, gecici: String) {
        val t = Class.forName("android.app.ActivityThread")
        val h = t.getDeclaredField("mServices").apply { isAccessible = true }.get(t.getMethod("currentActivityThread").invoke(null)) as Map<*, *>
        val k = h.values.filterIsInstance<SesKlavyesi>().last()
        val yaz = SesKlavyesi::class.java.getDeclaredMethod("yaz", JSONObject::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        i.runOnMainSync { yaz.invoke(k, JSONObject().put("metin", duz).put("duz", duz).put("duzBitisik", false).put("bitisik", false).put("gecici", gecici), false) }
        SystemClock.sleep(300)
    }

    private fun kayitta() = c.getSystemService(AudioManager::class.java).activeRecordingConfigurations.isNotEmpty()

    // --- Testler ---
    @Test fun a_ilkAcilis() {
        kabuk("cmd uimode night no")
        dilleriSil()
        c.getSharedPreferences("ayar", 0).edit().clear().putBoolean("aciklandi", true).commit()
        simgedenAc()
        kenarda(gor(y(R.string.dil_baslik)))
        gor(y(R.string.dil_onerilen)); gor(y(R.string.dil_ilk)); gor("English")
        cek("01-ilk-acilis")
        for (k in Diller.hepsi) yaz("ad $k: ${Diller.kendiAdi(k)} | ${Diller.ad(c, k)} | ${Diller.ad(k, Locale.ENGLISH)}")
        for (k in Diller.hepsi - setOf("en", "af")) {
            assertNotEquals(k, Diller.kendiAdi(k))
            assertNotEquals("kendi dilinde adı yok", Diller.ad(k, Locale.ENGLISH), Diller.kendiAdi(k))
        }
    }

    @Test fun b_arama() {
        simgedenAc()
        yazdir("turkce"); gor("Türkçe"); cek("02-arama")
        assertEquals(null, ara("English"))
        yazdir("klingon"); gor(y(R.string.dil_bulunamadi)); cek("03-arama-bos")
        yazdir("arap"); gor("Arapça"); cek("04-arama-arapca")
    }

    @Test fun c_indirmeAdimlari() {
        simgedenAc()
        yazdir("turk"); dokun("Türkçe")
        gor(y(R.string.kur_dosya_sec)); cek("05-adimlar")
        tarayiciVar = false
        dokun(y(R.string.kur_indir)); icerir("raw.githubusercontent.com"); cek("06-tarayici-yok")
        tarayiciVar = true
        dokun(y(R.string.kur_indir))
        bekle("adres") { istekler.lastOrNull { it.action == Intent.ACTION_VIEW && Kurulum.indiriliyor(c) } }
        assertEquals("https://raw.githubusercontent.com/dkaraush/tinyasr/c2e03f26442ab2e4b9e14c3919a85eede2f86d84/models/tr-az.tzf.gz", istekler.last().dataString)
        // Ana ekrana çıkıp simgeyle dönmek dil ekranını kapatır; adım yine de kaldığı yerdedir.
        kabuk("input keyevent HOME"); SystemClock.sleep(1500)
        simgedenAc(); gor(y(R.string.kur_dosya_sec)); cek("07-tarayicidan-donus")
        ui.setRotation(UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(1500)
        gor(y(R.string.kur_aciklama)); cek("08-adimlar-yatay")
        ui.setRotation(UiAutomation.ROTATION_FREEZE_0); SystemClock.sleep(1500)
        secilen = turkce
        dokun(y(R.string.kur_dosya_sec)); gor(y(R.string.kur_taninmadi)); cek("09-yanlis-dosya")
        assertEquals(emptyList<String>(), d.diller())
    }

    @Test fun d_kur() {
        simgedenAc()
        secilen = File(paketler, "tr-az.tzf.gz")
        gor(y(R.string.kur_dosya_sec)); SystemClock.sleep(500); val sec = gor(y(R.string.kur_dosya_sec))
        repeat(3) { dokun(sec) } // art arda dokunuş ikinci kurulum başlatmaz
        // Kurulum sürerken ekran döner.
        bekle("ilerleme", 60) { Kurulum.suren ?: Kurulum.sonuc }
        cek("10-kuruluyor")
        ui.setRotation(UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(800); ui.setRotation(UiAutomation.ROTATION_FREEZE_0)
        gor("Türkçe hazır", sn = 90); gor(y(R.string.kur_silebilirsin)); cek("11-kuruldu")
        assertEquals(listOf("tr"), d.diller()); assertEquals(null, Kurulum.hedef(c))
        dokun(y(R.string.kur_devam))
        kenarda(gor("SestenMetne")); icerir("Hazır.", 90); gor(y(R.string.konusma_dili, "Türkçe")); cek("12-ana-ekran")
    }

    @Test fun e_cevir() {
        paylas(turkce)
        icerir("Bilim insanları", 60); icerir("çevrildi"); cek("13-turkce-ceviri")
        ui.setRotation(UiAutomation.ROTATION_FREEZE_90); SystemClock.sleep(1500); cek("13b-yatay")
        // Yatayda da yazı okunur.
        val r = Rect().also(icerir("Bilim insanları")::getBoundsInScreen)
        assertTrue("$r", r.height() > 60 * c.resources.displayMetrics.density)
        ui.setRotation(UiAutomation.ROTATION_FREEZE_0); SystemClock.sleep(1000)
    }

    @Test fun f_ikinciDil() {
        simgedenAc()
        dokun(y(R.string.konusma_dili, "Türkçe")); gor(y(R.string.dil_eklenen)); gor(y(R.string.dil_secili)); cek("14-dil-listesi")
        // Aynı paketteki dil indirme istemez.
        yazdir("azerb"); gor(y(R.string.dil_ekle)); cek("15-ekle"); dokun(y(R.string.dil_ekle))
        bekle("az") { d.diller().takeIf { it == listOf("tr", "az") } }
        assertEquals("az", d.secili)
        // Fransızca istenip Çince dosyası seçilirse Çince eklenir ve söylenir.
        yazdir("fransızca"); dokun("Fransızca"); secilen = File(paketler, "zh.tzf.gz")
        dokun(y(R.string.kur_dosya_sec)); val cince = Diller.ad(c, "zh-Hans")
        gor(y(R.string.kur_hazir, cince), sn = 90); gor(y(R.string.kur_baska_dil, "Fransızca", cince)); cek("16-baska-dil")
        assertEquals(listOf("tr", "az", "zh-Hans"), d.diller()); assertEquals("zh-Hans", d.secili)
        dokun(y(R.string.kur_devam)); icerir("Hazır.", 90)
        paylas(File(paketler, "cince.wav")); icerir("动物", 60); cek("17-cince-ceviri")
    }

    private fun klavyeAc(alan: AccessibilityNodeInfo) { dokun(alan); SystemClock.sleep(500) }
    private fun yaziAlani() = bekle("yazı alanı") { dugumler().firstOrNull { it.className == "android.widget.EditText" && it.isEnabled } }
    private val dinleniyor = "Dinleniyor, konuşabilirsin"

    @Test fun g_klavye() {
        simgedenAc()
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        kabuk("ime enable $klavyem"); kabuk("ime set $klavyem")
        klavyeAc(yaziAlani())
        gor(dinleniyor, true); gor(y(R.string.konusma_dili, Diller.ad(c, "zh-Hans")), true); cek("18-klavye-dinliyor")
        // Dinlerken sıradaki dile (tr) geçer, dinleme sürer.
        dokun(y(R.string.konusma_dili, Diller.ad(c, "zh-Hans")), true)
        gor(y(R.string.konusma_dili, "Türkçe"), true); gor(dinleniyor, true); assertEquals("tr", d.secili)
        // Ana ekrandaki düğme de güncellenir.
        gor(y(R.string.konusma_dili, "Türkçe")); cek("19-klavye-dil-degisti")
        // Art arda hızlı geçiş.
        repeat(4) { ara(y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), true)?.let(::dokun); SystemClock.sleep(80) }
        SystemClock.sleep(1500); gor(dinleniyor, true); gor(y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), true)
        dokun("İptal", true); SystemClock.sleep(800)
        d.secili = "zh-Hans"
        kabuk("ime reset"); kabuk("input keyevent BACK"); SystemClock.sleep(800)
    }

    private fun cevir(yon: Int) { ui.setRotation(yon); SystemClock.sleep(2000) }

    /** Yazı alanını koruyan bir uygulamada klavyeyi açar. */
    private fun alanAc() {
        kabuk("ime enable $klavyem"); kabuk("ime set $klavyem")
        kabuk("am start -n ${i.context.packageName}/tr.sestenmetne.AlanEkrani"); SystemClock.sleep(1500)
        klavyeAc(yaziAlani())
    }
    private fun alanKapat() {
        ui.setRotation(UiAutomation.ROTATION_FREEZE_0); kabuk("ime reset"); kabuk("input keyevent HOME"); SystemClock.sleep(800)
    }

    /** Ekran dönünce klavyenin görünümleri yeniden kurulur ama dinleme sürer; düğmeler boş kalmamalı. */
    @Test fun ga_klavyeDoner() {
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        fun dilDugmesi() = y(R.string.konusma_dili, Diller.ad(c, d.secili!!))
        fun dinliyor() { gor(dinleniyor, true); gor("İptal", true); gor("Bitti", true); gor(dilDugmesi(), true) }
        try {
            alanAc(); dinliyor()
            cevir(UiAutomation.ROTATION_FREEZE_90); cek("32-klavye-dondu"); dinliyor()
            cevir(UiAutomation.ROTATION_FREEZE_0); cek("33-klavye-geri-dondu"); dinliyor()
            // Dil değişirken döner.
            val onceki = d.secili
            dokun(dilDugmesi(), true); cevir(UiAutomation.ROTATION_FREEZE_90)
            assertNotEquals(onceki, d.secili); dinliyor()
            // Dönmüş klavyede Bitti kaydı bitirir (emülatör mikrofonu sessizdir), Konuş yeniden başlatır.
            dokun("Bitti", true); gor("Konuş", true); cek("35-klavye-bitti"); dokun("Konuş", true); dinliyor()
            // Bitirirken döner.
            dokun("Bitti", true); cevir(UiAutomation.ROTATION_FREEZE_0); gor("Konuş", true); gor("Klavye", true)
        } finally { alanKapat(); d.secili = "zh-Hans" }
    }

    /** Tema değişince kayıt biter ve mikrofon bırakılır; bu, sistemin etkin kayıt listesinden denetlenir. */
    @Test fun gb_temaDegisir() {
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        fun acikMi() = runCatching { gor("Konuş", true, 3) }.isSuccess || ara(dinleniyor, true) != null
        fun alanlar() = dugumler().filter { it.className == "android.widget.EditText" }
        fun geriGeldi(yol: String) = acikMi().also { yaz("API ${Build.VERSION.SDK_INT} tema sonrası, $yol: klavye ${if (it) "geri geldi" else "gelmedi"}") }
        var koyu = false
        fun dene(ad: String, once: () -> Unit) {
            if (ara(dinleniyor, true) == null) dokun("Konuş", true)
            gor(dinleniyor, true); bekle("$ad: kayıt başlamalı") { true.takeIf { kayitta() } }
            once(); koyu = !koyu; kabuk("cmd uimode night ${if (koyu) "yes" else "no"}")
            bekle("$ad: tema değişince mikrofon bırakılmalı", 5) { true.takeIf { !kayitta() } }
            SystemClock.sleep(3000); assertFalse("$ad: dinleme yeniden başlamamalı", kayitta())
            cek("34-tema-$ad")
        }
        try {
            kabuk("cmd uimode night yes"); val degisir = "yes" in kabuk("cmd uimode night"); kabuk("cmd uimode night no"); SystemClock.sleep(1500)
            if (!degisir) { yaz("ATLANDI: bu emülatörde tema komutla değişmiyor"); return }
            alanAc()
            val adimlar = listOf<Pair<String, () -> Unit>>("dinlerken" to {}, "dil-degisirken" to { dokun(y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), true) }, "bitirirken" to { dokun("Bitti", true) })
            for ((k, a) in adimlar.withIndex()) {
                dene(a.first, a.second)
                if (Build.VERSION.SDK_INT < 36) { gor("Konuşmak için dokun", true); gor("Klavye", true); gor(y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), true); continue }
                // API 36 klavyeyi ekrandan düşürebiliyor (bilinen kısıt); kullanıcının geri getirme yolları yalnızca yazılır.
                if (geriGeldi("kendiliğinden")) continue
                val geldi = when (k) {
                    0 -> { dokun(alanlar()[1]); SystemClock.sleep(1500); dokun(alanlar()[0]); geriGeldi("öteki alana geçip dönünce") }
                    1 -> { kabuk("ime reset"); SystemClock.sleep(2000); kabuk("ime enable $klavyem"); kabuk("ime set $klavyem"); SystemClock.sleep(1500); geriGeldi("klavye değiştirip dönünce") }
                    else -> { kabuk("input keyevent BACK"); SystemClock.sleep(1500); if (alanlar().isEmpty()) { kabuk("am start -n ${i.context.packageName}/tr.sestenmetne.AlanEkrani"); SystemClock.sleep(1500) }; dokun(alanlar()[0]); geriGeldi("geri tuşu ve alana dokununca") }
                }
                if (!geldi) {
                    kabuk("input keyevent HOME"); SystemClock.sleep(1500)
                    kabuk("am start -n ${i.context.packageName}/tr.sestenmetne.AlanEkrani"); SystemClock.sleep(1500); dokun(alanlar()[0])
                    if (!geriGeldi("uygulamadan çıkıp dönünce")) { alanKapat(); alanAc() }
                }
            }
            // Boşta kalan klavyede Konuş çalışır.
            if (ara(dinleniyor, true) == null) dokun("Konuş", true)
            gor(dinleniyor, true); gor("Bitti", true); assertTrue(kayitta())
        } finally { kabuk("cmd uimode night no"); alanKapat(); d.secili = "zh-Hans" }
    }

    /** Yazılan alan şifre alanına dönüşürse (dinlerken ya da dil değişirken) kayıt biter ve yeniden başlamaz. */
    @Test fun gc_sifreAlani() {
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        try {
            for (degisirken in listOf(false, true)) {
                alanAc(); gor(dinleniyor, true); bekle("kayıt başlamalı") { true.takeIf { kayitta() } }
                val sifre = gor("Şifre yap")
                if (degisirken) dokun(y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), true)
                dokun(sifre)
                gor("Şifre alanında sesli yazma kapalı.", true, 5); cek("36-sifre-alani")
                bekle("şifre alanında mikrofon bırakılmalı", 5) { true.takeIf { !kayitta() } }
                SystemClock.sleep(3000); assertFalse("dinleme yeniden başlamamalı", kayitta())
                kabuk("am force-stop ${i.context.packageName}"); kabuk("ime reset"); SystemClock.sleep(800)
            }
        } finally { alanKapat(); d.secili = "zh-Hans" }
    }

    /** Dil değiştikten sonra İptal, bütün kaydın yazdıklarını siler; önceden alanda olana dokunmaz. */
    @Test fun gd_iptalHepsiniSiler() {
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        fun alandaki() = yaziAlani().text?.toString()
        try {
            alanAc(); yazdir("Not:"); gor(dinleniyor, true)
            soyle("Merhaba.", "nasıl"); assertEquals("Not: Merhaba. nasıl", alandaki())
            dokun(y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), true); SystemClock.sleep(1500); gor(dinleniyor, true)
            assertEquals("Not: Merhaba. nasıl", alandaki())
            soyle("İyiyim.", "sen"); assertEquals("Not: Merhaba. nasıl İyiyim. sen", alandaki())
            dokun("İptal", true); SystemClock.sleep(800)
            assertEquals("Not:", alandaki())
        } finally { alanKapat(); d.secili = "zh-Hans" }
    }

    /** Ekran dönünce yazı alanının odağı, imleci ve seçimi kalır. */
    @Test fun ge_donunceImlec() {
        simgedenAc(); icerir("Hazır.", 90)
        yazdir("Bir iki üç dört")
        val alan = yaziAlani()
        alan.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        alan.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply { putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 4); putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, 7) })
        try {
            for (yon in listOf(UiAutomation.ROTATION_FREEZE_90, UiAutomation.ROTATION_FREEZE_0)) {
                cevir(yon)
                val n = yaziAlani()
                assertEquals("Bir iki üç dört", n.text.toString())
                assertTrue("odak kalmalı", n.isFocused)
                assertEquals("seçim kalmalı", 4 to 7, n.textSelectionStart to n.textSelectionEnd)
            }
        } finally { ui.setRotation(UiAutomation.ROTATION_FREEZE_0); yazdir("") }
    }

    /** Uygulama arkadayken başarısız olan kurulum, dönünce gösterilir. */
    @Test fun gf_arkadaKurulamadi() {
        simgedenAc(); icerir("Hazır.", 90)
        kabuk("input keyevent HOME"); SystemClock.sleep(1500)
        i.runOnMainSync { Kurulum.hedefle(c, "fr"); Kurulum.basla(c, Uri.fromFile(turkce), "fr") }
        bekle("kurulum bitmeli") { Kurulum.sonuc }
        try { simgedenAc(); gor(y(R.string.kur_taninmadi)) }
        finally { i.runOnMainSync { Kurulum.hedefle(c, null); Kurulum.sonuc = null } }
    }

    @Test fun h_silme() {
        simgedenAc()
        kabuk("am force-stop com.android.inputmethod.latin")
        dokun(bekle("dil düğmesi") { dugumler().firstOrNull { it.isEnabled && it.text?.startsWith("Konuşma dili: ") == true } })
        dokun(y(R.string.dil_sil_adli, "Türkçe")); gor(y(R.string.dil_sil_liste, "Türkçe")); cek("20-silme-listeden")
        dokun(y(R.string.dil_vazgec)); assertEquals(3, d.diller().size)
        val cince = Diller.ad(c, "zh-Hans")
        // Silinemeyen paket bildirilir, dil kalır.
        val klasor = File(c.noBackupFilesDir, "model")
        klasor.setWritable(false)
        try {
            dokun(y(R.string.dil_sil_adli, cince)); gor(y(R.string.dil_sil_paket, cince)); cek("21-silme-paket")
            // Kısa bildirim (Toast) pencere değildir; yazısı erişilebilirlik olayından okunur.
            val beklenen = y(R.string.dil_silinemedi, cince)
            ui.executeAndWaitForEvent({ dokun(y(R.string.dil_sil)) }, { e -> e.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED && e.text.any { it.toString() == beklenen } }, 10_000)
            cek("22-silinemedi")
            assertEquals(3, d.diller().size)
        } finally { klasor.setWritable(true) }
        SystemClock.sleep(3500) // bildirim kapansın
        dokun(y(R.string.dil_sil_adli, cince)); dokun(y(R.string.dil_sil))
        bekle("silindi") { d.diller().takeIf { it == listOf("tr", "az") } }
        assertEquals("tr", d.secili); assertEquals(listOf("tr-az"), d.kurulu().map { it.ad }); cek("23-silindi")
        for (ad in listOf("Türkçe", Diller.ad(c, "az"))) { dokun(y(R.string.dil_sil_adli, ad)); dokun(y(R.string.dil_sil)); SystemClock.sleep(500) }
        assertEquals(emptyList<Paket>(), d.kurulu())
        kabuk("input keyevent BACK")
        gor(y(R.string.dil_ekle_dugme)); gor(y(R.string.dil_yok)); cek("24-ana-ekran-dilsiz")
    }

    @Test fun i_dilsizKlavye() {
        simgedenAc()
        gor(y(R.string.dil_ara))
        kabuk("ime enable $klavyem"); kabuk("ime set $klavyem"); klavyeAc(yaziAlani())
        gor(y(R.string.klavye_dil_yok), true); cek("25-klavye-dilsiz")
        // Başka ekranda klavyedeki düğme dil ekranını açar.
        kabuk("input keyevent BACK"); SystemClock.sleep(500); kabuk("input keyevent BACK"); gor(y(R.string.dil_yok))
        klavyeAc(yaziAlani()); dokun(y(R.string.klavye_dil_yok), true); gor(y(R.string.dil_ara))
        kabuk("ime reset")
    }

    @Test fun ia_dilsizKlavyeDoner() {
        try {
            alanAc(); gor(y(R.string.klavye_dil_yok), true)
            cevir(UiAutomation.ROTATION_FREEZE_90); dokun(y(R.string.klavye_dil_yok), true); gor(y(R.string.dil_ara))
        } finally { alanKapat() }
    }

    @Test fun j_bekleyenDosya() {
        kabuk("input keyevent HOME"); SystemClock.sleep(800)
        paylas(turkce)
        icerir(y(R.string.dil_dosya_bekliyor)); cek("26-dosya-bekliyor")
        yazdir("turk"); dokun("Türkçe"); dokun(y(R.string.kur_indir))
        kabuk("input keyevent HOME"); SystemClock.sleep(1000); simgedenAc()
        secilen = File(paketler, "tr-az.tzf.gz"); dokun(y(R.string.kur_dosya_sec))
        gor("Türkçe hazır", sn = 90); dokun(y(R.string.kur_devam))
        icerir("Bilim insanları", 90); icerir("çevrildi"); cek("27-bekleyen-cevrildi")
    }

    /** Baloncuk dokunuşla klavye değiştirir; bu API 30 ile gelir. */
    @Test fun k_balon() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        simgedenAc()
        kabuk("ime enable $klavyem"); Balon.onayla(c, true)
        kabuk("settings put secure enabled_accessibility_services ${c.packageName}/tr.sestenmetne.Balon"); kabuk("settings put secure accessibility_enabled 1")
        try {
            for (dilli in listOf(true, false)) {
                if (!dilli) { d.kaldir("tr"); simgedenAc(); gor(y(R.string.dil_ara)) }
                klavyeAc(yaziAlani())
                val balon = gor("Sesle yaz"); cek(if (dilli) "28-balon" else "30-balon-dilsiz")
                dokun(balon)
                if (dilli) gor(dinleniyor, true) else gor(y(R.string.klavye_dil_yok), true)
                cek(if (dilli) "29-balon-klavye" else "31-balon-klavye-dilsiz")
                dokun(if (dilli) "İptal" else "Klavye", true); SystemClock.sleep(1000)
                kabuk("input keyevent BACK"); SystemClock.sleep(500)
            }
        } finally { kabuk("settings delete secure enabled_accessibility_services"); kabuk("ime reset") }
    }

    @Test fun l_koyu() {
        dilleriSil(); kur("tr-az", "tr"); d.ekle("az")
        kabuk("cmd uimode night yes"); SystemClock.sleep(1500)
        try {
            simgedenAc(); icerir("Hazır.", 90); cek("40-koyu-ana-ekran")
            dokun(y(R.string.konusma_dili, "Türkçe")); gor(y(R.string.dil_eklenen)); cek("41-koyu-liste")
            yazdir("alman"); dokun("Almanca"); gor(y(R.string.kur_dosya_sec)); secilen = turkce
            dokun(y(R.string.kur_dosya_sec)); gor(y(R.string.kur_taninmadi)); cek("42-koyu-adimlar")
            // Geri: önce liste, sonra ana ekran.
            kabuk("input keyevent BACK"); gor(y(R.string.dil_baslik)); assertEquals(null, Kurulum.hedef(c))
            kabuk("input keyevent BACK"); gor("SestenMetne")
            kabuk("ime enable $klavyem"); kabuk("ime set $klavyem")
            klavyeAc(yaziAlani()); gor(y(R.string.konusma_dili, "Türkçe"), true); cek("43-koyu-klavye")
        } finally { kabuk("ime reset"); kabuk("cmd uimode night no"); dilleriSil(); c.getSharedPreferences("ayar", 0).edit().remove("hedef_dil").remove("indirme").commit() }
    }

    /** Telefonun dili ne olursa olsun doğru çeviri seçilir; çevirisi olmayan dilde İngilizce görünür. */
    @Test fun m_ceviriSecimi() {
        val beklenen = mapOf(
            "en-US" to "en", "tr-TR" to "tr", "de-AT" to "de", "fr-CA" to "fr", "es-MX" to "es", "pt-BR" to "pt", "pt-PT" to "pt", "it-IT" to "it",
            "ru-RU" to "ru", "uk-UA" to "uk", "ar-EG" to "ar", "ar" to "ar", "fa-IR" to "fa", "hi-IN" to "hi", "id-ID" to "id", "in-ID" to "id",
            "ja-JP" to "ja", "ko-KR" to "ko", "pl-PL" to "pl", "nl-BE" to "nl", "vi-VN" to "vi", "az-AZ" to "az", "az-Latn-AZ" to "az",
            "zh-CN" to "zh-Hans", "zh-Hans-CN" to "zh-Hans", "zh-Hans-SG" to "zh-Hans",
            // Geleneksel Çince: Basitleştirilmiş metin yerine İngilizce.
            "zh-TW" to "en", "zh-Hant-TW" to "en", "zh-Hant-HK" to "en", "sv-SE" to "en", "he-IL" to "en",
        )
        val bulunan = beklenen.mapValues { (e, _) -> c.createConfigurationContext(Configuration().apply { setLocales(LocaleList.forLanguageTags(e)) }).getString(R.string.arayuz_dili) }
        assertEquals(beklenen, bulunan)
    }

    /** Telefon Arap rakamları kullansa da altyazı ve dosya adı değişmez; ekrandaki süre telefonunkine uyar. */
    @Test fun n_altyaziRakamlari() {
        kur("tr-az", "tr")
        try {
            for (dil in listOf("ar-EG", "fa-IR")) {
                telefonDili(dil)
                paylas(turkce)
                val ozet = bekle("çeviri", 90) { dugumler().firstOrNull { n -> n.className == "android.widget.TextView" && n.text?.any { it in '٠'..'٩' || it in '۰'..'۹' } == true } }
                yaz("$dil: ${ozet.text}"); cek("60-altyazi-$dil")
                dokun("SRT altyazı"); SystemClock.sleep(500); cek("61-altyazi-$dil")
                kaydedilen.delete(); dokun("Kaydet"); bekle("dosya") { true.takeIf { kaydedilen.length() > 0 } }
                assertEquals("ornek-ses.srt", istekler.last().getStringExtra(Intent.EXTRA_TITLE))
                val srt = kaydedilen.readText(); yaz(srt)
                assertTrue(srt, Regex("1\n00:00:0\\d,\\d{3} --> 00:00:\\d\\d,\\d{3}\n[\\s\\S]+").containsMatchIn(srt))
                assertTrue(srt, srt.none { it.isDigit() && it !in '0'..'9' })
            }
        } finally { telefonDili("en-US"); dilleriSil() }
    }
}
