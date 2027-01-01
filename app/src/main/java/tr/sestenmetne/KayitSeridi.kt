package tr.sestenmetne

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.util.Locale

/** Konuşurken baloncuğun yerini alan şerit: vazgeç, ses dalgası, (birden çok dil varsa) dil, bitti. */
@SuppressLint("ViewConstructor")
internal class KayitSeridi(c: Context, private val boy: Int, vazgec: () -> Unit, dilDegis: () -> Unit, bitir: () -> Unit) : LinearLayout(c) {
    private val metinler = c.uygulamaDilinde()
    val dalga = Dalga(c).apply { background = zemin(R.color.yuzey, R.color.cizgi); accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE; setPadding(0, boy / 5, 0, boy / 5) }
    private val vazgecD = simge(R.drawable.vazgec, R.string.iptal, R.color.yuzey, R.color.cizgi, vazgec).apply { imageTintList = ColorStateList.valueOf(c.getColor(R.color.yazi)) }
    private val bittiD = simge(R.drawable.bitti, R.string.bitti, R.color.balon, R.color.balon, bitir)
    private val dilD = TextView(c).apply {
        gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD; maxLines = 1; setTextColor(c.getColor(R.color.vurgu))
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, boy * .28f) // daireye sığsın diye yazı boyu ayarından bağımsız
        background = dokunulur(R.color.yuzey, R.color.cizgi); setOnClickListener { dilDegis() }
    }
    private val halka = ProgressBar(c).apply {
        indeterminateTintList = ColorStateList.valueOf(c.getColor(R.color.vurgu)); background = zemin(R.color.yuzey, R.color.cizgi)
        setPadding(boy / 4, boy / 4, boy / 4, boy / 4); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        layoutDirection = if (metinler.sagdanSola()) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
        fun ekle(v: View, en: Int) = addView(v, LayoutParams(en, boy).apply { if (childCount > 0) marginStart = c.dp(6) })
        ekle(vazgecD, boy); ekle(dalga, c.dp(88)); ekle(dilD, boy)
        ekle(FrameLayout(c).apply { addView(bittiD); addView(halka) }, boy)
    }

    /** [hal] null: klavye daha açılmadı. [acik]: düğmelere basılabilir mi? */
    fun goster(hal: SesKlavyesi.Hal?, diller: List<String>, secili: String?, acik: Boolean) {
        val bitiyor = hal == SesKlavyesi.Hal.BITIYOR
        ac(vazgecD, acik && hal != null); ac(bittiD, acik && hal == SesKlavyesi.Hal.DINLIYOR); ac(dilD, acik && hal != null && !bitiyor)
        // Hazırlanırken soluk görünüp yanıp sönmesin.
        if (hal == null || !acik) for (v in listOf(vazgecD, bittiD, dilD)) v.alpha = 1f
        bittiD.visibility = if (bitiyor) GONE else VISIBLE; halka.visibility = if (bitiyor) VISIBLE else GONE
        dalga.alpha = if (bitiyor) .45f else 1f
        if (hal != SesKlavyesi.Hal.DINLIYOR) dalga.ses(0f)
        // Mikrofon açılmadan "konuşabilirsin" denmez.
        dalga.contentDescription = when (hal) {
            null -> null
            SesKlavyesi.Hal.DINLIYOR -> metinler.getString(R.string.dinleniyor)
            SesKlavyesi.Hal.GECIS -> metinler.getString(R.string.klavye_dil_degisiyor)
            SesKlavyesi.Hal.BITIYOR -> metinler.getString(R.string.yaziliyor)
        }
        dilD.visibility = if (diller.size > 1 && secili != null) VISIBLE else GONE
        if (secili != null) { dilD.text = secili.substringBefore('-').uppercase(Locale.ROOT); dilD.contentDescription = metinler.cumle(R.string.konusma_dili, Diller.ad(metinler, secili)) }
    }

    private fun zemin(renk: Int, cizgi: Int) = GradientDrawable().apply { cornerRadius = boy / 2f; setColor(context.getColor(renk)); setStroke(context.dp(1), context.getColor(cizgi)) }
    private fun dokunulur(renk: Int, cizgi: Int) = RippleDrawable(ColorStateList.valueOf(0x33808080), zemin(renk, cizgi), null)
    private fun simge(s: Int, ad: Int, renk: Int, cizgi: Int, f: () -> Unit) = ImageView(context).apply {
        setImageResource(s); scaleType = ImageView.ScaleType.CENTER; contentDescription = metinler.getString(ad); background = dokunulur(renk, cizgi); setOnClickListener { f() }
    }
}
