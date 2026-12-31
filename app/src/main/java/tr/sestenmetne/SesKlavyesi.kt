package tr.sestenmetne

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.io.IOException

/**
 * Sesli klavye: seçilince dinlemeye başlar, söylenenleri bulunulan alana yazar, "Bitti" ile
 * önceki klavyeye döner. Android bu hizmeti yalnızca kullanıcı bu klavyeye geçince oluşturur;
 * kendiliğinden başlama bu yüzden hizmet başına bir kezdir.
 */
class SesKlavyesi : InputMethodService() {
    private var dinleyici: Dinleyici? = null
    private var ilk = true
    private var bitiyor = false
    private var yazilan = KlavyeMetni(null)
    private var geciciVar = false
    private val saat = Handler(Looper.getMainLooper())
    private val depo by lazy { Motor.depo(this) }
    /** Dil değişti, önceki mikrofonun kapanması bekleniyor. */
    private var gecis = false
    private val sessizlik = Runnable { if (dinleyici != null && !bitiyor) bitir() }

    private lateinit var durum: TextView
    private lateinit var dilD: Button
    private lateinit var sol: Button
    private lateinit var sag: Button

    override fun onCreateInputView(): View {
        val dp = { x: Int -> (x * resources.displayMetrics.density).toInt() }
        val dugme = { Button(this).apply { isAllCaps = false; textSize = 17f; stateListAnimator = null; minHeight = dp(56); typeface = Typeface.DEFAULT_BOLD } }
        durum = TextView(this).apply {
            textSize = 17f; gravity = Gravity.CENTER; minLines = 2; maxLines = 2; ellipsize = TextUtils.TruncateAt.START
            setTextColor(getColor(R.color.yazi)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        dilD = dugme().apply { textSize = 15f; minHeight = dp(48); minimumHeight = dp(48); typeface = Typeface.DEFAULT; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }
        sol = dugme(); sag = dugme()
        if (Build.VERSION.SDK_INT >= 30) {
            val koyu = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS.let { window.window?.insetsController?.setSystemBarsAppearance(if (koyu) 0 else it, it) }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.zemin))
            addView(dilD, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            addView(durum, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
            addView(LinearLayout(context).apply {
                addView(sol, LinearLayout.LayoutParams(0, -2, 1f))
                addView(sag, LinearLayout.LayoutParams(0, -2, 2f).apply { marginStart = dp(10) })
            }, LinearLayout.LayoutParams(-1, -2))
            setPadding(dp(16), dp(18), dp(16), dp(18))
            setOnApplyWindowInsetsListener { v, i ->
                val alt = if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars()).bottom else @Suppress("DEPRECATION") i.systemWindowInsetBottom
                v.setPadding(dp(16), dp(18), dp(16), dp(18) + alt); i
            }
        }
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(e: EditorInfo, yeniden: Boolean) {
        super.onStartInputView(e, yeniden)
        // Ekran dönünce görünümler dinleme sürerken yeniden kurulur; boş kalmasınlar.
        if (dinleyici != null || gecis) return dinlemeYazisi()
        dilYazisi()
        if (sifreMi(e)) { ilk = false; return bekle("Şifre alanında sesli yazma kapalı.", tekrar = false) }
        if (depo.secili == null) return dilsiz()
        if (ilk) { ilk = false; dinle() } else bekle("Konuşmak için dokun")
    }

    /** Android 12'den beri tema değişince görünümleri sistem değil biz yenileriz (klavye.xml, configChanges). */
    override fun onConfigurationChanged(c: Configuration) {
        val eski = if (::durum.isInitialized) durum.currentTextColor else return super.onConfigurationChanged(c)
        super.onConfigurationChanged(c)
        if (Build.VERSION.SDK_INT < 31 || getColor(R.color.yazi) == eski || durum.currentTextColor != eski) return
        setInputView(onCreateInputView())
        if (isInputViewShown) onStartInputView(currentInputEditorInfo, true)
    }

    override fun onFinishInputView(b: Boolean) { birak(); super.onFinishInputView(b) }
    override fun onCreate() { super.onCreate(); acik = true }
    override fun onDestroy() { acik = false; birak(); super.onDestroy() }

    companion object {
        /** Şu an seçili klavye bu mu? Baloncuk buna göre gizlenir. */
        @Volatile var acik = false
            private set
        /** Baloncuğa dokunulduğunda seçili olan klavye. */
        @Volatile var onceki: String? = null
        /** Konuşma dili klavyeden değişince ana ekran çağrılır. */
        var dilDegisti: (() -> Unit)? = null
    }

    private fun sifreMi(e: EditorInfo): Boolean {
        val v = e.inputType and InputType.TYPE_MASK_VARIATION
        return when (e.inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> v == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    // --- Görünüm ---
    private fun boya(b: Button, yazi: String, zemin: Int, renk: Int, f: () -> Unit) {
        val d = resources.displayMetrics.density
        b.text = yazi; b.setTextColor(getColor(renk)); b.setOnClickListener { f() }; b.isEnabled = true; b.alpha = 1f
        b.background = GradientDrawable().apply { cornerRadius = 12 * d; setColor(getColor(zemin)); setStroke(d.toInt(), getColor(if (zemin == R.color.yuzey) R.color.cizgi else zemin)) }
    }

    private fun bekle(s: String, tekrar: Boolean = true) {
        durum.text = s
        dilYazisi()
        boya(sol, "Klavye", R.color.yuzey, R.color.yazi, ::klavyeyeDon)
        boya(sag, "Konuş", R.color.vurgu, R.color.vurgu_yazi, ::dinle)
        if (!tekrar) ac(sag, false)
    }

    // --- Konuşma dili ---
    /** Birden çok dil eklenmişse seçili dili gösterir; dokununca sıradakine geçilir. */
    private fun dilYazisi() {
        val diller = depo.diller()
        dilD.visibility = if (diller.size > 1) View.VISIBLE else View.GONE
        if (diller.size > 1) boya(dilD, getString(R.string.konusma_dili, Diller.ad(this, depo.secili!!)), R.color.yuzey, R.color.vurgu, ::siradakiDil)
    }

    private fun siradakiDil() {
        val diller = depo.diller()
        if (diller.size < 2 || bitiyor) return dilYazisi()
        val dil = diller[(diller.indexOf(depo.secili) + 1) % diller.size]
        try { depo.secili = dil } catch (_: IOException) { durum.text = getString(R.string.dil_kaydedilemedi); return }
        dilYazisi(); dilDegisti?.invoke()
        if (dinleyici == null) return
        // Yazılanlar kalır; yeni dinleme, mikrofon boşalınca başlar.
        birak { if (gecis) { gecis = false; dinle() } }
        gecis = true
        dinlemeYazisi()
    }

    private fun dilsiz() {
        bekle(getString(R.string.klavye_dil_yok_aciklama))
        dilD.visibility = View.GONE
        boya(sag, getString(R.string.klavye_dil_yok), R.color.vurgu, R.color.vurgu_yazi) {
            startActivity(Intent(this, DilEkrani::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Önceki klavyeye döner; yoksa seçim listesini açar. */
    private fun klavyeyeDon() {
        // Android'in "önceki klavye" kaydı, klavyenin dili değişince başka klavyeye gidebiliyor; önce bizim kaydımız.
        val m = getSystemService(InputMethodManager::class.java)
        val id = onceki?.takeIf { o -> m.enabledInputMethodList.any { it.id == o && it.packageName != packageName } }
        if (id != null && runCatching { switchInputMethod(id) }.isSuccess) return
        if (!switchToPreviousInputMethod()) m.showInputMethodPicker()
    }

    // --- Dinleme ---
    private fun dinle() {
        if (dinleyici != null) return
        gecis = false
        val dil = depo.secili ?: return dilsiz()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            bekle("Mikrofon izni gerekiyor.")
            boya(sag, "İzin ver", R.color.vurgu, R.color.vurgu_yazi) {
                startActivity(Intent(this, AnaEkran::class.java).setAction(AnaEkran.IZIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        geciciVar = false; bitiyor = false
        yazilan = KlavyeMetni(currentInputConnection?.getTextBeforeCursor(1, 0)?.lastOrNull())
        val d = Dinleyici(applicationContext, { yaz(it, false) }, { v, _, _ -> yaz(v, true) }, { dinleyici = null; bitiyor = false; alan { finishComposingText() }; bekle((it as? SesHatasi)?.message ?: "Ses tanıma başlatılamadı.") })
        try { d.basla(dil) } catch (e: SesHatasi) { return bekle(e.message!!) }
        dinleyici = d
        dinlemeYazisi()
        sessizlikSay()
    }

    /** Dinlerken, bitirirken ve dil değişirken görünen yazılar ve düğmeler. */
    private fun dinlemeYazisi() {
        durum.text = if (gecis) getString(R.string.klavye_dil_degisiyor) else if (bitiyor) "Yazılıyor" else "Dinleniyor, konuşabilirsin"
        dilYazisi()
        boya(sol, "İptal", R.color.yuzey, R.color.yazi, ::vazgec)
        boya(sag, "Bitti", R.color.kirmizi, R.color.vurgu_yazi, ::bitir)
        if (gecis || bitiyor) ac(sag, false)
        if (bitiyor) ac(dilD, false)
    }

    /** 30 sn yeni söz gelmezse kayıt kendiliğinden biter. */
    private fun sessizlikSay() { saat.removeCallbacks(sessizlik); saat.postDelayed(sessizlik, 30_000) }

    private fun bitir() {
        bitiyor = true; dinleyici?.bitir()
        dinlemeYazisi()
    }

    /** Dinlemeyi hemen keser; o ana kadar yazılanlar alanda kalır. */
    private fun birak(kapaninca: (() -> Unit)? = null) {
        saat.removeCallbacks(sessizlik); gecis = false
        val d = dinleyici ?: return
        dinleyici = null; bitiyor = false; d.iptal(kapaninca); alan { finishComposingText() }
    }

    /** Bu kayıtta yazılanları alandan siler. */
    private fun vazgec() {
        saat.removeCallbacks(sessizlik); gecis = false
        dinleyici?.iptal(); dinleyici = null; bitiyor = false
        alan {
            if (geciciVar) commitText("", 1)
            val eklenen = yazilan.eklenen
            if (eklenen.isNotEmpty() && getTextBeforeCursor(eklenen.length, 0)?.toString() == eklenen) deleteSurroundingText(eklenen.length, 0)
        }
        klavyeyeDon()
    }

    private fun alan(f: android.view.inputmethod.InputConnection.() -> Unit) {
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit(); try { ic.f() } finally { ic.endBatchEdit() }
    }

    private fun yaz(v: JSONObject, son: Boolean) {
        if (dinleyici == null) return
        val ic = currentInputConnection
        // Mesaj gönderildiyse alan boşalır; aynı sözleri yeniden yazma.
        if (ic != null && (yazilan.eklenen.isNotEmpty() || geciciVar) && ic.getTextBeforeCursor(1, 0)?.length == 0 && ic.getTextAfterCursor(1, 0)?.length == 0) {
            geciciVar = false; birak(); return bekle("Konuşmak için dokun")
        }
        val duz = v.getString("duz")
        val yeniVar = yazilan.yeniMi(duz)
        val gecici = if (son) "" else v.optString("gecici")
        alan {
            // Alan yoksa buraya gelinmez; söz bir sonrakine kalır.
            val yeni = yazilan.kesinlesen(duz, v.getBoolean("duzBitisik"))
            if (yeni.isNotEmpty()) { commitText(yeni, 1); geciciVar = false }
            if (gecici.isNotBlank()) {
                setComposingText(yazilan.gecici(gecici, v.getBoolean("bitisik")), 1); geciciVar = true
            } else if (geciciVar && (son || v.has("gecici"))) { commitText("", 1); geciciVar = false }
        }
        if (yeniVar || gecici.isNotBlank()) sessizlikSay()
        if (son) {
            saat.removeCallbacks(sessizlik); dinleyici = null; bitiyor = false
            if (duz.isBlank()) bekle("Konuşma anlaşılamadı.") else klavyeyeDon()
        }
    }
}
