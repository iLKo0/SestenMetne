package tr.sestenmetne

import android.os.Debug
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Gerçek dil paketleriyle motor. Paketleri araclar/emulator.sh /data/local/tmp/paketler altına koyar;
 * kurulu kalırlar ve ardından gelen açılış denetimi onlarla yapılır.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class MotorTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val pcm by lazy {
        val b = ByteBuffer.wrap(c.assets.open("ornek.pcm").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        FloatArray(b.remaining()) { b.get(it) / 32768f }
    }

    private fun yaz(s: String) = Log.i("MotorTest", s)

    private fun dosya(dil: String): JSONObject {
        val t = Motor.dosyaBasla(c, dil)
        try { return JSONObject(Motor.dosyaVer(t, pcm, pcm.size, true)) } finally { Motor.dosyaKapat(t) }
    }

    /** Mikrofondaki gibi 0,2 saniyelik parçalar; [arada] her parçadan önce çağrılır. */
    private fun canli(dil: String, arada: (Int) -> Unit = {}): List<JSONObject> {
        val t = Motor.canliBasla(c, dil)
        try {
            val parcalar = pcm.asIterable().chunked(3200) { it.toFloatArray() }
            return parcalar.mapIndexed { i, p -> arada(i); JSONObject(Motor.canliVer(t, p, p.size, i == parcalar.lastIndex)) }
        } finally { Motor.canliKapat(t) }
    }

    private fun turkceMi(v: JSONObject) {
        val m = v.getString("metin")
        assertTrue(m, m.length > 20 && m.contains(' ') && m.any { it in "çğışöüÇĞİŞÖÜ" })
        val srt = v.getString("srt")
        assertTrue(srt, srt.startsWith("1\n00:00:") && srt.contains(" --> "))
    }

    @Test fun a_kur() {
        val d = Motor.depo(c)
        for (ad in listOf("tr-az", "zh")) {
            var okunan = 0L
            val f = File("/data/local/tmp/paketler/$ad.tzf.gz")
            assertEquals(ad, f.inputStream().use { g -> d.kur(g) { okunan = it } }.ad)
            assertEquals(f.length(), okunan)
        }
        assertEquals("tr", Motor.depo(c).secili)
    }

    @Test fun b_turkceDosya() {
        val v = dosya("tr")
        yaz("dosya tr: ${v.getString("metin")}\n${v.getString("srt")}")
        turkceMi(v)
    }

    @Test fun c_turkceCanli() {
        val l = canli("tr")
        val v = l.last()
        yaz("canlı tr: ${v.getString("metin")}\n${v.getString("srt")}")
        turkceMi(v)
        assertTrue(l.any { it.optString("gecici").isNotBlank() })
        // Türkçede söz öncekine boşlukla bağlanır.
        assertFalse(l.any { it.getBoolean("bitisik") || it.getBoolean("duzBitisik") })
        // Kesin metin yalnızca sonuna eklenerek büyür; klavye buna dayanır.
        l.zipWithNext { a, b -> assertTrue(b.getString("duz").startsWith(a.getString("duz"))) }
    }

    @Test fun d_kuruluOlmayanDil() {
        for (dil in listOf("fr", "yok", "")) try { Motor.hazirla(c, dil); fail(dil) } catch (e: SesHatasi) { yaz("kurulu değil: ${c.hataYazisi(e)}") }
        turkceMi(dosya("tr"))
    }

    /** Ortak dosyalar yazılamazsa (telefon dolu) ham hata yerine boş yer iletisi görünür; engel kalkınca motor açılır. */
    @Test fun da_yerYok() {
        val klasor = File(c.noBackupFilesDir, "model"); val f = File(klasor, "silero_vad.onnx")
        File(klasor, "ortak-surum").delete(); f.delete(); File(f, "engel").mkdirs()
        try { Motor.hazirla(c, "tr"); fail() } catch (e: SesHatasi) { assertEquals(R.string.kur_yer_yok, e.metin) } finally { f.deleteRecursively() }
        turkceMi(dosya("tr"))
    }

    // Örnek ses Türkçedir: Çince modelinden söz çıkmayabilir, önemli olan geçişin sorunsuz olması. Söz çıkarsa
    // yazımına bakılır; boşluk kuralları asıl motor/src/altyazi.rs testlerinde denenir.
    @Test fun e_cinceVeGeriDonus() {
        val ciktilar = canli("zh-Hans") + dosya("zh-Hans")
        yaz("zh-Hans, geçici sözler: " + ciktilar.map { it.optString("gecici") }.filter { it.isNotBlank() }.distinct())
        for (v in ciktilar) {
            for (ad in listOf("metin", "duz", "gecici")) assertFalse(Regex("[一-鿿] [一-鿿]").containsMatchIn(v.optString(ad)))
            // Kaydın ilk sözü Latin harfli de olsa bitişir.
            val duz = v.optString("duz")
            if (duz.isNotBlank()) assertTrue(v.toString(), v.getBoolean("duzBitisik"))
            else if (v.optString("gecici").isNotBlank()) assertTrue(v.toString(), v.getBoolean("bitisik"))
        }
        yaz("zh-Hans, sonuç: canlı \"${ciktilar[ciktilar.size - 2].getString("metin")}\", dosya \"${ciktilar.last().getString("metin")}\"")
        turkceMi(dosya("tr"))
    }

    /**
     * Gerçek Çince konuşma: FLEURS cmn_hans_cn, dev/10149760684641961155.wav (Google, CC BY 4.0);
     * araclar/emulator.sh indirir, depoda durmaz.
     */
    @Test fun ea_cinceKonusma() {
        val ornek = ArrayList<Float>()
        SesOkuyucu.oku(c, android.net.Uri.fromFile(File("/data/local/tmp/paketler/cince.wav"))) { x, n, _ -> for (i in 0 until n) ornek.add(x[i]); true }
        val ses = ornek.toFloatArray()
        assertTrue("${ses.size}", ses.size > 5 * 16000)
        val t = Motor.dosyaBasla(c, "zh-Hans")
        val dosya = try { JSONObject(Motor.dosyaVer(t, ses, ses.size, true)) } finally { Motor.dosyaKapat(t) }
        val u = Motor.canliBasla(c, "zh-Hans")
        val canli = try {
            ornek.chunked(3200).let { l -> l.mapIndexed { i, p -> JSONObject(Motor.canliVer(u, p.toFloatArray(), p.size, i == l.lastIndex)) } }
        } finally { Motor.canliKapat(u) }
        yaz("çince dosya: ${dosya.getString("metin")}\n${dosya.getString("srt")}")
        yaz("çince canlı: ${canli.last().getString("metin")}\n${canli.last().getString("srt")}")
        val beklenen = "因为远离大陆哺乳动物无法长途跋涉而来使得巨龟成为科隆群岛主要的食草动物"
        for (v in listOf(dosya, canli.last())) {
            val m = v.getString("metin")
            val harf = m.filter { it.isLetterOrDigit() }
            assertTrue(m, harf.length > 20 && harf.count { it in '一'..'鿿' } > harf.length * 9 / 10)
            assertTrue(m, harf.toSet().count { it in beklenen } > harf.toSet().size * 7 / 10)
            val srt = v.getString("srt")
            assertTrue(srt, srt.startsWith("1\n00:00:") && srt.contains(" --> ") && srt.any { it in '一'..'鿿' })
        }
        for (v in canli + dosya) for (ad in listOf("metin", "duz", "gecici")) {
            assertFalse(v.toString(), Regex("[一-鿿，。] +[一-鿿]").containsMatchIn(v.optString(ad)))
        }
    }

    /** Oturum sürerken dil değişir ve başka oturum açılıp kapanır; ilk oturum kendi modeliyle sürer. */
    @Test fun f_oturumSurerkenDilDegisir() {
        val beklenen = canli("tr").last().getString("duz")
        val v = canli("tr") { i -> if (i == 10) dosya("zh-Hant") }.last()
        yaz("arada dil değişti: ${v.getString("duz")}")
        turkceMi(v)
        assertFalse(beklenen.isBlank())
    }

    @Test fun g_bellekBuyumez() {
        fun mb() = Debug.getNativeHeapAllocatedSize() / 1e6
        val olcum = (1..8).flatMap { listOf("tr", "zh-Hans") }.map { dosya(it); mb() }
        yaz("yerel bellek (MB): " + olcum.joinToString(" ") { "%.1f".format(it) })
        // Aynı dilin ilk ve son ölçümü; sızan tek bir model bile bunu aşar (16 geçişte 15 model).
        for (i in 0..1) assertTrue("$olcum", olcum[olcum.size - 2 + i] - olcum[2 + i] < 20)
        // Oturum kapalıyken yalnızca son model durur; ikisi birlikte 130 MB'ı aşar.
        assertTrue("$olcum", olcum.max() < 110)
    }

    // Çince modeli Türkçe örnekten söz çıkarmasa da süre ölçülür. Son test: Türkçe seçili kalır.
    @Test fun h_hizTesti() {
        for (dil in listOf("zh-Hans", "tr")) {
            val l = Motor.hizTesti(c, dil)
            yaz("hız $dil: " + l.joinToString { "${it.cekirdek} çekirdek ${it.ms} ms" })
            assertTrue(l.isNotEmpty() && l.all { it.ms > 0 })
        }
        assertEquals("tr", Motor.depo(c).secili)
    }
}
