package tr.sestenmetne

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.Toast
import kotlin.math.hypot

/**
 * Klavye açılınca üstünde uygulama simgeli bir baloncuk gösterir; dokununca sesli klavyeye geçer.
 * Konuşurken baloncuk, ses dalgalı bir şeride açılır ([KayitSeridi]).
 * Ekrandaki pencerelerin yalnızca türüne ve konumuna bakar, içeriklerini okumaz.
 */
class Balon : AccessibilityService() {
    private val ana = Handler(Looper.getMainLooper())
    private val yenile = Runnable { guncelle() }
    private lateinit var wm: WindowManager
    private var balon: View? = null
    private var serit: KayitSeridi? = null
    /** Baloncuğa son dokunuş. Klavye değişene dek, en çok [ACILIS_MS], şerit beklemede durur; 0: beklenmiyor. */
    private var dokunus = 0L
    private var bekleniyor = false
    private val sure = Runnable { guncelle() }
    private val depo by lazy { Motor.depo(this) }
    private val yer = Rect()
    private val ayar by lazy { getSharedPreferences("balon", Context.MODE_PRIVATE) }
    private val klavyeAdi get() = ComponentName(this, SesKlavyesi::class.java).flattenToShortString()

    override fun onServiceConnected() {
        wm = getSystemService(WindowManager::class.java)
        // Android 13+: kendi klavyemizi ayrıca ayarlardan açtırmaya gerek yok.
        if (Build.VERSION.SDK_INT >= 33) runCatching { softKeyboardController.setInputMethodEnabled(klavyeAdi, true) }
        SesKlavyesi.haber = { bekleniyor = false; ana.removeCallbacks(yenile); ana.post(yenile) }
        SesKlavyesi.sesHaber = { serit?.dalga?.ses(it) }
        guncelle()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) { ana.removeCallbacks(yenile); ana.postDelayed(yenile, 80) }
    override fun onInterrupt() {}
    override fun onUnbind(i: Intent?): Boolean {
        SesKlavyesi.haber = null; SesKlavyesi.sesHaber = null
        ana.removeCallbacks(yenile); ana.removeCallbacks(sure); gizle(); seridiGizle()
        // Kayıt sürüyorsa düğmesiz kalmasın.
        if (SesKlavyesi.balonda) SesKlavyesi.calisan?.paneliAc()
        return super.onUnbind(i)
    }

    private fun guncelle() {
        val simdi = SystemClock.uptimeMillis()
        if (simdi - dokunus > ACILIS_MS) bekleniyor = false
        val hal = SesKlavyesi.calisan?.hal
        if (SesKlavyesi.balonda && (hal != null || bekleniyor)) { gizle(); return seridiGoster(hal, simdi - dokunus >= CIFT_MS) }
        seridiGizle()
        val klavye = runCatching { windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } }.getOrNull()
        if (klavye == null || !onayli(this) || SesKlavyesi.acik || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return gizle()
        klavye.getBoundsInScreen(yer)
        goster()
    }

    private fun gizle() { balon?.let { runCatching { wm.removeView(it) } }; balon = null }

    private fun seridiGizle() { serit?.let { runCatching { wm.removeView(it) } }; serit = null }

    /** Baloncuğun yerinde, onun durduğu kenara yaslı durur; klavye kapansa da yerinden oynamaz. */
    private fun seridiGoster(hal: SesKlavyesi.Hal?, acik: Boolean) {
        val s = serit ?: KayitSeridi(this, BOY_DP.px, { SesKlavyesi.calisan?.vazgec() }, { SesKlavyesi.calisan?.siradakiDil() }, { SesKlavyesi.calisan?.bitir() })
        s.goster(hal, depo.diller(), depo.secili, acik)
        s.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val p = pencere(s.measuredWidth); konumla(p)
        if (p.x + BOY_DP.px / 2 > ekran().width() / 2) p.x += BOY_DP.px - p.width
        p.x = p.x.coerceIn(KENAR_DP.px, maxOf(KENAR_DP.px, ekran().width() - p.width - KENAR_DP.px))
        // Ekran yatay dönünce alttaki gezinme çizgisinin üstüne binmesin.
        p.y = p.y.coerceIn(dp(32), maxOf(dp(32), ekran().height() - BOY_DP.px - dp(56)))
        if (serit == null) { runCatching { wm.addView(s, p); serit = s }.onFailure { SesKlavyesi.calisan?.paneliAc() }; return }
        val o = s.layoutParams as WindowManager.LayoutParams
        if (o.x != p.x || o.y != p.y || o.width != p.width) wm.updateViewLayout(s, p)
    }

    private fun pencere(en: Int) = WindowManager.LayoutParams(en, BOY_DP.px, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT; title = uygulamaDilinde().getString(R.string.balon_adi)
        if (Build.VERSION.SDK_INT >= 30) { fitInsetsTypes = 0; layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
    }

    private fun ekran(): Rect = if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds
        else resources.displayMetrics.let { Rect(0, 0, it.widthPixels, it.heightPixels) }

    /**
     * Yer klavyenin üst kenarına göre saklanır; ilk yer mesaj satırının üstü, sonraki kenar
     * (sağdan sola arayüzde sol). Saklanan yer her zaman soldan ölçülür.
     */
    private fun konumla(p: WindowManager.LayoutParams) {
        val e = ekran()
        p.x = (ayar.getFloat("x", if (uygulamaDilinde().sagdanSola()) 0f else 1f) * (e.width() - BOY_DP.px)).toInt().coerceIn(KENAR_DP.px, e.width() - BOY_DP.px - KENAR_DP.px)
        p.y = (yer.top - ayar.getInt("ust", 122).px).coerceIn(dp(32), e.height() - BOY_DP.px)
    }
    private val Int.px get() = dp(this)

    @SuppressLint("ClickableViewAccessibility") // dokunma performClick'e bağlanır
    private fun goster() {
        balon?.let { b ->
            val p = b.layoutParams as WindowManager.LayoutParams
            val (x, y) = p.x to p.y
            konumla(p)
            if (x != p.x || y != p.y) wm.updateViewLayout(b, p)
            return
        }
        val b = ImageView(this).apply {
            setImageResource(R.drawable.balon_simge)
            contentDescription = uygulamaDilinde().getString(R.string.sesle_yaz); elevation = dp(4).toFloat()
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(getColor(R.color.balon)); setStroke(dp(2), 0xFFFFFFFF.toInt()) }
            setOnClickListener { sesleYaz() }
        }
        val p = pencere(BOY_DP.px)
        konumla(p)
        val esik = ViewConfiguration.get(this).scaledTouchSlop
        var bx = 0f; var by = 0f; var ilkX = 0; var ilkY = 0; var tasindi = false
        b.setOnTouchListener { v, o ->
            when (o.actionMasked) {
                MotionEvent.ACTION_DOWN -> { bx = o.rawX; by = o.rawY; ilkX = p.x; ilkY = p.y; tasindi = false }
                MotionEvent.ACTION_MOVE -> {
                    if (!tasindi && hypot(o.rawX - bx, o.rawY - by) > esik) tasindi = true
                    if (tasindi) {
                        val e = ekran()
                        p.x = (ilkX + o.rawX - bx).toInt().coerceIn(KENAR_DP.px, e.width() - v.width - KENAR_DP.px)
                        p.y = (ilkY + o.rawY - by).toInt().coerceIn(dp(32), e.height() - v.height)
                        wm.updateViewLayout(v, p)
                    }
                }
                MotionEvent.ACTION_UP -> if (!tasindi) v.performClick() else
                    ayar.edit().putFloat("x", p.x / (ekran().width() - v.width).toFloat()).putInt("ust", ((yer.top - p.y) / resources.displayMetrics.density).toInt()).apply()
            }
            true
        }
        // Kenardan sürüklemek "geri" hareketi sayılmasın.
        b.systemGestureExclusionRects = listOf(Rect(0, 0, BOY_DP.px, BOY_DP.px))
        runCatching { wm.addView(b, p); balon = b }
    }

    private fun sesleYaz() {
        val m = getSystemService(InputMethodManager::class.java)
        if (m.enabledInputMethodList.none { it.packageName == packageName }) {
            Toast.makeText(this, uygulamaDilinde().cumle(R.string.klavye_sec, uygulamaDilinde().getString(R.string.klavye_adi)), Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
        }
        SesKlavyesi.onceki = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        // Klavye hemen açılabilir; şeridin göstereceğini önceden bilmeli.
        SesKlavyesi.balonda = true
        if (Build.VERSION.SDK_INT < 30 || !softKeyboardController.switchToInputMethod(klavyeAdi)) { SesKlavyesi.balonda = false; return m.showInputMethodPicker() }
        dokunus = SystemClock.uptimeMillis(); bekleniyor = true; guncelle()
        ana.removeCallbacks(sure); ana.postDelayed(sure, CIFT_MS); ana.postDelayed(sure, ACILIS_MS + 50)
    }

    companion object {
        private const val BOY_DP = 50
        private const val KENAR_DP = 10
        private const val ACILIS_MS = 3000L
        /** ✓, baloncuğun olduğu yerde belirir; çift dokunuşun ikincisi kaydı bitirmesin. */
        private const val CIFT_MS = 700L
        /** Kullanıcı uygulama içi açıklamayı kabul etti mi? Etmeden baloncuk gösterilmez. */
        fun onayli(c: Context) = c.getSharedPreferences("balon", Context.MODE_PRIVATE).getBoolean("onay", false)
        fun onayla(c: Context, evet: Boolean) = c.getSharedPreferences("balon", Context.MODE_PRIVATE).edit().putBoolean("onay", evet).apply()
    }
}
