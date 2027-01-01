package tr.sestenmetne

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** [p] içinde [bas]'tan başlayan [n] örneğin ses düzeyi: 0 sessiz (-50 dB ve altı), 1 yüksek (-15 dB ve üstü). */
internal fun sesDuzeyi(p: FloatArray, bas: Int, n: Int): Float {
    if (n <= 0) return 0f
    var t = 0.0
    for (i in bas until bas + n) t += p[i].toDouble() * p[i]
    val db = 20 * log10(sqrt(t / n).coerceAtLeast(1e-9))
    return ((db + 50) / 35).coerceIn(0.0, 1.0).toFloat()
}

/** [i]. çubuğun boyu, 0..1. Ortadakiler uzundur, her biri kendi hızında oynar; sessizlikte hepsi sıfırdır. */
internal fun cubukBoyu(i: Int, duzey: Float, ms: Long): Float {
    val zarf = sin(PI * (i + 1) / (CUBUK + 1))
    val oynama = 0.65 + 0.35 * sin(ms / (90.0 + i * 37 % 60) + i * 1.9)
    return (duzey * zarf * oynama).toFloat().coerceIn(0f, 1f)
}

internal const val CUBUK = 11

/** Ses dalgası: konuştukça oynayan ince çubuklar, sessizlikte noktalar. Ses yokken kendini yeniden çizmez. */
internal class Dalga(c: Context) : View(c) {
    private val kalem = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.getColor(R.color.yazi); strokeCap = Paint.Cap.ROUND; strokeWidth = 2.5f * resources.displayMetrics.density }
    private var hedef = 0f
    private var duzey = 0f
    private var son = 0L

    fun ses(d: Float) { hedef = d; if (d > 0.01f || duzey > 0.01f) invalidate() }

    override fun onDraw(k: Canvas) {
        val t = SystemClock.uptimeMillis()
        duzey += (hedef - duzey) * (1 - exp(-(t - son).coerceIn(0, 50) / 60f)); son = t
        if (abs(hedef - duzey) < 0.005f) duzey = hedef
        val ara = 5f * resources.displayMetrics.density
        val enCok = (height - paddingTop - paddingBottom - kalem.strokeWidth).coerceAtLeast(0f)
        for (i in 0 until CUBUK) {
            val x = width / 2f + (i - CUBUK / 2) * ara
            // Sıfır boylu çizgi, yuvarlak uçlarıyla nokta olur; kimi sürüm tam sıfırı çizmez.
            val yari = (cubukBoyu(i, duzey, t) * enCok / 2).coerceAtLeast(0.05f)
            k.drawLine(x, height / 2f - yari, x, height / 2f + yari, kalem)
        }
        if (duzey > 0.01f || hedef > 0.01f) postInvalidateOnAnimation()
    }
}
