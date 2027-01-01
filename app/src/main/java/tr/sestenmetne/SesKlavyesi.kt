package tr.sestenmetne

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.IOException

/**
 * Sesli klavye: seçilince dinlemeye başlar, söylenenleri bulunulan alana yazar, "Bitti" ile
 * önceki klavyeye döner. Android bu hizmeti yalnızca kullanıcı bu klavyeye geçince oluşturur;
 * kendiliğinden başlama bu yüzden hizmet başına bir kezdir.
 *
 * Baloncukla açılınca ([balonda]) paneli görünmez, klavye bir piksel yer tutar; düğmeler ve ses dalgası baloncuğun
 * şeridindedir. Söylenecek bir şey çıkınca (izin, hata, şifre alanı) panel görünür.
 */
class SesKlavyesi : InputMethodService() {
    private var dinleyici: Dinleyici? = null
    private var ilk = true
    private var bitiyor = false
    private var yazilan = KlavyeMetni(null)
    /** Alanda duran, henüz kesinleşmemiş söz. */
    private var gecici = ""
    private val saat = Handler(Looper.getMainLooper())
    private val depo by lazy { Motor.depo(this) }
    private val metinler get() = uygulamaDilinde()
    /** Dil değişti, önceki mikrofonun kapanması bekleniyor. */
    private var gecis = false
    /** Kayıt başlarken, sonra da her değişiklikte alınan ekran yapısı. */
    private val yapi = Configuration()
    private val sessizlik = Runnable { if (dinleyici != null && !bitiyor) bitir() }
    /** Klavyenin ilk göründüğü an; 0: henüz görünmedi. */
    private var gorundu = 0L
    /** Kapanınca geri gelebilir mi? En çok bir kez ve kullanıcı Geri'ye basmadıysa. */
    private var geriGelir = true
    private val geriGel = Runnable {
        if (isInputViewShown || !currentInputStarted || !getSystemService(PowerManager::class.java).isInteractive) return@Runnable
        Log.i("SestenMetne", "klavye açılırken gizlendi, yeniden gösteriliyor")
        geriGelir = false; requestShowSelf(0)
    }

    private lateinit var panel: View
    private lateinit var dalga: Dalga
    private var yatay = false
    private lateinit var durum: TextView
    private lateinit var dilD: Button
    private lateinit var sol: Button
    private lateinit var sag: Button

    override fun onCreateInputView(): View {
        val dugme = { Button(this).apply { isAllCaps = false; textSize = 17f; stateListAnimator = null; minHeight = dp(56); typeface = Typeface.DEFAULT_BOLD } }
        durum = TextView(this).apply {
            textSize = 17f; gravity = Gravity.CENTER; minLines = 2; maxLines = 2; ellipsize = TextUtils.TruncateAt.START
            setTextColor(getColor(R.color.yazi)); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        dilD = dugme().apply { textSize = 15f; minHeight = dp(48); minimumHeight = dp(48); typeface = Typeface.DEFAULT; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }
        sol = dugme(); sag = dugme()
        if (Build.VERSION.SDK_INT >= 30) WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            .let { window.window?.insetsController?.setSystemBarsAppearance(if (gece()) 0 else it, it) }
        dalga = Dalga(this)
        // Yatayda klavyeye az yer kalır; sıkışınca düğmeler ezilir. Dalga görünmez, boşluklar daralır.
        yatay = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val bosluk = dp(if (yatay) 10 else 18)
        if (yatay) { dalga.visibility = View.GONE; durum.minLines = 1 }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = if (metinler.sagdanSola()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(getColor(R.color.zemin))
            addView(dilD, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            addView(dalga, LinearLayout.LayoutParams(-1, dp(28)))
            addView(durum, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(if (yatay) 10 else 14) })
            addView(LinearLayout(context).apply {
                addView(sol, LinearLayout.LayoutParams(0, -2, 1f))
                addView(sag, LinearLayout.LayoutParams(0, -2, 2f).apply { marginStart = dp(10) })
            }, LinearLayout.LayoutParams(-1, -2))
            setPadding(dp(16), bosluk, dp(16), bosluk)
            setOnApplyWindowInsetsListener { v, i ->
                val alt = if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars()).bottom else @Suppress("DEPRECATION") i.systemWindowInsetBottom
                if (v.paddingBottom != bosluk + alt) {
                    v.setPadding(dp(16), bosluk, dp(16), bosluk + alt)
                    // Pay ilk yerleşim sürerken gelirse Android yeniden ölçme isteğini yutar, pencere kısa kalır ve düğmeler ezilir.
                    v.post { v.requestLayout() }
                }
                i
            }
            visibility = if (balonda) View.GONE else View.VISIBLE
        }
        // Bir piksel: penceresi hiç çizilmeyen klavyeyi Android açılmış saymayabilir.
        return FrameLayout(this).apply { minimumHeight = 1; addView(panel, FrameLayout.LayoutParams(-1, -2)) }
    }

    internal enum class Hal { DINLIYOR, GECIS, BITIYOR }
    /** null: dinlemiyor. */
    internal val hal get() = if (gecis) Hal.GECIS else if (dinleyici == null) null else if (bitiyor) Hal.BITIYOR else Hal.DINLIYOR

    /** Durum değişti: dalga ve baloncuğun şeridi ona uyar. */
    private fun degisti() {
        if (::dalga.isInitialized) { dalga.visibility = if (yatay) View.GONE else if (hal == null) View.INVISIBLE else View.VISIBLE; if (hal != Hal.DINLIYOR) dalga.ses(0f) }
        haber?.invoke()
    }
    private fun sesGeldi(d: Float) { if (hal == Hal.DINLIYOR) { dalga.ses(d); sesHaber?.invoke(d) } }

    /** Şerit yoksa ya da yetmiyorsa panel görünür. */
    internal fun paneliAc() { balonda = false; if (::panel.isInitialized) panel.visibility = View.VISIBLE; haber?.invoke() }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(e: EditorInfo, yeniden: Boolean) {
        super.onStartInputView(e, yeniden)
        if (gorundu == 0L) gorundu = SystemClock.uptimeMillis()
        // Dinlerken aynı alan şifre alanına dönüşebilir; kayıt biter, bekleyen dil geçişi de yeniden başlatmaz.
        if (sifreMi(e)) { ilk = false; geriGelir = false; birak(); return bekle(metinler.getString(R.string.sifre_kapali), tekrar = false) }
        // Ekran dönünce görünümler dinleme sürerken yeniden kurulur; boş kalmasınlar.
        if (dinleyici != null || gecis) return dinlemeYazisi()
        dilYazisi()
        if (depo.secili == null) return dilsiz()
        if (ilk) { ilk = false; dinle() }
        // Panel yokken kayıt bittiyse (Geri, başka alan) kullanıcı kendi klavyesini bekler.
        else if (balonda) saat.post { if (acik && balonda && hal == null) klavyeyeDon() }
        else bekle(metinler.getString(R.string.konus_dokun))
    }

    /**
     * Android 16, tema ya da yazı boyu değişince klavyeyi ekrandan düşürüyor ama klavyeyi görünür saymayı sürdürüyor;
     * görünürlüğe bakmak yetmez. Mikrofon arkada açık kalmasın: ekranın dönmesi dışındaki her değişiklikte kayıt biter.
     */
    override fun onConfigurationChanged(c: Configuration) {
        if (yapi.updateFrom(c) and DONME.inv() != 0) birak()
        super.onConfigurationChanged(c) // görünümleri yeniden kurar, onStartInputView'i çağırır
        // Dönünce klavye kapandıysa da biter.
        saat.post { if (!isInputViewShown) birak() }
    }

    /**
     * Android 14, klavye değişirken eski klavye için verilen gizleme isteğini bazen yenisine uygular: baloncukla açılan
     * klavye hemen kapanır. Kayıt yine biter; alan hâlâ etkinse klavye bir kez geri gelir. Klavyeyi sistem geri getirirse
     * de dinleme baştan başlar.
     */
    override fun onFinishInputView(b: Boolean) {
        birak(); super.onFinishInputView(b)
        if (!geriGelir || SystemClock.uptimeMillis() - gorundu > ACILIS_MS) return
        ilk = true; saat.removeCallbacks(geriGel); saat.postDelayed(geriGel, 300)
    }
    override fun onKeyDown(k: Int, e: KeyEvent): Boolean { if (k == KeyEvent.KEYCODE_BACK) { geriGelir = false; saat.removeCallbacks(geriGel) }; return super.onKeyDown(k, e) }
    override fun onCreate() { super.onCreate(); acik = true; calisan = this }
    override fun onDestroy() { acik = false; geriGelir = false; saat.removeCallbacks(geriGel); birak(); calisan = null; balonda = false; haber?.invoke(); super.onDestroy() }

    companion object {
        /** Klavye bu süre içinde kapanırsa kapanış, kullanıcıdan değil klavye değişiminden sayılır. */
        private const val ACILIS_MS = 2000
        /** Ekran dönünce değişenler. Sonuncusu pencerenin yeridir (CONFIG_WINDOW_CONFIGURATION); adı uygulamalara kapalı. */
        private const val DONME = ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE or ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or
            ActivityInfo.CONFIG_SCREEN_LAYOUT or 0x20000000
        /** Şu an seçili klavye bu mu? Baloncuk buna göre gizlenir. */
        @Volatile var acik = false
            private set
        /** Çalışan klavye; yalnızca ana iş parçacığında. */
        internal var calisan: SesKlavyesi? = null
            private set
        /** Kaydı baloncuğun şeridi mi gösteriyor? Baloncuk, klavyeye geçmeden hemen önce açar. */
        internal var balonda = false
        /** Kaydın durumu değişince baloncuk çağrılır. */
        internal var haber: (() -> Unit)? = null
        internal var sesHaber: ((Float) -> Unit)? = null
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
        b.text = yazi; b.setOnClickListener { f() }; ac(b, true)
        boya(b, zemin, renk, if (zemin == R.color.yuzey) R.color.cizgi else zemin)
    }

    private fun bekle(s: String, tekrar: Boolean = true) {
        paneliAc(); degisti()
        durum.text = s
        dilYazisi()
        boya(sol, metinler.getString(R.string.klavye), R.color.yuzey, R.color.yazi, ::klavyeyeDon)
        boya(sag, metinler.getString(R.string.konus), R.color.vurgu, R.color.vurgu_yazi) { dinle() }
        if (!tekrar) ac(sag, false)
    }

    // --- Konuşma dili ---
    /** Birden çok dil eklenmişse seçili dili gösterir; dokununca sıradakine geçilir. */
    private fun dilYazisi() {
        val diller = depo.diller()
        dilD.visibility = if (diller.size > 1) View.VISIBLE else View.GONE
        if (diller.size > 1) boya(dilD, metinler.cumle(R.string.konusma_dili, Diller.ad(metinler, depo.secili!!)), R.color.yuzey, R.color.vurgu, ::siradakiDil)
    }

    internal fun siradakiDil() {
        val diller = depo.diller()
        if (diller.size < 2 || bitiyor) return dilYazisi()
        val dil = diller[(diller.indexOf(depo.secili) + 1) % diller.size]
        try { depo.secili = dil } catch (_: IOException) { durum.text = metinler.getString(R.string.dil_kaydedilemedi); return }
        dilYazisi(); dilDegisti?.invoke()
        if (dinleyici == null) return
        // Yazılanlar kalır ve İptal'in sileceklerine eklenir; yeni dinleme, mikrofon boşalınca başlar.
        yazilan = KlavyeMetni(null, yazilan.eklenen + gecici); gecici = ""
        birak { if (gecis) { gecis = false; dinle(yazilan.eklenen) } }
        gecis = true
        dinlemeYazisi()
    }

    private fun dilsiz() {
        bekle(metinler.getString(R.string.klavye_dil_yok_aciklama))
        dilD.visibility = View.GONE
        boya(sag, metinler.getString(R.string.klavye_dil_yok), R.color.vurgu, R.color.vurgu_yazi) {
            startActivity(Intent(this, DilEkrani::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Önceki klavyeye döner; yoksa seçim listesini açar. */
    private fun klavyeyeDon() {
        degisti()
        // Yazma ve silme istekleri alana sırayla, beklemeden gider; klavye erken değişirse alan sonuncuları yok sayar.
        // Okuma isteği yanıtını bekler: dönünce öncekiler işlenmiştir.
        currentInputConnection?.getTextBeforeCursor(1, 0)
        // Android'in "önceki klavye" kaydı, klavyenin dili değişince başka klavyeye gidebiliyor; önce bizim kaydımız.
        val m = getSystemService(InputMethodManager::class.java)
        val id = onceki?.takeIf { o -> m.enabledInputMethodList.any { it.id == o && it.packageName != packageName } }
        if (id != null && runCatching { switchInputMethod(id) }.isSuccess) return
        if (switchToPreviousInputMethod()) return
        if (balonda) bekle(metinler.getString(R.string.konus_dokun))
        m.showInputMethodPicker()
    }

    // --- Dinleme ---
    /** [oncekiler]: dil değişmeden önce bu kayıtta yazılanlar. */
    private fun dinle(oncekiler: String = "") {
        if (dinleyici != null) return
        gecis = false
        val dil = depo.secili ?: return dilsiz()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            bekle(metinler.getString(R.string.izin_gerek))
            boya(sag, metinler.getString(R.string.izin_ver), R.color.vurgu, R.color.vurgu_yazi) {
                startActivity(Intent(this, AnaEkran::class.java).setAction(AnaEkran.IZIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        gecici = ""; bitiyor = false; yapi.setTo(resources.configuration)
        yazilan = KlavyeMetni(currentInputConnection?.getTextBeforeCursor(1, 0)?.lastOrNull(), oncekiler)
        val d = Dinleyici(applicationContext, { yaz(it, false) }, { v, _, _ -> yaz(v, true) }, { dinleyici = null; bitiyor = false; alan { finishComposingText() }; bekle(if (it is SesHatasi) metinler.hataYazisi(it) else metinler.getString(R.string.tanima_baslamadi)) }, ::sesGeldi)
        try { d.basla(dil) } catch (e: SesHatasi) { return bekle(metinler.hataYazisi(e)) }
        dinleyici = d
        dinlemeYazisi()
        sessizlikSay()
    }

    /** Dinlerken, bitirirken ve dil değişirken görünen yazılar ve düğmeler. */
    private fun dinlemeYazisi() {
        durum.text = metinler.getString(if (gecis) R.string.klavye_dil_degisiyor else if (bitiyor) R.string.yaziliyor else R.string.dinleniyor)
        dilYazisi()
        boya(sol, metinler.getString(R.string.iptal), R.color.yuzey, R.color.yazi, ::vazgec)
        boya(sag, metinler.getString(R.string.bitti), R.color.kirmizi, R.color.vurgu_yazi, ::bitir)
        if (gecis || bitiyor) ac(sag, false)
        if (bitiyor) ac(dilD, false)
        degisti()
    }

    /** 30 sn yeni söz gelmezse kayıt kendiliğinden biter. */
    private fun sessizlikSay() { saat.removeCallbacks(sessizlik); saat.postDelayed(sessizlik, 30_000) }

    internal fun bitir() {
        bitiyor = true; dinleyici?.bitir()
        dinlemeYazisi()
    }

    /** Dinlemeyi hemen keser; o ana kadar yazılanlar alanda kalır. */
    private fun birak(kapaninca: (() -> Unit)? = null) {
        saat.removeCallbacks(sessizlik); gecis = false
        val d = dinleyici
        dinleyici = null; bitiyor = false; degisti()
        if (d == null) return
        d.iptal(kapaninca); alan { finishComposingText() }
    }

    /** Bu kayıtta yazılanları, arada dil değiştiyse hepsini, alandan siler. */
    internal fun vazgec() {
        saat.removeCallbacks(sessizlik); gecis = false
        dinleyici?.iptal(); dinleyici = null; bitiyor = false
        alan {
            if (gecici.isNotEmpty()) commitText("", 1)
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
        if (ic != null && (yazilan.eklenen.isNotEmpty() || gecici.isNotEmpty()) && ic.getTextBeforeCursor(1, 0)?.length == 0 && ic.getTextAfterCursor(1, 0)?.length == 0) {
            gecici = ""; birak(); return if (balonda) klavyeyeDon() else bekle(metinler.getString(R.string.konus_dokun))
        }
        val duz = v.getString("duz")
        val yeniVar = yazilan.yeniMi(duz)
        val soz = if (son) "" else v.optString("gecici")
        alan {
            // Alan yoksa buraya gelinmez; söz bir sonrakine kalır.
            val yeni = yazilan.kesinlesen(duz, v.getBoolean("duzBitisik"))
            if (yeni.isNotEmpty()) { commitText(yeni, 1); gecici = "" }
            if (soz.isNotBlank()) {
                gecici = yazilan.gecici(soz, v.getBoolean("bitisik")); setComposingText(gecici, 1)
            } else if (gecici.isNotEmpty() && (son || v.has("gecici"))) { commitText("", 1); gecici = "" }
        }
        if (yeniVar || soz.isNotBlank()) sessizlikSay()
        if (son) {
            saat.removeCallbacks(sessizlik); dinleyici = null; bitiyor = false
            if (duz.isBlank() && !balonda) return bekle(metinler.getString(R.string.anlasilamadi))
            if (duz.isBlank()) Toast.makeText(this, metinler.getString(R.string.anlasilamadi), Toast.LENGTH_SHORT).show()
            klavyeyeDon()
        }
    }
}
