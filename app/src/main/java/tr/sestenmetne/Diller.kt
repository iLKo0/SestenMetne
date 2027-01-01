package tr.sestenmetne

import android.content.Context
import java.text.Normalizer
import java.util.Locale

/** Konuşma dillerinin adları, aranması ve telefon diliyle eşleşmesi. */
object Diller {
    /** Kullanıcıya sunulan kodlar. hi-Deva ve mr-Deva, hi ve mr ile aynı dildir; gösterilmez. */
    val hepsi: List<String> = Paketler.hepsi.flatMap { it.diller }.distinct() - setOf("hi-Deva", "mr-Deva")

    /** Telefonun dili [l] için önerilecek kod; desteklenmiyorsa İngilizce. */
    fun telefon(l: Locale): String {
        val kod = when (val dil = l.language) {
            "zh" -> if (l.script == "Hant" || l.script.isEmpty() && l.country in setOf("TW", "HK", "MO")) "zh-Hant" else "zh-Hans"
            "no", "nb" -> "no-Bokmål"
            "nn" -> "no-Nynorsk"
            "uz" -> if (l.script == "Cyrl") "uz-Cyrl" else "uz-Latn"
            "sr" -> if (l.script == "Latn") "sr_latn" else "sr"
            "ku" -> "ku-Kurmanji"
            "ckb" -> "ku-Sorani"
            "iw" -> "he" // Android'in kullandığı eski kodlar
            "in" -> "id"
            else -> dil
        }
        return if (kod in hepsi) kod else "en"
    }

    private fun yerel(kod: String): Locale = Locale.forLanguageTag(when (kod) {
        "sr_latn" -> "sr-Latn"
        "no-Bokmål" -> "nb"
        "no-Nynorsk" -> "nn"
        "ku-Kurmanji" -> "ku"
        "ku-Sorani" -> "ckb"
        else -> kod
    })

    private fun bas(s: String, l: Locale) = s.replaceFirstChar { it.titlecase(l) }

    /** Dilin kendi dilindeki adı. Elle yazılanlar Android'in bilmediği ya da sürümden sürüme değişen adlardır. */
    fun kendiAdi(kod: String): String = when (kod) {
        "ar-Levantine" -> "العربية (الشامية)"
        "ar-Gulf" -> "العربية (الخليجية)"
        "ja-Hira" -> "日本語（ひらがな）"
        "ja-Kana" -> "日本語（カタカナ）"
        "sr_latn" -> "Srpski (latinica)"
        "uz-Latin-Russian" -> "Oʻzbekcha (ruscha soʻzlar bilan)"
        "ku-Kurmanji" -> "Kurdî (Kurmancî)"
        "ku-Sorani" -> "کوردی (سۆرانی)"
        "ba" -> "Башҡортса"
        "tt" -> "Татарча"
        "tk" -> "Türkmençe"
        "tg" -> "Тоҷикӣ"
        "yue" -> "粵語"
        "zh-Hans" -> "简体中文"
        "zh-Hant" -> "繁體中文"
        else -> yerel(kod).let { bas(it.getDisplayName(it), it) }
    }

    /** Dilin arayüz dilindeki adı; Locale'in anlatamadığı diller için null. */
    fun ad(kod: String, arayuz: Locale): String? = when (kod) {
        "ar-Levantine", "ar-Gulf", "uz-Latin-Russian" -> null
        else -> bas(yerel(kod).getDisplayName(arayuz), arayuz)
    }

    /** Metinlerin dili. Telefonun dilinde çeviri yoksa telefonunkinden farklıdır. */
    fun arayuz(c: Context): Locale = Locale.forLanguageTag(c.getString(R.string.arayuz_dili))

    fun ad(c: Context, kod: String): String = ad(kod, arayuz(c)) ?: c.getString(when (kod) {
        "ar-Levantine" -> R.string.dil_ar_levant
        "ar-Gulf" -> R.string.dil_ar_korfez
        else -> R.string.dil_uz_rusca
    })

    // "ə" ve benzerleri aksan sayılmaz; aramada en yakın harfe çevrilir.
    private val BENZER = mapOf('ı' to "i", 'ə' to "e", 'ø' to "o", 'ł' to "l", 'đ' to "d", 'æ' to "ae", 'ß' to "ss", 'ʻ' to "", 'ʼ' to "", '’' to "", '\'' to "")

    /** Büyük küçük harf ve aksan ayrımını kaldırır. */
    fun sade(s: String): String = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").trim().map { BENZER[it] ?: it.toString() }.joinToString("")

    /** [sorgu], dilin adlarından birinde geçiyor ya da kodunun başında mı? */
    fun uyar(sorgu: String, kod: String, vararg adlar: String): Boolean {
        val s = sade(sorgu)
        return sade(kod).startsWith(s) || adlar.any { s in sade(it) }
    }
}
