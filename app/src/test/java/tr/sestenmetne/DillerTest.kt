package tr.sestenmetne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class DillerTest {
    private fun telefon(etiket: String) = Diller.telefon(Locale.forLanguageTag(etiket))
    private val tr = Locale.forLanguageTag("tr")

    @Test fun telefonDili() {
        val beklenen = mapOf(
            "tr" to "tr", "tr-TR" to "tr", "en-GB" to "en", "de-AT" to "de", "pt-BR" to "pt", "ar-EG" to "ar", "hi-IN" to "hi",
            "zh" to "zh-Hans", "zh-CN" to "zh-Hans", "zh-SG" to "zh-Hans", "zh-Hans-HK" to "zh-Hans",
            "zh-TW" to "zh-Hant", "zh-HK" to "zh-Hant", "zh-MO" to "zh-Hant", "zh-Hant" to "zh-Hant", "zh-Hant-TW" to "zh-Hant",
            "yue-HK" to "yue", "nb-NO" to "no-Bokmål", "no" to "no-Bokmål", "nn-NO" to "no-Nynorsk",
            "uz" to "uz-Latn", "uz-UZ" to "uz-Latn", "uz-Latn-UZ" to "uz-Latn", "uz-Cyrl-UZ" to "uz-Cyrl",
            "sr" to "sr", "sr-Cyrl-RS" to "sr", "sr-Latn-RS" to "sr_latn",
            "ku" to "ku-Kurmanji", "ku-TR" to "ku-Kurmanji", "ckb-IQ" to "ku-Sorani",
            "he-IL" to "he", "id-ID" to "id", "ja-JP" to "ja",
            "ca-ES" to "en", "fil-PH" to "en", "und" to "en",
        )
        for ((etiket, kod) in beklenen) assertEquals(etiket, kod, telefon(etiket))
    }

    // Android bu dilleri eski kodlarıyla verir.
    @Suppress("DEPRECATION")
    @Test fun eskiKodlar() {
        assertEquals("he", Diller.telefon(Locale("iw", "IL")))
        assertEquals("id", Diller.telefon(Locale("in", "ID")))
    }

    @Test fun liste() {
        val tum = Paketler.hepsi.flatMap { it.diller }.toSet()
        assertEquals(tum - setOf("hi-Deva", "mr-Deva"), Diller.hepsi.toSet())
        assertEquals(Diller.hepsi.size, Diller.hepsi.toSet().size)
        // Önerilen her dilin paketi vardır.
        for (l in Locale.getAvailableLocales()) assertTrue("$l", Diller.telefon(l) in Diller.hepsi)
    }

    @Test fun adlar() {
        assertEquals("Türkçe", Diller.kendiAdi("tr"))
        assertEquals("English", Diller.kendiAdi("en"))
        assertEquals("Srpski (latinica)", Diller.kendiAdi("sr_latn"))
        assertEquals("İngilizce", Diller.ad("en", tr))
        assertEquals("Hebrew", Diller.ad("he", Locale.ENGLISH))
        assertEquals("Indonesian", Diller.ad("id", Locale.ENGLISH))
        assertEquals("Norwegian Nynorsk", Diller.ad("no-Nynorsk", Locale.ENGLISH))
        // Locale'in anlatamadığı diller: arayüzdeki adları res/values/yazilar.xml'den gelir.
        val ozel = setOf("ar-Levantine", "ar-Gulf", "uz-Latin-Russian")
        assertEquals(ozel, Diller.hepsi.filter { Diller.ad(it, tr) == null }.toSet())
        for (kod in Diller.hepsi) for (ad in listOfNotNull(Diller.kendiAdi(kod), Diller.ad(kod, tr), Diller.ad(kod, Locale.ENGLISH))) {
            assertTrue(kod, ad.isNotBlank())
            assertNotEquals(kod, ad)
        }
        // Listede iki satır aynı görünmez.
        for (l in listOf(tr, Locale.ENGLISH)) {
            val ayni = (Diller.hepsi - ozel).groupBy { Diller.ad(it, l) }.filter { it.value.size > 1 }
            assertTrue("$ayni", ayni.isEmpty())
        }
        val ayni = Diller.hepsi.groupBy { Diller.kendiAdi(it) }.filter { it.value.size > 1 }
        assertTrue("$ayni", ayni.isEmpty())
    }

    @Test fun arama() {
        fun bul(s: String) = Diller.hepsi.filter { Diller.uyar(s, it, Diller.kendiAdi(it), Diller.ad(it, tr) ?: it) }
        assertEquals(Diller.hepsi, bul(" "))
        assertEquals(listOf("tr"), bul("turkce"))
        assertEquals(listOf("tr"), bul("TÜRKÇE"))
        assertEquals(listOf("en"), bul("ingiliz"))
        assertEquals(listOf("en"), bul("İNGİLİZCE"))
        assertTrue("es" in bul("espanol"))
        assertTrue("az" in bul("azerbaycan"))
        assertTrue("vi" in bul("tieng viet"))
        assertTrue("ru" in bul("русск"))
        assertTrue("ja" in bul("日本"))
        assertTrue(bul("zh").containsAll(listOf("zh-Hans", "zh-Hant")))
        assertTrue("uz-Cyrl" in bul("uz-c"))
        assertTrue("ar" in bul("العربية"))
        assertEquals(emptyList<String>(), bul("klingon"))
    }
}
