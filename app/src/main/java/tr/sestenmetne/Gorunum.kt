package tr.sestenmetne

import android.app.Activity
import android.app.AlertDialog
import android.app.LocaleManager
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.LinearLayout

// Ekranların ortak görünüm parçaları.

internal fun Context.dp(x: Int) = (x * resources.displayMetrics.density).toInt()
internal fun Configuration.gece() = uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
internal fun Context.gece() = resources.configuration.gece()
/** Çift yönlü yazıda (Arapça, Farsça) içindekiler çevresindekilere karışmaz: FSI ... PDI. */
internal fun yalit(s: String) = "\u2068$s\u2069"
/** Metni [a] ile doldurur; dil, dosya ve telefon adları yalıtılır. Arayüzün kendi sözleri, sistemin biçimlediği sayı ve boyutlar için getString yeter; ikinci yalıtım boyutun sırasını bozuyor. */
internal fun Context.cumle(id: Int, vararg a: Any) = getString(id, *Array(a.size) { i -> a[i].let { if (it is String) yalit(it) else it } })
internal fun Context.hataYazisi(e: Throwable) = when (e) {
    is SesHatasi -> cumle(e.metin, *e.ek)
    is IllegalStateException -> getString(R.string.hata_motor) // motorun kendi iletisi günlüktedir
    else -> cumle(R.string.hata_beklenmeyen, e.message ?: e.javaClass.simpleName)
}

/** Android 13+: ayarlardan yalnızca bu uygulama için seçilen dili sistem klavyeye ve baloncuğa uygulamaz; burada uygulanır. */
internal fun Context.uygulamaDilinde(): Context {
    if (Build.VERSION.SDK_INT < 33) return this
    val l = getSystemService(LocaleManager::class.java).applicationLocales
    return if (l.isEmpty) this else createConfigurationContext(Configuration().apply { setLocales(l) })
}
internal fun Context.sagdanSola() = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL

/** Kimi sürüm pencere düğmelerini telefonun diline göre büyük harfe çevirir ("Sil" -> "SIL"); yazıldığı gibi kalsın. */
internal fun AlertDialog.Builder.goster(): AlertDialog = show().apply {
    for (b in listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) getButton(b)?.isAllCaps = false
}

internal fun ac(b: View, a: Boolean) { b.isEnabled = a; b.alpha = if (a) 1f else .45f }

internal fun Context.boya(b: Button, zemin: Int, yazi: Int, cizgi: Int = zemin) {
    val g = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(getColor(zemin)); setStroke(dp(1), getColor(cizgi)) }
    b.background = RippleDrawable(ColorStateList.valueOf(0x33808080), g, null)
    b.setTextColor(getColor(yazi))
}

internal fun Context.dugme(s: String, f: () -> Unit) = Button(this).apply {
    text = s; isAllCaps = false; textSize = 15f; stateListAnimator = null; minHeight = dp(48); minimumHeight = dp(48)
    minWidth = 0; minimumWidth = 0; setPadding(dp(8), 0, dp(8), 0); setOnClickListener { f() }
    boya(this, R.color.yuzey, R.color.yazi, R.color.cizgi)
}

internal fun Context.satir(vararg v: View) = LinearLayout(this).apply {
    v.forEachIndexed { i, x -> addView(x, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(8) }) }
}

/** Ekranı [kok] ile kurar; kenar boşlukları sistem çubuklarını ve klavyeyi hesaba katar. */
internal fun Activity.ekraniKur(kok: View) {
    fun bosluk(s: Int, u: Int, r: Int, a: Int) = kok.setPadding(s + dp(16), u + dp(14), r + dp(16), a + dp(12))
    // Android 14 ve öncesinde sistem çubuklarının payını pencere kendisi ayırır ve dinleyici hiç çağrılmaz.
    bosluk(0, 0, 0, 0)
    kok.setOnApplyWindowInsetsListener { _, i ->
        if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()).let { bosluk(it.left, it.top, it.right, it.bottom) }
        else @Suppress("DEPRECATION") bosluk(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
        i
    }
    setContentView(kok)
    if (Build.VERSION.SDK_INT >= 30) (WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        .let { window.insetsController?.setSystemBarsAppearance(if (gece()) 0 else it, it) }
}
