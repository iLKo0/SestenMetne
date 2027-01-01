package tr.sestenmetne

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import android.widget.*
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Dosyadan okunan 5 saniyelik ses; [son] ise dosya bitti (ya da [hata] ile kesildi). */
private class Parca(boy: Int = 80000, val son: Boolean = false, val hata: Throwable? = null) {
    val pcm = FloatArray(boy); var n = 0; var ilerleme = -1f
}

class AnaEkran : Activity() {
    private enum class Hal { HAZIRLANIYOR, DILSIZ, BOS, KAYIT, BITIYOR, DOSYA, TEST, HATA }

    /** Motorla ilgili her iş bu tek iş parçacığında, sırayla yapılır. */
    private val isci = Executors.newSingleThreadExecutor()
    private var hal = Hal.HAZIRLANIYOR
    @Volatile private var dur = false
    /** Hazırlık ya da dil bekleyen paylaşılmış dosya. */
    private var bekleyen: Uri? = null
    /** Motorun hazırlandığı dil. */
    private var hazirDil: String? = null
    private val depo by lazy { Motor.depo(this) }
    private val dilDegisti: () -> Unit = { dilYazisi() }
    private val kurulumDegisti: () -> Unit = {
        if (Kurulum.suren == null) { kurulumSonucu(); dileBak() }
    }
    /** Son hazırlığın sırası; öncekilerin bitişi sayılmaz. */
    private var hazirlik = 0
    private var metin = ""
    private var srt = ""
    private var srtGorunur = false
    private var ad = ""
    private var koyuydu = false
    private var basikti = false
    private var diliydi: Locale? = null
    private var dilAciliyor = false
    /** Durum satırının yazısı; arayüz dili değişince yeniden okunur. */
    private var durumMetni = { "" }
    private var soluk = 0

    private lateinit var durum: TextView
    private lateinit var kayit: Button
    private lateinit var dosya: Button
    private lateinit var dilD: Button
    private lateinit var cubuk: ProgressBar
    private lateinit var alan: EditText
    private lateinit var gecici: TextView
    private lateinit var gMetin: Button
    private lateinit var gSrt: Button
    private lateinit var alt: List<Button>
    private lateinit var test: Button
    private lateinit var klavye: Button
    private var dinleyici: Dinleyici? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        ad = getString(R.string.ad_metin)
        kur(); koyuydu = gece(); basikti = basik(); diliydi = dili()
        @Suppress("DEPRECATION") if (b == null) paylasilan(intent) else bekleyen = b.getParcelable("bekleyen")
        hazirlan()
        if (b == null && dilEkraniGerek()) dilEkrani()
    }

    /** Tarayıcıdayken uygulama kapanabilir; bekleyen dosya unutulmaz. */
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putParcelable("bekleyen", bekleyen) }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i); paylasilan(i)
        // Simgeye dokunmak dil ekranını kapatır; tarayıcıdan dönen kullanıcı kaldığı yerden sürdürür.
        if (i.action == Intent.ACTION_MAIN && dilEkraniGerek()) dilEkrani()
    }

    private fun paylasilan(i: Intent) {
        if (i.action == IZIN) return requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
        if (i.action != Intent.ACTION_SEND) return
        @Suppress("DEPRECATION") val u = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: return
        when (hal) {
            Hal.BOS -> { bekleyen = u; if (hazirDil == depo.secili) bekleyeniCevir() else hazirlan() }
            Hal.HAZIRLANIYOR -> bekleyen = u
            Hal.DILSIZ, Hal.HATA -> { bekleyen = u; hazirlan() }
            else -> Toast.makeText(this, getString(R.string.mesgul), Toast.LENGTH_LONG).show()
        }
        if (hal == Hal.DILSIZ) dilEkrani()
    }

    // --- Konuşma dili ---
    /** Motoru seçili dille hazırlar; dil yoksa bekler. Dil değiştiyse bitince yeniden başlar. */
    private fun hazirlan() {
        hazirDil = null
        val no = ++hazirlik
        val dil = depo.secili ?: return (if (bekleyen != null) R.string.dil_yok_dosya else R.string.dil_yok).let { gec(Hal.DILSIZ) { getString(it) } }
        gec(Hal.HAZIRLANIYOR) { getString(R.string.hazirlaniyor) }
        arkada({ Motor.hazirla(applicationContext, dil) }, { if (no == hazirlik) if (depo.secili != dil) hazirlan() else hataGoster(it, Hal.HATA) }) {
            if (no != hazirlik) return@arkada
            if (depo.secili != dil) return@arkada hazirlan()
            hazirDil = dil
            gec(Hal.BOS) { getString(R.string.hazir) }
            if (bekleyen != null) bekleyeniCevir() else if (!getSharedPreferences("ayar", MODE_PRIVATE).getBoolean("aciklandi", false)) aciklama()
        }
    }

    private fun bekleyeniCevir() { val u = bekleyen ?: return; bekleyen = null; cevir(u) }

    /** Dil başka ekranda değiştiyse, yalnızca iş yokken, motoru yeniden hazırlar. */
    private fun dileBak() {
        if (durgun() && (hazirDil == null || hazirDil != depo.secili)) hazirlan() else dilYazisi()
    }

    private fun durgun() = hal == Hal.BOS || hal == Hal.DILSIZ || hal == Hal.HATA
    /** Dil yoksa ya da başlanmış bir indirme bekliyorsa; süren bir işi ve bekleyen dosyayı bölmeden. */
    private fun dilEkraniGerek() = (durgun() || hal == Hal.HAZIRLANIYOR) &&
        (depo.secili == null || bekleyen == null && (Kurulum.indiriliyor(this) || Kurulum.suren != null))

    /** Dil ekranı kapalıyken (uygulama arkadayken de) biten kurulumu bildirir; hatayı dil ekranı gösterir. */
    private fun kurulumSonucu() {
        val s = Kurulum.sonuc ?: return
        // Hedef yoksa dil ekranı hatayı göstermez; açılıp kapanıp durmasın.
        if (s.eklenen == null && Kurulum.hedef(this) != null) return dilEkrani()
        Kurulum.sonuc = null
        val dil = s.eklenen ?: return
        Toast.makeText(this, cumle(R.string.kur_hazir, Diller.ad(this, dil)) + "\n" + getString(R.string.kur_silebilirsin), Toast.LENGTH_LONG).show()
    }

    /** Açılırken onCreate ve onResume birlikte isteyebilir; ekran bir kez açılır. */
    private fun dilEkrani() {
        if (dilAciliyor) return
        dilAciliyor = true
        startActivity(Intent(this, DilEkrani::class.java).putExtra(DilEkrani.DOSYA, bekleyen != null))
    }
    private fun dilYazisi() { dilD.text = depo.secili?.let { cumle(R.string.konusma_dili, Diller.ad(this, it)) } ?: getString(R.string.dil_ekle_dugme) }

    /** Yatay telefon gibi alçak ekran: düğmeler tek satırda toplanır ki metne yer kalsın. */
    private fun basik() = resources.configuration.screenHeightDp < 480

    private fun dili() = resources.configuration.locales[0]

    /** Tema, ekran yüksekliği ya da arayüz dili değişince ekranı yeniden kurar; süren iş, metin ve imleç korunur. */
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if (gece() == koyuydu && basik() == basikti && dili() == diliydi) return
        koyuydu = gece(); basikti = basik(); diliydi = dili()
        if (srtGorunur) srt = alan.text.toString() else metin = alan.text.toString()
        val hataydi = durum.currentTextColor != soluk; val g = gecici.text.toString()
        val odak = alan.hasFocus(); val bas = alan.selectionStart; val son = alan.selectionEnd
        kur(); gec(hal, durumMetni); gecici.text = g
        if (odak) alan.requestFocus()
        if (bas >= 0 && son >= 0) alan.setSelection(minOf(bas, alan.length()), minOf(son, alan.length()))
        if (hataydi) durum.setTextColor(getColor(R.color.kirmizi))
    }

    /** Arka planda mikrofon kapanır; kaydı düzgünce bitir. */
    override fun onStop() { super.onStop(); if (hal == Hal.KAYIT) kaydiBitir() }
    override fun onDestroy() { dur = true; dinleyici?.iptal(); isci.shutdown(); super.onDestroy() }

    private fun <T> arkada(isle: () -> T, hata: (Throwable) -> Unit, bitince: (T) -> Unit) = isci.execute {
        val r = runCatching(isle)
        runOnUiThread { if (!isDestroyed) r.fold(bitince, hata) }
    }

    private fun hataGoster(e: Throwable, h: Hal = Hal.BOS) {
        android.util.Log.e("SestenMetne", "hata", e)
        gec(h) { hataYazisi(e) }
        durum.setTextColor(getColor(R.color.kirmizi))
    }

    // --- Mikrofon ---
    private fun kayitDugmesi() {
        when (hal) {
            Hal.KAYIT -> kaydiBitir()
            Hal.DOSYA -> { dur = true; durumMetni = { getString(R.string.durduruluyor) }; durum.text = durumMetni() }
            Hal.BOS -> if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) kaydet()
                else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            else -> {}
        }
    }

    override fun onRequestPermissionsResult(k: Int, i: Array<out String>, s: IntArray) {
        if (s.firstOrNull() == PackageManager.PERMISSION_GRANTED) { if (k == 2) klavyeKur() else if (k == 1 && hal == Hal.BOS) kaydet() }
        else hataGoster(SesHatasi(R.string.izin_verilmedi), hal)
    }

    private fun kaydiBitir() { dinleyici?.bitir(); gec(Hal.BITIYOR) { getString(R.string.kayit_bitiyor) } }

    private fun kaydet() {
        val d = Dinleyici(applicationContext,
            { v -> metin = v.getString("metin"); if (v.has("gecici")) gecici.text = v.getString("gecici"); yaz() },
            { v, sn, ms -> dinleyici = null; sonuc(v) { getString(R.string.kayit_ozet, sure(sn), yuzde(ms / 1000f / maxOf(sn, 0.1f))) } },
            { dinleyici = null; hataGoster(it) })
        try { d.basla(depo.secili ?: return hazirlan()) } catch (e: SesHatasi) { return hataGoster(e) }
        dinleyici = d
        temizle()
        ad = getString(R.string.ad_kayit) + "-" + SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ROOT).format(Date())
        gec(Hal.KAYIT) { getString(R.string.dinleniyor) }
    }

    // --- Sesli klavye ---
    private fun klavyeAcik() = getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == packageName }

    private fun balonAcik() = getSystemService(AccessibilityManager::class.java)
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any { it.resolveInfo.serviceInfo.packageName == packageName }

    private fun klavyeKur() {
        if (!Balon.onayli(this)) return aciklama()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 2)
        if (balonAcik()) return if (klavyeAcik()) erisilebilirlik() else klavyeAyari()
        // Play Store dışından kurulunca Android bu izni ayrıca kısıtlar.
        val magazadan = Build.VERSION.SDK_INT >= 30 && packageManager.getInstallSourceInfo(packageName).installingPackageName == "com.android.vending"
        val d = AlertDialog.Builder(this).setTitle(R.string.balon_ac_baslik)
            .setMessage(cumle(R.string.balon_ac, getString(R.string.balon_adi)) + if (magazadan) "" else
                "\n\n" + cumle(R.string.balon_ac_kisitli, getString(R.string.uygulama_bilgisi)))
            .setPositiveButton(R.string.ayarlari_ac) { _, _ -> erisilebilirlik() }
            .setNegativeButton(R.string.vazgec, null)
        if (!magazadan) d.setNeutralButton(R.string.uygulama_bilgisi) { _, _ -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
        d.goster()
    }

    /** Erişilebilirlik izninden önce gösterilen açıklama. Onay yalnızca düğmeyle verilir. */
    private fun aciklama() {
        getSharedPreferences("ayar", MODE_PRIVATE).edit().putBoolean("aciklandi", true).apply()
        AlertDialog.Builder(this).setTitle(R.string.balon_baslik).setCancelable(false)
            .setMessage(R.string.balon_izin)
            .setPositiveButton(R.string.balon_kabul) { _, _ -> Balon.onayla(this, true); klavyeYazisi(); klavyeKur() }
            .setNegativeButton(R.string.balon_red) { _, _ -> Balon.onayla(this, false); klavyeYazisi() }
            .goster()
    }

    // --- Hakkında ---
    private fun hakkinda() {
        AlertDialog.Builder(this).setTitle(getString(R.string.uygulama_adi) + " " + packageManager.getPackageInfo(packageName, 0).versionName)
            .setItems(arrayOf(getString(R.string.gizlilik), getString(R.string.lisanslar), getString(R.string.kaynak_kodu), getString(R.string.baloncuksuz))) { _, i ->
                when (i) {
                    0 -> metinGoster(R.string.gizlilik, if (Diller.arayuz(this).language == "tr") "gizlilik.txt" else "gizlilik-en.txt", getString(R.string.iletisim))
                    1 -> metinGoster(R.string.lisanslar, "lisanslar.txt")
                    2 -> runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.kaynak_adresi)))) }
                    3 -> if (klavyeAcik()) { alan.requestFocus(); getSystemService(InputMethodManager::class.java).showInputMethodPicker() } else klavyeAyari()
                }
            }.setPositiveButton(R.string.kapat, null).goster()
    }

    private fun metinGoster(baslik: Int, dosya: String, ek: String = "") {
        val t = TextView(this).apply {
            text = assets.open(dosya).bufferedReader().use { it.readText() } + ek
            textSize = 14f; setTextColor(getColor(R.color.yazi)); setPadding(dp(24), dp(12), dp(24), dp(12)); setTextIsSelectable(true)
        }
        AlertDialog.Builder(this).setTitle(baslik).setView(ScrollView(this).apply { addView(t) }).setPositiveButton(R.string.kapat, null).goster()
    }

    private fun erisilebilirlik() = startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    private fun klavyeAyari() {
        Toast.makeText(this, cumle(R.string.klavye_sec_don, getString(R.string.klavye_adi)), Toast.LENGTH_LONG).show()
        startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
    }

    override fun onResume() {
        super.onResume(); klavyeYazisi()
        SesKlavyesi.dilDegisti = dilDegisti; Kurulum.dinle = kurulumDegisti
        kurulumSonucu(); dileBak()
    }
    override fun onPause() {
        dilAciliyor = false
        if (SesKlavyesi.dilDegisti === dilDegisti) SesKlavyesi.dilDegisti = null
        if (Kurulum.dinle === kurulumDegisti) Kurulum.dinle = null
        super.onPause()
    }
    private fun klavyeYazisi() { klavye.text = getString(if (!balonAcik() || !Balon.onayli(this)) R.string.balon_kur else if (!klavyeAcik()) R.string.klavye_ac else R.string.balon_ayari) }

    // --- Dosya ---
    private fun dosyaSec() = try {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/*", "application/ogg")), 1)
    } catch (_: Exception) { hataGoster(SesHatasi(R.string.kur_secici_yok)) }

    override fun onActivityResult(k: Int, r: Int, d: Intent?) {
        val u = d?.data ?: return
        if (r != RESULT_OK) return
        if (k == 1 && hal == Hal.BOS) cevir(u)
        if (k == 2) try {
            contentResolver.openOutputStream(u, "wt")!!.use { it.write(alan.text.toString().toByteArray()) }
            Toast.makeText(this, R.string.kaydedildi, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) { Toast.makeText(this, R.string.kaydedilemedi, Toast.LENGTH_LONG).show() }
    }

    private fun dosyaAdi(u: Uri) = runCatching {
        contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: u.lastPathSegment?.substringAfterLast('/') ?: getString(R.string.ad_ses)

    private fun cevir(u: Uri) {
        val dil = depo.secili ?: run { bekleyen = u; return hazirlan() }
        temizle(); dur = false
        val tam = dosyaAdi(u); ad = tam.substringBeforeLast('.')
        gec(Hal.DOSYA) { cumle(R.string.cevriliyor, tam) }
        cubuk.isIndeterminate = true
        arkada({
            val bas = SystemClock.elapsedRealtime()
            val t = Motor.dosyaBasla(applicationContext, dil)
            // Ses ayrı iş parçacığında açılır; motor onu beklemez.
            val kuyruk = ArrayBlockingQueue<Parca>(8)
            val okuyan = Thread {
                val hata = runCatching {
                    var p = Parca()
                    SesOkuyucu.oku(applicationContext, u) { x, boy, ilerleme ->
                        var i = 0
                        while (i < boy) {
                            val al = minOf(boy - i, p.pcm.size - p.n)
                            x.copyInto(p.pcm, p.n, i, i + al); p.n += al; i += al
                            if (p.n == p.pcm.size) { p.ilerleme = ilerleme; kuyruk.put(p); p = Parca() }
                        }
                        !dur
                    }
                    kuyruk.put(p)
                }.exceptionOrNull()
                if (hata !is InterruptedException) try { kuyruk.put(Parca(0, true, hata)) } catch (_: InterruptedException) {}
            }.apply { start() }
            var ornek = 0L; var isMs = 0L
            try {
                while (true) {
                    val p = kuyruk.take()
                    p.hata?.let { throw it }
                    ornek += p.n
                    val bitir = p.son || dur // bir kez oku: kullanıcı araya girebilir
                    val t0 = SystemClock.elapsedRealtime()
                    val v = JSONObject(Motor.dosyaVer(t, p.pcm, p.n, bitir))
                    isMs += SystemClock.elapsedRealtime() - t0
                    if (bitir) {
                        val gecen = (SystemClock.elapsedRealtime() - bas) / 1000f; val uzun = ornek / 16000f
                        android.util.Log.i("SestenMetne", "ses $uzun sn, toplam $gecen sn, motor ${isMs / 1000f} sn")
                        val ozet: () -> String = {
                            val s = getString(R.string.dosya_ozet, sure(uzun), gecen, (uzun / maxOf(gecen, 0.01f)).roundToInt())
                            if (p.son) s else getString(R.string.durduruldu, s)
                        }
                        return@arkada v to ozet
                    }
                    runOnUiThread {
                        metin = v.getString("metin"); yaz()
                        if (p.ilerleme >= 0) { cubuk.isIndeterminate = false; cubuk.progress = (p.ilerleme * 1000).toInt() }
                    }
                }
                @Suppress("UNREACHABLE_CODE") error("")
            } finally { okuyan.interrupt(); Motor.dosyaKapat(t) }
        }, ::hataGoster) { (v, ozet) -> sonuc(v, ozet) }
    }

    private fun hizTesti() {
        val dil = depo.secili ?: return hazirlan()
        gec(Hal.TEST) { getString(R.string.hiz_olculuyor) }
        cubuk.isIndeterminate = true
        arkada({ Motor.hizTesti(applicationContext, dil) }, ::hataGoster) { l ->
            val iyi = l.minBy { it.ms }
            fun cekirdek(n: Int) = resources.getQuantityString(R.plurals.cekirdek, n, n)
            gec(Hal.BOS) {
                cumle(R.string.hiz_sonuc, Build.MODEL, iyi.kat.roundToInt()) + "\n" +
                    l.joinToString("  ") { yalit(getString(R.string.hiz_cekirdek, cekirdek(it.cekirdek), it.kat.roundToInt())) } + "\n" + getString(R.string.hiz_secilen, cekirdek(iyi.cekirdek))
            }
        }
    }

    // --- Sonuç ---
    private fun temizle() { metin = ""; srt = ""; srtGorunur = false; gecici.text = ""; yaz() }

    private fun sonuc(v: JSONObject, ozet: () -> String) {
        metin = v.getString("metin"); srt = v.getString("srt"); gecici.text = ""
        yaz()
        if (metin.isBlank()) hataGoster(SesHatasi(R.string.konusma_yok)) else gec(Hal.BOS, ozet)
    }

    private fun yaz() {
        val y = if (srtGorunur) srt else metin
        if (alan.text.toString() != y) { alan.setText(y); if (hal != Hal.BOS) alan.setSelection(alan.length()) }
        secili(gMetin, !srtGorunur); secili(gSrt, srtGorunur)
    }

    private fun goster(s: Boolean) {
        if (srtGorunur) srt = alan.text.toString() else metin = alan.text.toString() // elle düzeltmeler kalsın
        srtGorunur = s; yaz()
    }

    private fun gec(h: Hal, s: () -> String) {
        hal = h; durumMetni = s
        durum.text = s(); soluk = getColor(R.color.soluk); durum.setTextColor(soluk)
        val bos = h == Hal.BOS
        kayit.text = getString(when (h) { Hal.KAYIT, Hal.BITIYOR -> R.string.kaydi_bitir; Hal.DOSYA -> R.string.durdur; else -> R.string.kaydi_baslat })
        boya(kayit, if (h == Hal.KAYIT || h == Hal.DOSYA) R.color.kirmizi else R.color.vurgu, R.color.vurgu_yazi)
        ac(kayit, bos || h == Hal.KAYIT || h == Hal.DOSYA); ac(dosya, bos); ac(test, bos)
        ac(dilD, durgun()); dilYazisi()
        boya(dilD, if (h == Hal.DILSIZ) R.color.vurgu else R.color.yuzey, if (h == Hal.DILSIZ) R.color.vurgu_yazi else R.color.yazi, if (h == Hal.DILSIZ) R.color.vurgu else R.color.cizgi)
        val var_ = durgun() && metin.isNotBlank()
        ac(gMetin, var_); ac(gSrt, var_); alt.forEach { ac(it, var_) }
        alan.isEnabled = durgun()
        cubuk.visibility = if (h == Hal.DOSYA || h == Hal.TEST || h == Hal.HAZIRLANIYOR) View.VISIBLE else View.INVISIBLE
        val a = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        if (durgun()) window.clearFlags(a) else window.addFlags(a)
    }

    private fun kopyala() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.uygulama_adi), alan.text.toString()))
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.kopyalandi, Toast.LENGTH_SHORT).show()
    }
    private fun paylas() = startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, alan.text.toString()), null))
    private fun sakla() {
        val u = if (srtGorunur) "srt" else "txt"
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(if (srtGorunur) "application/x-subrip" else "text/plain").putExtra(Intent.EXTRA_TITLE, "$ad.$u"), 2)
    }

    // --- Görünüm ---
    private fun sure(s: Float) = if (s < 60) getString(R.string.sure_sn, s.toInt()) else getString(R.string.sure_dk, s.toInt() / 60, s.toInt() % 60)
    private fun yuzde(x: Float) = NumberFormat.getPercentInstance(dili()).format(x)
    private fun secili(b: Button, s: Boolean) { boya(b, R.color.yuzey, if (s) R.color.vurgu else R.color.yazi, if (s) R.color.vurgu else R.color.cizgi); b.isSelected = s }

    private fun kur() {
        val basik = basik()
        // Yatayda klavye açılınca düğme satırları gizlenir; yoksa yazı alanına yer kalmaz ve alan odağını yitirir.
        val satirlar = ArrayList<View>()
        val kok = object : LinearLayout(this) {
            override fun onMeasure(en: Int, boy: Int) {
                val klavyeli = basik && MeasureSpec.getSize(boy) - paddingTop - paddingBottom < dp(resources.configuration.screenHeightDp - 130)
                for (s in satirlar) s.visibility = if (klavyeli) View.GONE else View.VISIBLE
                gecici.visibility = if (klavyeli && gecici.text.isEmpty()) View.GONE else View.VISIBLE
                super.onMeasure(en, boy)
            }
        }.apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(getColor(R.color.zemin)) }
        fun ekle(v: View, ust: Int, boy: Int = -2, agirlik: Float = 0f) = kok.addView(v, LinearLayout.LayoutParams(-1, boy, agirlik).apply { topMargin = dp(ust) })
        dilD = dugme("", ::dilEkrani).apply { isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END }
        val baslik = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply { text = getString(R.string.uygulama_adi); textSize = 24f; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; typeface = Typeface.DEFAULT_BOLD; setTextColor(getColor(R.color.yazi)) }, LinearLayout.LayoutParams(0, -2, 1f))
            if (basik) addView(dilD, LinearLayout.LayoutParams(0, -2, 1f))
            addView(dugme(getString(R.string.hakkinda), ::hakkinda).apply { background = null; setTextColor(getColor(R.color.vurgu)) }, LinearLayout.LayoutParams(-2, -2))
        }
        satirlar += baslik; ekle(baslik, 0)
        kayit = dugme(getString(R.string.kaydi_baslat), ::kayitDugmesi).apply { typeface = Typeface.DEFAULT_BOLD }
        dosya = dugme(getString(R.string.dosya_sec), ::dosyaSec)
        gMetin = dugme(getString(R.string.metin)) { goster(false) }; gSrt = dugme(getString(R.string.srt)) { goster(true) }
        if (basik) satir(kayit, dosya, gMetin, gSrt).let { satirlar += it; ekle(it, 6) } else { ekle(dilD, 12); ekle(satir(kayit, dosya), 8) }
        durum = TextView(this).apply { textSize = 14f; textAlignment = View.TEXT_ALIGNMENT_VIEW_START; minLines = if (basik) 1 else 2; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        ekle(durum, 12)
        cubuk = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; isIndeterminate = true }
        ekle(cubuk, 0)
        if (!basik) ekle(satir(gMetin, gSrt), 6)
        // Yön arayüzden değil metinden gelir; harfsiz satırlar (altyazı süreleri) hep soldan sağadır.
        // Ekran dönerken ilk yerleşim eski pencere boyuyla yapılır ve alana yer kalmaz; Android, boyu sıfır olan alanın odağını alır.
        alan = object : EditText(this) {
            override fun onMeasure(en: Int, boy: Int) { super.onMeasure(en, boy); if (measuredHeight == 0) setMeasuredDimension(measuredWidth, 1) }
        }.apply {
            gravity = Gravity.TOP or Gravity.START; textSize = 17f; setTextColor(getColor(R.color.yazi)); setHintTextColor(getColor(R.color.soluk))
            hint = getString(R.string.yazi_ipucu); textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR; setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(getColor(R.color.yuzey)); setStroke(dp(1), getColor(R.color.cizgi)) }
            isVerticalScrollBarEnabled = true; isSaveEnabled = false
        }
        ekle(alan, 8, 0, 1f)
        gecici = TextView(this).apply { textSize = 16f; maxLines = 3; minLines = 1; ellipsize = android.text.TextUtils.TruncateAt.START; setTextColor(getColor(R.color.soluk)); setTypeface(null, Typeface.ITALIC) }
        ekle(gecici, 6)
        alt = listOf(dugme(getString(R.string.kopyala), ::kopyala), dugme(getString(R.string.paylas), ::paylas), dugme(getString(R.string.kaydet), ::sakla))
        test = dugme(getString(R.string.hiz_testi), ::hizTesti)
        klavye = dugme("", ::klavyeKur); klavyeYazisi()
        if (basik) satir(*alt.toTypedArray(), klavye, test).let { satirlar += it; ekle(it, 6) } else { ekle(satir(*alt.toTypedArray()), 6); ekle(satir(klavye, test), 8) }
        ekraniKur(kok)
        yaz()
    }

    companion object {
        /** Sesli klavyenin mikrofon izni istemek için kullandığı eylem. */
        const val IZIN = "tr.sestenmetne.IZIN"
    }
}
