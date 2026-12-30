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

/**
 * Sesli klavye: seçilince dinlemeye başlar, söylenenleri bulunulan alana yazar, "Bitti" ile
 * önceki klavyeye döner. Android bu hizmeti yalnızca kullanıcı bu klavyeye geçince oluşturur;
 * kendiliğinden başlama bu yüzden hizmet başına bir kezdir.
 */
class SesKlavyesi : InputMethodService() {
    private var dinleyici: Dinleyici? = null
    private var ilk = true
    private var bitiyor = false
    /** Bu kayıtta alana kesin yazılan metin ve motorun kesin metninin yazılan kısmı. */
    private var eklenen = ""
    private var kesin = ""
    private var geciciVar = false
    private var bosluk = ""
    private val saat = Handler(Looper.getMainLooper())
    private val sessizlik = Runnable { if (dinleyici != null && !bitiyor) bitir() }

    private lateinit var durum: TextView
    private lateinit var sol: Button
    private lateinit var sag: Button

    override fun onCreateInputView(): View {
        val dp = { x: Int -> (x * resources.displayMetrics.density).toInt() }
        val dugme = { Button(this).apply { isAllCaps = false; textSize = 17f; stateListAnimator = null; minHeight = dp(56); typeface = Typeface.DEFAULT_BOLD } }
        durum = TextView(this).apply {
            textSize = 17f; gravity = Gravity.CENTER; minLines = 2; maxLines = 2; ellipsize = TextUtils.TruncateAt.START
            setTextColor(getColor(R.color.yazi)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        sol = dugme(); sag = dugme()
        if (Build.VERSION.SDK_INT >= 30) {
            val koyu = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS.let { window.window?.insetsController?.setSystemBarsAppearance(if (koyu) 0 else it, it) }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.zemin))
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
        if (dinleyici != null) return
        if (sifreMi(e)) { ilk = false; return bekle("Şifre alanında sesli yazma kapalı.", tekrar = false) }
        if (ilk) { ilk = false; dinle() } else bekle("Konuşmak için dokun")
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
        boya(sol, "Klavye", R.color.yuzey, R.color.yazi, ::klavyeyeDon)
        boya(sag, "Konuş", R.color.vurgu, R.color.vurgu_yazi, ::dinle)
        if (!tekrar) { sag.isEnabled = false; sag.alpha = .45f }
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
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            bekle("Mikrofon izni gerekiyor.")
            boya(sag, "İzin ver", R.color.vurgu, R.color.vurgu_yazi) {
                startActivity(Intent(this, AnaEkran::class.java).setAction(AnaEkran.IZIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        eklenen = ""; kesin = ""; geciciVar = false; bitiyor = false
        val once = currentInputConnection?.getTextBeforeCursor(1, 0)
        bosluk = if (once.isNullOrEmpty() || once.last().isWhitespace()) "" else " "
        val d = Dinleyici(applicationContext, { yaz(it, false) }, { v, _, _ -> yaz(v, true) }, { dinleyici = null; bitiyor = false; alan { finishComposingText() }; bekle((it as? SesHatasi)?.message ?: "Ses tanıma başlatılamadı.") })
        try { d.basla() } catch (e: SesHatasi) { return bekle(e.message!!) }
        dinleyici = d
        durum.text = "Dinleniyor, konuşabilirsin"
        boya(sol, "İptal", R.color.yuzey, R.color.yazi, ::vazgec)
        boya(sag, "Bitti", R.color.kirmizi, R.color.vurgu_yazi, ::bitir)
        sessizlikSay()
    }

    /** 30 sn yeni söz gelmezse kayıt kendiliğinden biter. */
    private fun sessizlikSay() { saat.removeCallbacks(sessizlik); saat.postDelayed(sessizlik, 30_000) }

    private fun bitir() {
        bitiyor = true; dinleyici?.bitir()
        durum.text = "Yazılıyor"; sag.isEnabled = false; sag.alpha = .45f
    }

    /** Dinlemeyi hemen keser; o ana kadar yazılanlar alanda kalır. */
    private fun birak() {
        saat.removeCallbacks(sessizlik)
        val d = dinleyici ?: return
        dinleyici = null; bitiyor = false; d.iptal(); alan { finishComposingText() }
    }

    /** Bu kayıtta yazılanları alandan siler. */
    private fun vazgec() {
        saat.removeCallbacks(sessizlik)
        dinleyici?.iptal(); dinleyici = null; bitiyor = false
        alan {
            if (geciciVar) commitText("", 1)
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
        if (ic != null && (eklenen.isNotEmpty() || geciciVar) && ic.getTextBeforeCursor(1, 0)?.length == 0 && ic.getTextAfterCursor(1, 0)?.length == 0) {
            geciciVar = false; birak(); return bekle("Konuşmak için dokun")
        }
        val duz = v.getString("duz")
        val yeni = duz.removePrefix(kesin)
        val gecici = if (son) "" else v.optString("gecici")
        alan {
            if (yeni.isNotEmpty()) {
                val s = if (kesin.isEmpty()) bosluk + yeni else yeni
                commitText(s, 1); eklenen += s; kesin = duz; geciciVar = false
            }
            if (gecici.isNotBlank()) {
                setComposingText((if (kesin.isEmpty()) bosluk else " ") + gecici.trim(), 1); geciciVar = true
            } else if (geciciVar && (son || v.has("gecici"))) { commitText("", 1); geciciVar = false }
        }
        if (yeni.isNotEmpty() || gecici.isNotBlank()) sessizlikSay()
        if (son) {
            saat.removeCallbacks(sessizlik); dinleyici = null; bitiyor = false
            if (duz.isBlank()) bekle("Konuşma anlaşılamadı.") else klavyeyeDon()
        }
    }
}
