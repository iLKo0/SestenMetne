package tr.sestenmetne

import android.app.Activity
import android.app.Instrumentation
import android.app.UiAutomation
import android.accessibilityservice.AccessibilityService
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
import android.provider.Settings
import android.system.Os
import android.system.OsConstants
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.TextView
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
    private val istekler = java.util.concurrent.CopyOnWriteArrayList<Intent>() // uygulamanın iş parçacığı ekler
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
        telefonDili("tr-TR") // testlerdeki dil adları Türkçedir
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

    /** [taze]: test aracının önbelleği boşaltılır; yoksa düğmenin açılması bazen hiç görülmüyor. */
    private fun dugumler(klavye: Boolean = false, taze: Boolean = true): List<AccessibilityNodeInfo> {
        if (taze) { if (Build.VERSION.SDK_INT >= 34) ui.clearCache() else ui.serviceInfo = ui.serviceInfo }
        val l = ArrayList<AccessibilityNodeInfo>()
        fun gez(n: AccessibilityNodeInfo?) { if (n == null) return; if (n.isVisibleToUser) l += n; for (k in 0 until n.childCount) gez(n.getChild(k)) }
        ui.windows.filter { (it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) == klavye }.forEach { gez(it.root) }
        return l
    }

    private fun ara(s: String, klavye: Boolean = false) = dugumler(klavye).firstOrNull { it.text?.toString() == s || it.contentDescription?.toString() == s }
    private fun gor(s: String, klavye: Boolean = false, sn: Int = 20) = bekle(s, sn) { ara(s, klavye) }
    private fun icerir(s: String, sn: Int = 20) = bekle(s, sn) { dugumler().firstOrNull { it.text?.contains(s) == true } }
    private fun y(id: Int, vararg a: Any) = c.cumle(id, *a)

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
    private fun soyle(duz: String, gecici: String, son: Boolean = false) {
        val t = Class.forName("android.app.ActivityThread")
        val h = t.getDeclaredField("mServices").apply { isAccessible = true }.get(t.getMethod("currentActivityThread").invoke(null)) as Map<*, *>
        val k = h.values.filterIsInstance<SesKlavyesi>().last()
        val yaz = SesKlavyesi::class.java.getDeclaredMethod("yaz", JSONObject::class.java, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        i.runOnMainSync { yaz.invoke(k, JSONObject().put("metin", duz).put("duz", duz).put("duzBitisik", false).put("bitisik", false).put("gecici", gecici), son) }
        SystemClock.sleep(300)
    }

    /** Uygulamanın görünen pencerelerinde kesilen, taşan ya da sözcük ortasından bölünen yazılar. */
    private fun tasanlar(): List<String> {
        val l = ArrayList<String>()
        fun gez(v: View) {
            if (!v.isShown) return
            if (v is ViewGroup) for (k in 0 until v.childCount) gez(v.getChildAt(k))
            val d = (v as? TextView)?.takeIf { it !is EditText && it.text.isNotEmpty() }?.layout ?: return
            val t = d.text; val satirlar = 0 until d.lineCount
            if (satirlar.any { d.getEllipsisCount(it) > 0 } || d.height > v.height - v.compoundPaddingTop - v.compoundPaddingBottom + 1) l += "kesik: $t"
            // Çince ve Japoncada satır her harften bölünebilir.
            else if (satirlar.any { n -> d.getLineEnd(n).let { it in 1 until t.length && t[it - 1].isLetter() && t[it].isLetter() && t[it] !in '\u3000'..'\u9fff' } }) l += "bölünmüş: $t"
        }
        i.runOnMainSync {
            val g = Class.forName("android.view.WindowManagerGlobal")
            val kokler = g.getDeclaredField("mViews").apply { isAccessible = true }.get(g.getMethod("getInstance").invoke(null)) as List<*>
            kokler.toList().forEach { gez(it as View) }
        }
        return l
    }

    /** Şeritteki dalga oynarken çeker; emülatörün mikrofonu sessizdir, düzey elle verilir. */
    private fun dalgaliCek(ad: String) {
        val t = Thread { repeat(150) { n -> i.runOnMainSync { SesKlavyesi.sesHaber?.invoke(if (n % 8 < 6) .9f else .5f) }; SystemClock.sleep(10) } }.apply { start() }
        cek(ad); t.join()
    }

    private fun kayitta() = c.getSystemService(AudioManager::class.java).activeRecordingConfigurations.isNotEmpty()

    // --- Testler ---
    @Test fun a_ilkAcilis() {
        telefonDili("en-US")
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

    /** Dosyayı veren uygulama okumayı hiç bitirmezse kullanıcı vazgeçip yeniden deneyebilir; d_kur aynı süreçte kurar. */
    @Test fun ca_takilanDosya() {
        fun geciciler() = File(c.noBackupFilesDir, "model").list().orEmpty().filter { it.endsWith(".tmp") }
        val boru = File(c.cacheDir, "takilan.tzf.gz").apply { delete() }
        Os.mkfifo(boru.path, OsConstants.S_IRUSR or OsConstants.S_IWUSR)
        // Yazan uç açık kaldıkça okuyan dosya sonunu göremez, bekler.
        val yazan = Os.open(boru.path, OsConstants.O_RDWR, 0)
        try {
            val bas = File(paketler, "tr-az.tzf.gz").inputStream().use { g -> ByteArray(40_000).also { g.read(it) } }
            Os.write(yazan, bas, 0, bas.size)
            simgedenAc(); secilen = boru
            dokun(y(R.string.kur_dosya_sec)); bekle("okuma başlamalı") { true.takeIf { geciciler().isNotEmpty() } }
            SystemClock.sleep(1500); assertEquals("tr", Kurulum.suren); cek("09b-takilan")
            dokun(y(R.string.vazgec))
            bekle("düğmeler açılmalı", 5) { ara(y(R.string.kur_dosya_sec))?.takeIf { it.isEnabled } }
            bekle("geçici dosya silinmeli", 5) { true.takeIf { geciciler().isEmpty() } }
            SystemClock.sleep(1500); cek("09c-vazgecildi")
            assertEquals(null, Kurulum.suren); assertEquals(null, Kurulum.sonuc); assertEquals(null, ara(y(R.string.kur_okunamadi)))
            assertEquals(emptyList<Paket>(), d.kurulu()); assertEquals("tr", Kurulum.hedef(c))
        } finally { Os.close(yazan); boru.delete(); bekle("okuma bitmeli") { true.takeIf { Kurulum.suren == null } } }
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
        gor(y(R.string.kur_hazir, "Türkçe"), sn = 90); gor(y(R.string.kur_silebilirsin)); cek("11-kuruldu")
        assertEquals(listOf("tr"), d.diller()); assertEquals(null, Kurulum.hedef(c))
        dokun(y(R.string.kur_devam))
        kenarda(gor("SestenMetne")); icerir(y(R.string.hazir), 90); gor(y(R.string.konusma_dili, "Türkçe")); cek("12-ana-ekran")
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
        dokun(y(R.string.kur_devam)); icerir(y(R.string.hazir), 90)
        paylas(File(paketler, "cince.wav")); icerir("动物", 60); cek("17-cince-ceviri")
    }

    private fun klavyeAc(alan: AccessibilityNodeInfo) { dokun(alan); SystemClock.sleep(500) }
    private fun yaziAlani() = bekle("yazı alanı") { dugumler().firstOrNull { it.className == "android.widget.EditText" && it.isEnabled } }
    private val dinleniyor get() = y(R.string.dinleniyor)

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
        dokun(y(R.string.iptal), true); SystemClock.sleep(800)
        d.secili = "zh-Hans"
        kabuk("ime reset"); kabuk("input keyevent BACK"); SystemClock.sleep(800)
    }

    private fun cevir(yon: Int) { ui.setRotation(yon); SystemClock.sleep(2000) }

    /** Yazı alanını koruyan bir uygulamada klavyeyi açar. */
    private fun alanAc() {
        kabuk("ime enable $klavyem"); kabuk("ime set $klavyem")
        kabuk("am start -f 0x10008000 -n ${i.context.packageName}/tr.sestenmetne.AlanEkrani"); SystemClock.sleep(1500) // hep yeni, boş ekran
        klavyeAc(yaziAlani())
    }
    /** Klavye hizmeti önceden açıldıysa kendiliğinden dinlemez; Konuş'a basılır. */
    private fun dinlet() {
        bekle("klavye") { ara(dinleniyor, true) ?: ara(y(R.string.konus), true) }
        SystemClock.sleep(500); ara(y(R.string.konus), true)?.let(::dokun)
        gor(dinleniyor, true)
    }
    private fun alanKapat() {
        ui.setRotation(UiAutomation.ROTATION_FREEZE_0); kabuk("ime reset"); kabuk("input keyevent HOME"); SystemClock.sleep(800)
    }

    /** Ekran dönünce klavyenin görünümleri yeniden kurulur ama dinleme sürer; düğmeler boş kalmamalı. */
    @Test fun ga_klavyeDoner() {
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        fun dilDugmesi() = y(R.string.konusma_dili, Diller.ad(c, d.secili!!))
        fun dinliyor() { gor(dinleniyor, true); gor(y(R.string.iptal), true); gor(y(R.string.bitti), true); gor(dilDugmesi(), true) }
        try {
            alanAc(); dinliyor()
            cevir(UiAutomation.ROTATION_FREEZE_90); cek("32-klavye-dondu"); dinliyor()
            cevir(UiAutomation.ROTATION_FREEZE_0); cek("33-klavye-geri-dondu"); dinliyor()
            // Dil değişirken döner.
            val onceki = d.secili
            dokun(dilDugmesi(), true); cevir(UiAutomation.ROTATION_FREEZE_90)
            assertNotEquals(onceki, d.secili); dinliyor()
            // Dönmüş klavyede Bitti kaydı bitirir (emülatör mikrofonu sessizdir), Konuş yeniden başlatır.
            dokun(y(R.string.bitti), true); gor(y(R.string.konus), true); cek("35-klavye-bitti"); dokun(y(R.string.konus), true); dinliyor()
            // Bitirirken döner.
            dokun(y(R.string.bitti), true); cevir(UiAutomation.ROTATION_FREEZE_0); gor(y(R.string.konus), true); gor(y(R.string.klavye), true)
        } finally { alanKapat(); d.secili = "zh-Hans" }
    }

    /** Tema değişince kayıt biter ve mikrofon bırakılır; bu, sistemin etkin kayıt listesinden denetlenir. */
    @Test fun gb_temaDegisir() {
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        fun acikMi() = runCatching { gor(y(R.string.konus), true, 3) }.isSuccess || ara(dinleniyor, true) != null
        fun alanlar() = dugumler().filter { it.className == "android.widget.EditText" }
        fun geriGeldi(yol: String) = acikMi().also { yaz("API ${Build.VERSION.SDK_INT} tema sonrası, $yol: klavye ${if (it) "geri geldi" else "gelmedi"}") }
        var koyu = false
        fun dene(ad: String, once: () -> Unit) {
            dinlet(); bekle("$ad: kayıt başlamalı") { true.takeIf { kayitta() } }
            once(); koyu = !koyu; kabuk("cmd uimode night ${if (koyu) "yes" else "no"}")
            bekle("$ad: tema değişince mikrofon bırakılmalı", 5) { true.takeIf { !kayitta() } }
            SystemClock.sleep(3000); assertFalse("$ad: dinleme yeniden başlamamalı", kayitta())
            cek("34-tema-$ad")
        }
        try {
            kabuk("cmd uimode night yes"); val degisir = "yes" in kabuk("cmd uimode night"); kabuk("cmd uimode night no"); SystemClock.sleep(1500)
            if (!degisir) { yaz("ATLANDI: bu emülatörde tema komutla değişmiyor"); return }
            alanAc()
            val adimlar = listOf<Pair<String, () -> Unit>>("dinlerken" to {}, "dil-degisirken" to { dokun(y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), true) }, "bitirirken" to { dokun(y(R.string.bitti), true) })
            for ((k, a) in adimlar.withIndex()) {
                dene(a.first, a.second)
                if (Build.VERSION.SDK_INT < 36) { gor(y(R.string.konus_dokun), true); gor(y(R.string.klavye), true); gor(y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), true); continue }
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
            dinlet(); gor(y(R.string.bitti), true); assertTrue(kayitta())
        } finally { kabuk("cmd uimode night no"); alanKapat(); d.secili = "zh-Hans" }
    }

    /** Yazı boyu, ekran boyu ya da telefonun dili değişince kayıt biter; API 36'da klavye ekrandan düşebiliyor. */
    @Test fun gba_boyVeDilDegisir() {
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        try {
            // AlanEkrani hiçbirinde yeniden kurulmaz; kurulsaydı alan gider, klavye zaten kapanırdı.
            for ((ad, degistir) in listOf<Pair<String, () -> Unit>>("yazi-boyu" to { kabuk("settings put system font_scale 1.3"); Unit },
                "ekran-boyu" to { kabuk("wm density 480"); Unit }, "dil" to { telefonDili("de-DE") })) {
                alanAc(); dinlet(); bekle("$ad: kayıt başlamalı") { true.takeIf { kayitta() } }
                degistir()
                bekle("$ad: mikrofon bırakılmalı", 5) { true.takeIf { !kayitta() } }
                SystemClock.sleep(3000); assertFalse("$ad: dinleme yeniden başlamamalı", kayitta()); cek("34b-$ad")
                yaz("API ${Build.VERSION.SDK_INT} $ad sonrası: klavye ${if (ara(y(R.string.konus), true) != null) "ekranda" else "yok"}, mikrofon kapalı")
                alanKapat()
            }
        } finally {
            kabuk("settings put system font_scale 1.0"); kabuk("wm density reset"); telefonDili("tr-TR"); SystemClock.sleep(1500); alanKapat(); d.secili = "zh-Hans"
        }
    }

    /** Yazılan alan şifre alanına dönüşürse (dinlerken ya da dil değişirken) kayıt biter ve yeniden başlamaz. */
    @Test fun gc_sifreAlani() {
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        try {
            for (degisirken in listOf(false, true)) {
                alanAc(); dinlet(); bekle("kayıt başlamalı") { true.takeIf { kayitta() } }
                val sifre = gor("Şifre yap")
                if (degisirken) dokun(y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), true)
                dokun(sifre)
                gor(y(R.string.sifre_kapali), true, 5); cek("36-sifre-alani")
                bekle("şifre alanında mikrofon bırakılmalı", 5) { true.takeIf { !kayitta() } }
                SystemClock.sleep(3000); assertFalse("dinleme yeniden başlamamalı", kayitta())
                alanKapat()
            }
        } finally { alanKapat(); d.secili = "zh-Hans" }
    }

    /** Dil değiştikten sonra İptal, bütün kaydın yazdıklarını siler; önceden alanda olana dokunmaz. */
    @Test fun gd_iptalHepsiniSiler() {
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        fun alandaki() = yaziAlani().text?.toString()
        kabuk("ime reset") // İptal'den sonra dönülecek klavye belli olsun, seçim listesi açılmasın
        SesKlavyesi.onceki = Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        try {
            alanAc(); dinlet(); yazdir("Not:")
            soyle("Merhaba.", "nasıl"); val ilk = alandaki()!!; assertTrue(ilk, Regex("Not: ?Merhaba\\. nasıl").matches(ilk))
            dokun(y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), true); SystemClock.sleep(1500); gor(dinleniyor, true)
            assertEquals(ilk, alandaki())
            soyle("İyiyim.", "sen"); assertEquals("$ilk İyiyim. sen", alandaki())
            dokun(y(R.string.iptal), true); SystemClock.sleep(800)
            assertEquals("Not:", alandaki())
        } finally { SesKlavyesi.onceki = null; alanKapat(); d.secili = "zh-Hans" }
    }

    /** Ekran dönünce yazı alanının odağı, imleci ve seçimi kalır. */
    @Test fun ge_donunceImlec() {
        simgedenAc(); icerir(y(R.string.hazir), 90)
        yazdir("Bir iki üç dört")
        // Dokunulmaz: açılan telefon klavyesi yatayda alana yer bırakmıyor.
        yaziAlani().performAction(AccessibilityNodeInfo.ACTION_FOCUS); SystemClock.sleep(500)
        val alan = yaziAlani()
        alan.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply { putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 4); putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, 7) })
        var durum = emptyList<Any>()
        try {
            for (yon in listOf(UiAutomation.ROTATION_FREEZE_90, UiAutomation.ROTATION_FREEZE_0)) {
                cevir(yon)
                // Telefonun klavyesi yatayda tam ekran açılıp alanı örtebilir; bu yüzden görünümün kendisine bakılır.
                i.runOnMainSync {
                    fun bul(v: View): EditText? = v as? EditText ?: (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { bul(g.getChildAt(it)) } }
                    val a = WindowInspector.getGlobalWindowViews().firstNotNullOf { bul(it) }
                    durum = listOf(a.text.toString(), a.hasFocus(), a.selectionStart, a.selectionEnd)
                }
                assertEquals("yazı, odak ve seçim kalmalı", listOf("Bir iki üç dört", true, 4, 7), durum)
            }
        } finally { ui.setRotation(UiAutomation.ROTATION_FREEZE_0); yazdir("") }
    }

    /** Yatayda klavye açıkken de yazı alanı görünür ve odağı korur; düğmeler klavye kapanınca döner. */
    @Test fun gea_yataydaKlavye() {
        simgedenAc(); icerir(y(R.string.hazir), 90)
        // Düğmeler yaklaşık iki açılıştan birinde eziliyordu; klavye her turda baştan kurulur.
        try { for (tur in 1..10) {
            kabuk("ime enable $klavyem"); kabuk("ime set $klavyem")
            cevir(UiAutomation.ROTATION_FREEZE_90)
            klavyeAc(yaziAlani()); gor(dinleniyor, true); cek("32b-yatay-klavye")
            val n = yaziAlani()
            val r = Rect().also(n::getBoundsInScreen)
            assertTrue("alan okunacak kadar yüksek olmalı: $r", r.height() >= 40 * c.resources.displayMetrics.density)
            assertTrue("odak kalmalı", n.isFocused)
            val b = Rect().also(gor(y(R.string.bitti), true)::getBoundsInScreen)
            assertTrue("$tur. tur, düğme ezilmemeli: $b", b.height() >= 48 * c.resources.displayMetrics.density)
            kabuk("input keyevent BACK"); gor(y(R.string.kopyala)); gor(y(R.string.hakkinda))
            ui.setRotation(UiAutomation.ROTATION_FREEZE_0); kabuk("ime reset"); SystemClock.sleep(1000)
        } } finally { ui.setRotation(UiAutomation.ROTATION_FREEZE_0); kabuk("ime reset"); yazdir("") }
    }

    /** Uygulama arkadayken başarısız olan kurulum, dönünce gösterilir. */
    @Test fun gf_arkadaKurulamadi() {
        simgedenAc(); icerir(y(R.string.hazir), 90)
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
        dokun(y(R.string.vazgec)); assertEquals(3, d.diller().size)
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
        gor(y(R.string.kur_hazir, "Türkçe"), sn = 90); dokun(y(R.string.kur_devam))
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
                val balon = gor(y(R.string.sesle_yaz)); cek(if (dilli) "28-balon" else "30-balon-dilsiz")
                dokun(balon)
                if (dilli) { gor(dinleniyor); assertEquals("panel görünmemeli", null, ara(y(R.string.bitti), true)) } else gor(y(R.string.klavye_dil_yok), true)
                cek(if (dilli) "29-balon-klavye" else "31-balon-klavye-dilsiz")
                if (dilli) dokun(y(R.string.iptal)) else dokun(y(R.string.klavye), true)
                SystemClock.sleep(1000)
                kabuk("input keyevent BACK"); SystemClock.sleep(500)
            }
        } finally { kabuk("settings delete secure enabled_accessibility_services"); kabuk("ime reset") }
    }

    /**
     * Android 14, klavye değişirken eski klavye için verilen gizleme isteğini bazen yenisine uygular. Baloncukla açılan
     * klavye bir kez geri gelir ve dinler; kullanıcı Geri'ye basarsa kapalı kalır.
     */
    @Test fun ka_balonGecGizleme() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        kur("tr-az", "tr"); simgedenAc()
        kabuk("ime enable $klavyem"); Balon.onayla(c, true)
        kabuk("settings put secure enabled_accessibility_services ${c.packageName}/tr.sestenmetne.Balon"); kabuk("settings put secure accessibility_enabled 1")
        fun balonla() {
            // Telefonun klavyesi de aynı nedenle açılmayabilir; baloncuk ancak o açıkken görünür.
            for (k in 1..3) { klavyeAc(yaziAlani()); if (k == 3 || runCatching { gor(y(R.string.sesle_yaz), sn = 5) }.isSuccess) break }
            dokun(gor(y(R.string.sesle_yaz)))
            val son = SystemClock.uptimeMillis() + 10_000
            while (!SesKlavyesi.acik && SystemClock.uptimeMillis() < son) SystemClock.sleep(10)
            SystemClock.sleep(700)
        }
        try {
            balonla()
            i.runOnMainSync { WindowInspector.getGlobalWindowViews().first { it.hasWindowFocus() }.windowInsetsController!!.hide(WindowInsets.Type.ime()) }
            SystemClock.sleep(1500)
            gor(dinleniyor); cek("31b-balon-geri-geldi")
            dokun(y(R.string.iptal)); SystemClock.sleep(1000)
            balonla()
            ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); SystemClock.sleep(2500)
            assertEquals("Geri'den sonra klavye kapalı kalmalı", null, ara(dinleniyor))
            assertFalse("mikrofon kapanmalı", kayitta())
        } finally { kabuk("settings delete secure enabled_accessibility_services"); kabuk("ime reset"); dilleriSil() }
    }

    /** Konuşurken baloncuk şeride açılır: yazı alana düşer, dil değişir, bitince telefonun klavyesi ve baloncuk döner. */
    @Test fun kc_balonSeridi() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        dilleriSil(); kur("tr-az", "tr"); d.ekle("az"); d.secili = "tr"; simgedenAc()
        kabuk("ime enable $klavyem"); Balon.onayla(c, true)
        kabuk("settings put secure enabled_accessibility_services ${c.packageName}/tr.sestenmetne.Balon"); kabuk("settings put secure accessibility_enabled 1")
        fun icinde(s: String) = bekle("alanda: $s") { yaziAlani().takeIf { it.text?.contains(s) == true } }
        fun ac() {
            for (k in 1..3) { klavyeAc(yaziAlani()); if (k == 3 || runCatching { gor(y(R.string.sesle_yaz), sn = 5) }.isSuccess) break }
            dokun(gor(y(R.string.sesle_yaz))); gor(dinleniyor)
        }
        try {
            ac(); bekle("kayıt başlamalı") { true.takeIf { kayitta() } }; SystemClock.sleep(1000)
            val k = Rect(); ui.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }?.getBoundsInScreen(k)
            yaz("API ${Build.VERSION.SDK_INT}: dinlerken klavye penceresi $k"); assertEquals(null, ara(y(R.string.bitti), true))
            // Emülatörün mikrofonu sessizdir; düzeyi elle ver.
            dalgaliCek("31c-serit")
            soyle("Merhaba.", "nasıl"); icinde("Merhaba. nasıl"); cek("31d-serit-yazi")
            dokun(y(R.string.konusma_dili, "Türkçe")); gor(y(R.string.konusma_dili, Diller.ad(c, "az"))); gor(dinleniyor); assertEquals("az", d.secili)
            // Şerit kenara yaslı ve ekranın içinde durur.
            val s = Rect().also(gor(y(R.string.bitti))::getBoundsInScreen); val g = c.resources.displayMetrics
            assertTrue("$s", s.right <= g.widthPixels && s.right > g.widthPixels - 20 * g.density)
            dokun(y(R.string.iptal))
            bekle("telefonun klavyesi dönmeli") { true.takeIf { !SesKlavyesi.acik } }; bekle("mikrofon kapanmalı", 5) { true.takeIf { !kayitta() } }

            // Bitince: yazı kalır, telefonun klavyesi ve baloncuk döner.
            SystemClock.sleep(1000); ac(); soyle("Bitti cümlesi.", "", son = true); icinde("Bitti cümlesi.")
            bekle("telefonun klavyesi dönmeli") { true.takeIf { !SesKlavyesi.acik } }; gor(y(R.string.sesle_yaz)); assertEquals(null, ara(dinleniyor)); cek("31f-serit-bitti")

            // Şerit her açılışta düğmelerini açar. Görünümün kendisine bakılır; test aracının gördüğü ayrıca yazılır.
            for (tur in 1..8) {
                SystemClock.sleep(1000); ac(); SystemClock.sleep(1500)
                val adlar = listOf(y(R.string.iptal), y(R.string.konusma_dili, Diller.ad(c, d.secili!!)), y(R.string.bitti))
                var acik = emptyList<Boolean>()
                i.runOnMainSync {
                    fun gez(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { gez(g.getChildAt(it)) } } ?: emptyList())
                    val s = WindowInspector.getGlobalWindowViews().first { it is KayitSeridi }
                    acik = adlar.map { a -> gez(s).first { it.contentDescription?.toString() == a }.isEnabled }
                }
                val arac = { taze: Boolean -> adlar.map { a -> dugumler(taze = taze).firstOrNull { it.contentDescription?.toString() == a }?.isEnabled } }
                yaz("API ${Build.VERSION.SDK_INT} şerit $tur. tur: gerçek $acik, önbellek ${arac(false)}, taze ${arac(true)}")
                assertEquals("$tur. tur", listOf(true, true, true), acik)
                dokun(y(R.string.iptal)); bekle("telefonun klavyesi dönmeli") { true.takeIf { !SesKlavyesi.acik } }
            }

            // Alanını koruyan uygulamada ekran dönünce kayıt sürer, şerit ekranda kalır.
            kabuk("am start -f 0x10008000 -n ${i.context.packageName}/tr.sestenmetne.AlanEkrani"); SystemClock.sleep(1500)
            ac(); cevir(UiAutomation.ROTATION_FREEZE_90); gor(dinleniyor, sn = 3); gor(y(R.string.iptal), sn = 3); gor(y(R.string.bitti), sn = 3); assertTrue(kayitta()); cek("31e-serit-yatay")
            val b = Rect().also(gor(y(R.string.bitti))::getBoundsInScreen); val boy = Rect().also { r -> ui.windows.forEach { w -> Rect().also(w::getBoundsInScreen).let(r::union) } }.bottom
            assertTrue("gezinme çizgisine binmemeli: $b / $boy", boy - b.bottom >= 40 * c.resources.displayMetrics.density)
            cevir(UiAutomation.ROTATION_FREEZE_0); gor(dinleniyor, sn = 3); assertTrue(kayitta())
            dokun(y(R.string.iptal)); bekle("telefonun klavyesi dönmeli") { true.takeIf { !SesKlavyesi.acik } }; SystemClock.sleep(1000)
            kabuk("input keyevent HOME"); SystemClock.sleep(800); simgedenAc(); SystemClock.sleep(1000)
            for (k in 1..3) { if (ara(y(R.string.sesle_yaz)) != null) break; klavyeAc(yaziAlani()); SystemClock.sleep(1500) }

            // Sessiz mikrofonla ✓: hata panelde söylenir, kullanıcı ekransız kalmaz.
            dokun(gor(y(R.string.sesle_yaz))); gor(dinleniyor); dokun(y(R.string.bitti))
            bekle("sonuç") { ara(y(R.string.konus), true) ?: ara(y(R.string.sesle_yaz)) }; assertEquals(null, ara(dinleniyor)); cek("31g-serit-sessiz")
        } finally { ui.setRotation(UiAutomation.ROTATION_FREEZE_0); kabuk("settings delete secure enabled_accessibility_services"); kabuk("ime reset"); dilleriSil() }
    }

    /** Açılırken kapanan klavyeyi sistem kendisi geri getirirse de dinleme başlar. */
    @Test fun kb_kapanipAcilinca() {
        assumeTrue(Build.VERSION.SDK_INT >= 30)
        kur("tr-az", "tr"); simgedenAc(); icerir(y(R.string.hazir), 90)
        kabuk("ime reset"); kabuk("ime enable $klavyem"); kabuk("ime set $klavyem")
        try {
            val alan = yaziAlani(); dokun(alan)
            val son = SystemClock.uptimeMillis() + 10_000
            while (!kayitta() && SystemClock.uptimeMillis() < son) SystemClock.sleep(10)
            fun ime(f: (WindowInsetsController) -> Unit) = i.runOnMainSync { f(WindowInspector.getGlobalWindowViews().first { it.hasWindowFocus() }.windowInsetsController!!) }
            ime { it.hide(WindowInsets.Type.ime()) }; SystemClock.sleep(100); ime { it.show(WindowInsets.Type.ime()) }
            SystemClock.sleep(1500)
            gor(dinleniyor, true, 5)
        } finally { kabuk("ime reset"); dilleriSil() }
    }

    @Test fun l_koyu() {
        dilleriSil(); kur("tr-az", "tr"); d.ekle("az")
        kabuk("cmd uimode night yes"); SystemClock.sleep(1500)
        try {
            simgedenAc(); icerir(y(R.string.hazir), 90); cek("40-koyu-ana-ekran")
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
                val ozet = bekle("çeviri", 90) { dugumler().firstOrNull { n -> n.packageName == c.packageName && n.className == "android.widget.TextView" && n.text?.any { it in '٠'..'٩' || it in '۰'..'۹' } == true } }
                yaz("$dil: ${ozet.text}"); cek("60-altyazi-$dil")
                dokun(y(R.string.srt)); SystemClock.sleep(500); cek("61-altyazi-$dil")
                kaydedilen.delete(); dokun(y(R.string.kaydet)); bekle("dosya") { true.takeIf { kaydedilen.length() > 0 } }
                assertEquals("ornek-ses.srt", istekler.last().getStringExtra(Intent.EXTRA_TITLE))
                val srt = kaydedilen.readText(); yaz(srt)
                assertTrue(srt, Regex("1\n00:00:0\\d,\\d{3} --> 00:00:\\d\\d,\\d{3}\n[\\s\\S]+").containsMatchIn(srt))
                assertTrue(srt, srt.none { it.isDigit() && it !in '0'..'9' })
            }
        } finally { telefonDili("tr-TR"); dilleriSil() }
    }

    /**
     * Çevirilerin görüntüleri. API 34'te 20 dilin ana ekranı ve klavyesi, altı dilin ve büyük yazının bütün ekranları;
     * öteki sürümlerde yalnızca Almanca ve Arapça. Taşan yazı bütün görüntüler alındıktan sonra bildirilir.
     */
    @Test fun o_ceviriler() {
        dilleriSil(); kur("tr-az", "tr"); d.ekle("az")
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        val tasan = ArrayList<String>()
        var ek = ""
        fun bak(ad: String) { cek("$ad-$ek"); tasanlar().forEach { tasan += "$ek $ad $it" } }

        fun anaEkran() {
            simgedenAc(); gor(y(R.string.hakkinda)); icerir("Bilim insanları"); bak("70-ana")
            fun orta(id: Int) = Rect().also(gor(y(id))::getBoundsInScreen).centerX()
            val sagdan = y(R.string.arayuz_dili) in setOf("ar", "fa")
            assertEquals("$ek: yerleşim yönü", sagdan, orta(R.string.kaydi_baslat) > orta(R.string.dosya_sec))
        }
        fun klavye() {
            alanAc(); dinlet(); bak("71-klavye"); dokun(y(R.string.iptal), true); SystemClock.sleep(500); alanKapat()
        }
        fun dilEkrani() {
            val dil = y(R.string.konusma_dili, Diller.ad(c, "tr"))
            simgedenAc(); dokun(dil); gor(y(R.string.dil_baslik)); bak("72-diller")
            dokun(y(R.string.dil_sil_adli, Diller.ad(c, "az"))); gor(y(R.string.dil_sil_soru)); bak("73-silme"); dokun(y(R.string.vazgec))
            yazdir("fr"); dokun("Français"); gor(y(R.string.kur_dosya_sec)); bak("74-adimlar")
            secilen = turkce; dokun(y(R.string.kur_dosya_sec)); gor(y(R.string.kur_taninmadi)); bak("75-yanlis-dosya")
            dokun(y(R.string.kur_baska)); gor(y(R.string.dil_baslik)); kabuk("input keyevent BACK"); gor(dil)
            i.runOnMainSync { Kurulum.sonuc = Kurulum.Sonuc("fr", "tr", null) }
            dokun(dil); gor(y(R.string.kur_silebilirsin)); bak("76-hazir"); dokun(y(R.string.kur_devam)); gor(dil)
        }
        fun balon() {
            Balon.onayla(c, false); simgedenAc()
            dokun(y(R.string.balon_kur)); gor(y(R.string.balon_kabul)); bak("77-balon-izin"); dokun(y(R.string.balon_kabul))
            gor(y(R.string.ayarlari_ac)); bak("78-balon-ac"); dokun(y(R.string.vazgec)); SystemClock.sleep(500)
            // Ayarlardan dönünce pencere kapalıdır; metindeki iki düğme sırayla ekranda bulunur.
            dokun(y(R.string.balon_kur)); gor(y(R.string.uygulama_bilgisi)); dokun(y(R.string.vazgec)); SystemClock.sleep(500)
        }
        fun hakkinda() {
            simgedenAc(); dokun(y(R.string.hakkinda)); gor(y(R.string.gizlilik)); bak("79-hakkinda")
            dokun(y(R.string.gizlilik)); icerir(if (ek.startsWith("tr")) "SestenMetne Gizlilik Politikası" else "SestenMetne Privacy Policy"); bak("80-gizlilik"); dokun(y(R.string.kapat)); SystemClock.sleep(500)
        }
        fun hiz() { simgedenAc(); dokun(y(R.string.hiz_testi)); icerir(Build.MODEL, 60); bak("81-hiz") }
        fun balonGorunur() {
            if (Build.VERSION.SDK_INT < 30) return
            Balon.onayla(c, true)
            kabuk("settings put secure enabled_accessibility_services ${c.packageName}/tr.sestenmetne.Balon"); kabuk("settings put secure accessibility_enabled 1")
            try { kabuk("am start -f 0x10008000 -n ${i.context.packageName}/tr.sestenmetne.AlanEkrani"); SystemClock.sleep(1500); klavyeAc(yaziAlani()); gor(y(R.string.sesle_yaz)); bak("82-balon") }
            finally { kabuk("settings delete secure enabled_accessibility_services"); Balon.onayla(c, false); alanKapat() }
        }
        fun hepsi() { anaEkran(); klavye(); dilEkrani(); balon(); hakkinda(); balonGorunur(); hiz() }
        fun cevir() { paylas(turkce); icerir("Bilim insanları", 60); bekle("çeviri bitmeli", 60) { ara(y(R.string.kopyala))?.takeIf { it.isEnabled } } }

        val genis = Build.VERSION.SDK_INT == 34
        try {
            val tam = if (genis) listOf("en-US", "tr-TR", "de-DE", "ar-EG", "ja-JP", "hi-IN", "ru-RU", "uk-UA", "az-AZ", "zh-CN") else listOf("de-DE", "ar-EG")
            val kisa = if (genis) listOf("fr-FR", "es-ES", "pt-BR", "it-IT", "fa-IR", "id-ID", "ko-KR", "pl-PL", "nl-NL", "vi-VN") else emptyList()
            cevir()
            for (dil in kisa) { telefonDili(dil); ek = dil; anaEkran(); klavye() }
            for (dil in tam) { telefonDili(dil); ek = dil; cevir(); hepsi() }
            if (genis) {
                kabuk("settings put system font_scale 1.3"); SystemClock.sleep(1500)
                for (dil in listOf("de-DE", "ar-EG")) { telefonDili(dil); ek = "$dil-buyuk"; simgedenAc(); gor(y(R.string.hakkinda)); SystemClock.sleep(1500); cevir(); hepsi() }
            }
        } finally {
            kabuk("settings put system font_scale 1.0"); telefonDili("tr-TR"); kabuk("ime reset")
            i.runOnMainSync { Kurulum.sonuc = null; Kurulum.hedefle(c, null) }; dilleriSil()
        }
        tasan.forEach { yaz("TAŞMA $it") }
        assertEquals(emptyList<String>(), tasan)
    }

    /** Android 13+: dil yalnızca bu uygulama için ayarlardan seçilebilir; klavye de ona uyar. */
    @Test fun p_uygulamaDili() {
        assumeTrue(Build.VERSION.SDK_INT >= 33)
        kur("tr-az", "tr")
        try {
            for (dil in listOf("id", "zh-Hans")) {
                kabuk("cmd locale set-app-locales ${c.packageName} --user 0 --locales $dil"); SystemClock.sleep(1500)
                simgedenAc(); bekle("uygulama dili") { true.takeIf { c.getString(R.string.arayuz_dili) == dil } }
                icerir(y(R.string.hazir), 90); cek("83-uygulama-dili-$dil")
                alanAc(); dinlet(); cek("84-uygulama-dili-klavye-$dil"); alanKapat()
            }
        } finally { kabuk("cmd locale set-app-locales ${c.packageName} --user 0 --locales"); SystemClock.sleep(1000); dilleriSil() }
    }

    /** Sayfaların ve mağazanın görüntüleri; yalnızca araclar/gorsel.sh ister. Sesler araclar/gorsel.sh ses ile hazırlanır. */
    @Test fun z_tanitim() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("tanitim") != null)
        class G(val etiket: String, val dil: String, val mesaj: String, val ipucu: String, val aranan: String)
        ui.grantRuntimePermission(c.packageName, android.Manifest.permission.RECORD_AUDIO)
        kabuk("settings put secure spell_checker_enabled 0")
        c.getSharedPreferences("ayar", 0).edit().putBoolean("aciklandi", true).commit()
        for (g in listOf(
            G("en-US", "en", "Where can we go with the kids this summer?", "Write a message", "festivals"),
            G("tr-TR", "tr", "Yazın çocuklarla nereye gidebiliriz?", "Mesaj yaz", "festivaller"),
        )) {
            telefonDili(g.etiket); dilleriSil()
            // Listede önce telefonun dili dursun.
            for ((ad, dil) in listOf("en-ru-uk" to "en", "tr-az" to "tr").sortedByDescending { it.second == g.dil }) kur(ad, dil)
            d.secili = g.dil
            Balon.onayla(c, true); kabuk("ime enable $klavyem")
            kabuk("settings put secure enabled_accessibility_services ${c.packageName}/tr.sestenmetne.Balon"); kabuk("settings put secure accessibility_enabled 1")
            SystemClock.sleep(2000) // baloncuk hizmeti bağlansın
            paylas(File(paketler, "tanitim-${g.dil}.wav"))
            val metin = icerir(g.aranan, 90).let { bekle("çeviri bitmeli", 60) { ara(y(R.string.kopyala))?.takeIf { it.isEnabled } }; icerir(g.aranan).text.toString() }
            yaz("tanıtım ${g.dil}: $metin"); cek("3-${g.dil}")
            dokun(y(R.string.srt)); SystemClock.sleep(500); cek("4-${g.dil}")
            dokun(y(R.string.konusma_dili, Diller.ad(c, g.dil))); gor(y(R.string.dil_eklenen)); cek("5-${g.dil}")
            // Klavyeye yazılan cümle, motorun yukarıda aynı sesten çıkardığıdır; emülatörün mikrofonu sessizdir.
            val cumle = metin.split(Regex("(?<=[.?!])\\s+")).first { g.aranan in it }
            c.startActivity(Intent().setClassName(i.context.packageName, "tr.sestenmetne.AlanEkrani").putExtra("mesaj", g.mesaj).putExtra("ipucu", g.ipucu)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); SystemClock.sleep(1500)
            klavyeAc(yaziAlani()); val balon = gor(y(R.string.sesle_yaz)); SystemClock.sleep(1500); cek("1-${g.dil}")
            dokun(balon); gor(dinleniyor); soyle(cumle, ""); dalgaliCek("2-${g.dil}")
            kabuk("settings delete secure enabled_accessibility_services"); alanKapat()
        }
    }
}
