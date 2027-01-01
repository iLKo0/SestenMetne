package tr.sestenmetne

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import android.window.OnBackInvokedDispatcher
import java.io.IOException
import java.text.Collator
import java.text.NumberFormat

/**
 * Konuşma dillerini ekler, seçer ve siler. Uygulamanın internet izni olmadığı için dil dosyasını tarayıcı indirir,
 * kullanıcı buradan seçer. Nerede kalındığı [Kurulum]'dadır; ekran her açılışta oradan çizilir.
 */
class DilEkrani : Activity() {
    private class Dil(val kod: String, val kendi: String, val ad: String)

    private val depo by lazy { Motor.depo(this) }
    private val diller by lazy {
        val sira = Collator.getInstance(Diller.arayuz(this))
        Diller.hepsi.map { Dil(it, Diller.kendiAdi(it), Diller.ad(this, it)) }.sortedWith { a, b -> sira.compare(a.ad, b.ad) }
    }
    private val dinleyen: () -> Unit = { ciz() }

    /** Şu an çizili ekran; ilerleme değişince baştan kurulmaz. */
    private var ekran = ""
    private var sorgu = ""
    private var yer = 0
    private var tarayiciYok = false
    private var secici = false
    private var soru: AlertDialog? = null

    private var liste: ListView? = null
    private lateinit var satirlar: List<Any>
    private lateinit var bilgi: TextView
    private lateinit var durum: TextView
    private lateinit var cubuk: ProgressBar
    /** İlerleme çubuğu ve Vazgeç; yalnızca kurulum sürerken görünür. */
    private lateinit var suruyor: View
    private lateinit var indir: Button
    private lateinit var sec: Button
    private lateinit var baska: Button

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        b?.let { sorgu = it.getString("sorgu", ""); yer = it.getInt("yer"); tarayiciYok = it.getBoolean("tarayici") }
        // Android 16'dan başlayarak geri tuşu onBackPressed'i çağırmaz.
        if (Build.VERSION.SDK_INT >= 36) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::geri)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); intent = i }

    override fun onSaveInstanceState(b: Bundle) {
        super.onSaveInstanceState(b)
        b.putString("sorgu", sorgu); b.putInt("yer", liste?.firstVisiblePosition ?: 0); b.putBoolean("tarayici", tarayiciYok)
    }

    override fun onResume() {
        super.onResume()
        // Kurulum bittiği anda süreç kapandıysa hedef geride kalmıştır.
        if (Kurulum.suren == null && Kurulum.hedef(this)?.let(depo::paket) != null) Kurulum.hedefle(this, null)
        Kurulum.dinle = dinleyen
        ciz()
    }

    override fun onPause() { if (Kurulum.dinle === dinleyen) Kurulum.dinle = null; super.onPause() }
    override fun onDestroy() { soru?.dismiss(); super.onDestroy() }

    @SuppressLint("GestureBackNavigation") // Android 16 için onCreate'te ayrıca kayıt var.
    @Deprecated("Android 15 ve öncesi") override fun onBackPressed() = geri()

    private fun geri() {
        when {
            Kurulum.suren != null -> finish() // kurulum arkada sürer
            Kurulum.sonuc?.eklenen != null -> { Kurulum.sonuc = null; finish() }
            Kurulum.hedef(this) != null -> vazgec()
            else -> finish()
        }
    }

    private fun vazgec() { Kurulum.hedefle(this, null); Kurulum.sonuc = null; tarayiciYok = false; ciz() }

    private fun ciz() {
        val s = Kurulum.sonuc
        val h = Kurulum.suren ?: Kurulum.hedef(this)
        if (s?.eklenen != null) ciz("hazir ${s.eklenen}") { hazirEkrani(s, s.eklenen) }
        else if (h != null) { ciz("kur $h") { kurEkrani(h) }; kurYenile() }
        else { ciz("liste") { listeEkrani() }; listele() }
    }

    private fun ciz(ad: String, kur: () -> Unit) {
        if (ekran == ad) return
        currentFocus?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }
        ekran = ad; liste = null; kur()
    }

    // --- Dil listesi ---
    private fun listeEkrani() {
        val kok = dikey().apply { setBackgroundColor(getColor(R.color.zemin)); clipToPadding = false }
        kok.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(yazi(getString(R.string.dil_baslik), 24f, R.color.yazi, true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(dugme(getString(R.string.kapat), ::geri).apply { background = null; setTextColor(getColor(R.color.vurgu)) }, LinearLayout.LayoutParams(-2, -2))
        })
        bilgi = yazi("", 15f, R.color.soluk)
        kok.addView(bilgi, bosluklu(6))
        kok.addView(EditText(this).apply {
            hint = getString(R.string.dil_ara); textSize = 16f; setTextColor(getColor(R.color.yazi)); setHintTextColor(getColor(R.color.soluk))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            minHeight = dp(48); setPadding(dp(14), dp(8), dp(14), dp(8)); isSaveEnabled = false
            background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(getColor(R.color.yuzey)); setStroke(dp(1), getColor(R.color.cizgi)) }
            setText(sorgu); setSelection(sorgu.length)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable) { sorgu = s.toString(); listele(); liste?.setSelection(0) }
            })
        }, bosluklu(12))
        liste = ListView(this).apply {
            divider = null; itemsCanFocus = true
            // Kaydırma çubuğu yazıların üstüne değil kenar boşluğuna gelir.
            scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY; setPaddingRelative(0, 0, dp(12), 0)
            setOnItemClickListener { _, _, i, _ -> (satirlar[i] as? Dil)?.let(::ekle) }
        }
        kok.addView(liste, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8); marginEnd = -dp(12) })
        ekraniKur(kok)
    }

    private fun listele() {
        val l = liste ?: return
        val eklenen = depo.diller(); val secili = depo.secili
        bilgi.text = listOfNotNull(
            if (eklenen.isEmpty()) getString(R.string.dil_ilk) else null,
            if (eklenen.isEmpty() && intent.getBooleanExtra(DOSYA, false)) getString(R.string.dil_dosya_bekliyor) else null).joinToString("\n")
        bilgi.visibility = if (bilgi.text.isEmpty()) View.GONE else View.VISIBLE
        val bulunan = diller.filter { Diller.uyar(sorgu, it.kod, it.kendi, it.ad) }
        val (ekli, diger) = bulunan.partition { it.kod in eklenen }
        val telefon = Diller.telefon(Resources.getSystem().configuration.locales[0])
        satirlar = if (sorgu.isNotBlank()) (ekli + diger).ifEmpty { listOf(getString(R.string.dil_bulunamadi)) } else buildList<Any> {
            if (ekli.isNotEmpty()) { add(getString(R.string.dil_eklenen)); addAll(ekli) }
            diger.find { it.kod == telefon }?.let { add(getString(R.string.dil_onerilen)); add(it) }
            add(getString(R.string.dil_tumu)); addAll(diger.filter { it.kod != telefon })
        }
        l.adapter ?: run { l.adapter = Satirlar(); l.setSelection(yer) }
        (l.adapter as Satirlar).yenile(eklenen, secili)
    }

    private inner class Satirlar : BaseAdapter() {
        private var eklenen = emptyList<String>()
        private var secili: String? = null
        fun yenile(e: List<String>, s: String?) { eklenen = e; secili = s; notifyDataSetChanged() }

        override fun getCount() = satirlar.size
        override fun getItem(i: Int) = satirlar[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun isEnabled(i: Int) = satirlar[i] is Dil

        // Satır azdır; görünümler yeniden kullanılmaz.
        override fun getView(i: Int, eski: View?, grup: ViewGroup): View {
            val d = satirlar[i] as? Dil ?: return yazi(satirlar[i] as String, 14f, R.color.vurgu, true).apply {
                setPadding(0, dp(16), 0, dp(4)); isAccessibilityHeading = sorgu.isBlank()
            }
            return LinearLayout(this@DilEkrani).apply {
                gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(60); setPadding(0, dp(6), 0, dp(6))
                addView(dikey().apply {
                    addView(yazi(d.kendi, 17f, R.color.yazi))
                    if (d.ad != d.kendi) addView(yazi(d.ad, 14f, R.color.soluk))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                fun son(v: View) = addView(v, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
                if (d.kod in eklenen) {
                    if (d.kod == secili) son(yazi(getString(R.string.dil_secili), 15f, R.color.vurgu, true))
                    else son(dugme(getString(R.string.dil_sec)) { secVeKapat(d) }.apply { setPadding(dp(16), 0, dp(16), 0); contentDescription = cumle(R.string.dil_sec_adli, d.ad) })
                    son(dugme(getString(R.string.dil_sil)) { silSor(d) }.apply {
                        setPadding(dp(16), 0, dp(16), 0); setTextColor(getColor(R.color.kirmizi)); contentDescription = cumle(R.string.dil_sil_adli, d.ad)
                    })
                } else son(if (depo.paket(d.kod) != null) yazi(getString(R.string.dil_ekle), 15f, R.color.vurgu, true)
                    else yazi(boyut(d.kod), 14f, R.color.soluk))
            }
        }
    }

    private fun boyut(kod: String) = Formatter.formatShortFileSize(this, Paketler.dilIcin(kod)!!.boyut)
    private fun bildir(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun secVeKapat(d: Dil) = try { depo.secili = d.kod; finish() } catch (_: IOException) { bildir(getString(R.string.dil_kaydedilemedi)) }

    /** Paketi kuruluysa dili hemen ekler, değilse indirme adımlarını açar. */
    private fun ekle(d: Dil) {
        if (depo.paket(d.kod) == null) { Kurulum.sonuc = null; tarayiciYok = false; Kurulum.hedefle(this, d.kod); return ciz() }
        try { depo.ekle(d.kod); depo.secili = d.kod } catch (_: Exception) { bildir(getString(R.string.dil_kaydedilemedi)) }
        listele(); liste?.setSelection(0)
    }

    private fun silSor(d: Dil) {
        soru?.dismiss()
        soru = AlertDialog.Builder(this).setTitle(R.string.dil_sil_soru)
            .setMessage(cumle(if (depo.silinecek(d.kod).isEmpty()) R.string.dil_sil_liste else R.string.dil_sil_paket, d.ad))
            .setPositiveButton(R.string.dil_sil) { _, _ -> if (!depo.kaldir(d.kod)) bildir(cumle(R.string.dil_silinemedi, d.ad)); listele() }
            .setNegativeButton(R.string.vazgec, null).goster()
    }

    // --- İndirme ve kurma ---
    private fun kurEkrani(kod: String) {
        val p = Paketler.dilIcin(kod)!!
        val k = dikey()
        baslik(k, Diller.kendiAdi(kod), Diller.ad(this, kod))
        k.addView(yazi(getString(R.string.kur_aciklama), 15f, R.color.soluk), bosluklu(14))
        k.addView(yazi(getString(R.string.kur_adim1, boyut(kod)), 16f, R.color.yazi), bosluklu(22))
        indir = dugme(getString(R.string.kur_indir)) { indir(p) }
        k.addView(indir, bosluklu(8))
        k.addView(yazi(cumle(R.string.kur_adim2, Paketler.adres(p).substringAfterLast('/')), 16f, R.color.yazi), bosluklu(22))
        sec = dugme(getString(R.string.kur_dosya_sec), ::dosyaSec)
        k.addView(sec, bosluklu(8))
        durum = yazi("", 15f, R.color.soluk).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE; setTextIsSelectable(true) }
        k.addView(durum, bosluklu(18))
        cubuk = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        suruyor = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(cubuk, LinearLayout.LayoutParams(0, -2, 1f))
            addView(dugme(getString(R.string.vazgec)) { Kurulum.iptal(this@DilEkrani) }.apply { setPadding(dp(16), 0, dp(16), 0) }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(12) })
        }
        k.addView(suruyor, bosluklu(4))
        baska = dugme(getString(R.string.kur_baska), ::vazgec).apply { background = null; setTextColor(getColor(R.color.vurgu)) }
        k.addView(baska, bosluklu(14))
        kaydirilir(k)
    }

    private fun kurYenile() {
        val surer = Kurulum.suren != null; val indi = Kurulum.indiriliyor(this)
        // Sıradaki adımın düğmesi öne çıkar.
        val (one, geri) = if (indi) sec to indir else indir to sec
        boya(one, R.color.vurgu, R.color.vurgu_yazi); boya(geri, R.color.yuzey, R.color.yazi, R.color.cizgi)
        for (b in listOf(indir, sec, baska)) ac(b, !surer)
        suruyor.visibility = if (surer) View.VISIBLE else View.INVISIBLE; cubuk.progress = Kurulum.yuzde
        val hata = when {
            surer -> null
            tarayiciYok -> getString(R.string.kur_tarayici_yok, Paketler.adres(Paketler.dilIcin(Kurulum.hedef(this)!!)!!))
            else -> when (Kurulum.sonuc?.neden) {
                Neden.TANINMADI -> getString(R.string.kur_taninmadi)
                Neden.OKUNAMADI -> getString(R.string.kur_okunamadi)
                Neden.YER_YOK -> getString(R.string.kur_yer_yok)
                null -> null
            }
        }
        durum.text = if (surer) getString(R.string.kur_suruyor, NumberFormat.getPercentInstance(resources.configuration.locales[0]).format(Kurulum.yuzde / 100.0)) else hata.orEmpty()
        durum.setTextColor(getColor(if (hata != null) R.color.kirmizi else R.color.soluk))
    }

    private fun indir(p: Paket) {
        Kurulum.sonuc = null
        tarayiciYok = try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Paketler.adres(p)))); Kurulum.indirmeBasladi(this); false } catch (_: Exception) { true }
        ciz()
    }

    private fun dosyaSec() {
        if (secici || Kurulum.suren != null) return
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1)
            secici = true
        } catch (_: Exception) { bildir(getString(R.string.kur_secici_yok)) }
    }

    override fun onActivityResult(k: Int, r: Int, d: Intent?) {
        secici = false
        val u = d?.data ?: return
        val h = Kurulum.hedef(this) ?: return
        if (k != 1 || r != RESULT_OK) return
        tarayiciYok = false
        Kurulum.basla(this, u, h); ciz()
    }

    private fun hazirEkrani(s: Kurulum.Sonuc, eklenen: String) {
        val k = dikey()
        baslik(k, cumle(R.string.kur_hazir, Diller.ad(this, eklenen)), null)
        if (eklenen != s.istenen) k.addView(yazi(cumle(R.string.kur_baska_dil, Diller.ad(this, s.istenen), Diller.ad(this, eklenen)), 16f, R.color.yazi), bosluklu(14))
        k.addView(yazi(getString(R.string.kur_silebilirsin), 16f, R.color.yazi), bosluklu(14))
        k.addView(dugme(getString(R.string.kur_devam)) { Kurulum.sonuc = null; finish() }.apply { boya(this, R.color.vurgu, R.color.vurgu_yazi) }, bosluklu(24))
        k.addView(dugme(getString(R.string.kur_bir_dil_daha)) { Kurulum.sonuc = null; sorgu = ""; ciz() }, bosluklu(10))
        kaydirilir(k)
    }

    // --- Görünüm ---
    private fun dikey() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun bosluklu(ust: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(ust) }

    /** Yazı hangi yönde olursa olsun ekranın başlangıç kenarına yaslanır. */
    private fun yazi(s: String, boy: Float, renk: Int, kalin: Boolean = false) = TextView(this).apply {
        text = s; textSize = boy; setTextColor(getColor(renk)); textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        if (kalin) typeface = Typeface.DEFAULT_BOLD
    }

    private fun baslik(k: LinearLayout, ust: String, alt: String?) {
        k.addView(yazi(ust, 24f, R.color.yazi, true))
        if (alt != null && alt != ust) k.addView(yazi(alt, 16f, R.color.soluk))
    }

    private fun kaydirilir(k: View) = ekraniKur(ScrollView(this).apply { setBackgroundColor(getColor(R.color.zemin)); clipToPadding = false; scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY; addView(k) })

    companion object {
        /** Dil eklenince çevrilecek bir dosya bekliyorsa true (Intent eki). */
        const val DOSYA = "dosya"
    }
}
