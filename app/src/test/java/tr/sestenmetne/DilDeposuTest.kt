package tr.sestenmetne

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Random
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.zip.GZIPOutputStream

class DilDeposuTest {
    @get:Rule val gecici = TemporaryFolder()

    // Sahte paketler: rastgele içerikli küçük dosyalar.
    private fun veri(tohum: Long) = ByteArray(200_000).also { Random(tohum).nextBytes(it) }
    private fun gz(b: ByteArray) = ByteArrayOutputStream().also { c -> GZIPOutputStream(c).use { it.write(b) } }.toByteArray()
    private fun paket(ad: String, b: ByteArray, vararg diller: String) =
        Paket(ad, diller.toList(), gz(b).size.toLong(), MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) })

    private val trVeri = veri(1)
    private val enVeri = veri(2)
    private val amVeri = veri(3)
    private val am = paket("am", amVeri, "am")
    private val en = paket("en-ru-uk", enVeri, "en", "ru", "uk")
    private val tr = paket("tr-az", trVeri, "tr", "az")
    private val liste = listOf(am, en, tr)

    private val klasor by lazy { File(gecici.root, "model") }
    private fun depo() = DilDeposu(klasor, liste)
    private fun DilDeposu.kur(b: ByteArray) = kur(b.inputStream()) {}
    /** Klasördekiler; her kurulumun yazdığı `surum` ve `diller` dışında. */
    private fun dosyalar() = klasor.list().orEmpty().filter { it != "surum" && it != "diller" }.sorted()

    private fun hata(beklenen: Neden, is_: () -> Unit) {
        try { is_(); fail("hata bekleniyordu: $beklenen") } catch (e: PaketHatasi) { assertEquals(beklenen, e.neden) }
    }

    @Test fun gzKurulur() {
        val d = depo()
        val g = gz(enVeri)
        var okunan = 0L
        assertEquals("en-ru-uk", d.kur(g.inputStream()) { okunan = it }.ad)
        assertEquals(g.size.toLong(), okunan)
        assertArrayEquals(enVeri, d.dosya(en).readBytes())
        assertEquals("en-ru-uk.tzf", d.dosya(en).name)
        assertEquals(listOf(en), d.kurulu())
        assertEquals("en", d.secili)
        assertEquals(listOf("en-ru-uk.tzf", "secili"), dosyalar())
    }

    // Tarayıcı .gz dosyasını kendiliğinden açmış olabilir.
    @Test fun acilmisDosyaKurulur() {
        val d = depo()
        assertEquals("tr-az", d.kur(trVeri).ad)
        assertArrayEquals(trVeri, d.dosya(tr).readBytes())
        assertEquals("tr", d.secili)
    }

    @Test fun yarimDosyaReddedilir() {
        val g = gz(trVeri)
        // Başlıkta, ortada ve son özetten önce kesilmiş.
        for (n in listOf(5, g.size / 2, g.size - 4)) hata(Neden.OKUNAMADI) { depo().kur(g.copyOf(n)) }
        hata(Neden.TANINMADI) { depo().kur(trVeri.copyOf(1000)) }
        hata(Neden.TANINMADI) { depo().kur(ByteArray(0)) }
        assertEquals(emptyList<String>(), dosyalar())
        assertNull(depo().secili)
    }

    @Test fun taninmayanDosyaKuruluyuBozmaz() {
        val d = depo()
        d.kur(trVeri)
        hata(Neden.TANINMADI) { d.kur(veri(9)) }
        hata(Neden.TANINMADI) { d.kur(gz(veri(9))) }
        hata(Neden.OKUNAMADI) { d.kur(gz(trVeri).copyOf(100)) }
        assertArrayEquals(trVeri, d.dosya(tr).readBytes())
        assertEquals("tr", d.secili)
        assertEquals(listOf("secili", "tr-az.tzf"), dosyalar())
    }

    @Test fun asiriBuyukDosyaErkenKesilir() {
        var okunan = 0L
        // Sonsuz akış: depo durmazsa test bitmez.
        val sonsuz = object : InputStream() {
            override fun read() = 0
            override fun read(b: ByteArray, off: Int, len: Int) = len.also { b.fill(0, off, off + len); okunan += len }
        }
        hata(Neden.TANINMADI) { depo().kur(sonsuz) {} }
        assertTrue("okunan: $okunan", okunan < 10 * liste.maxOf { it.boyut })
        // Küçük görünüp açılınca şişen gzip de sınırda kesilir: diske sınırdan fazlası hiç yazılmaz.
        val bomba = gz(ByteArray(5_000_000))
        var yazilan = 0L
        hata(Neden.TANINMADI) {
            depo().kur(bomba.inputStream()) { yazilan = maxOf(yazilan, klasor.listFiles()!!.filter { it.name.endsWith(".tmp") }.sumOf { it.length() }) }
        }
        val sinir = 4 * liste.maxOf { it.boyut }
        assertTrue("yazılan: $yazilan", yazilan in sinir / 2..sinir)
        assertEquals(emptyList<String>(), dosyalar())
    }

    @Test fun okumaHatasi() {
        val bozuk = object : InputStream() {
            override fun read(): Int = throw IOException()
        }
        hata(Neden.OKUNAMADI) { depo().kur(bozuk) {} }
        assertEquals(emptyList<String>(), dosyalar())
    }

    /** Okuması takılan bir kurulum, vazgeçildikten sonra da sürebilir; depoyu kullananları bekletmez. */
    @Test fun takilanOkumaDepoyuKilitlemez() {
        val basladi = CountDownLatch(1); val birak = CountDownLatch(1)
        val takilan = object : InputStream() {
            override fun read(): Int { basladi.countDown(); birak.await(); return -1 }
        }
        val okuyan = Thread { runCatching { depo().kur(takilan) {} } }.apply { start() }
        basladi.await()
        val kuran = Thread { depo().kur(trVeri); depo().ekle("az") }.apply { start() }
        kuran.join(10_000)
        val bekledi = kuran.isAlive
        birak.countDown(); okuyan.join(); kuran.join() // kilit sonraki testlere kalmasın
        assertFalse("depo kilitli kaldı", bekledi)
        assertEquals(listOf("tr", "az"), depo().diller())
    }

    /** Dosya sonuna dek okunduktan sonra vazgeçildiyse hiçbir şey kurulmaz, geçici dosya kalmaz. */
    @Test fun vazgecilenKurulmaz() {
        val d = depo()
        d.kur(enVeri.inputStream(), "en") {}
        var sorulan = 0
        try { d.kur(gz(trVeri).inputStream(), "tr", { sorulan++; false }) {}; fail() } catch (_: CancellationException) {}
        assertEquals(1, sorulan)
        // Tanınmayan dosyada sorulmaz; hata öncekiyle aynıdır.
        hata(Neden.TANINMADI) { d.kur(veri(9).inputStream(), "tr", { sorulan++; false }) {} }
        assertEquals(1, sorulan)
        assertEquals(listOf("en-ru-uk.tzf", "secili"), dosyalar())
        assertEquals(listOf("en"), d.diller())
        d.kur(trVeri.inputStream(), "tr") {}
        assertEquals("tr", d.secili)
    }

    @Test fun yazmaHatasiYerYok() {
        klasor.writeText("klasör değil")
        hata(Neden.YER_YOK) { depo().kur(trVeri) }
    }

    @Test fun yaridaKalanGeciciDosyaTemizlenir() {
        klasor.mkdirs()
        File(klasor, "kurulum-123.tmp").writeText("yarım")
        File(klasor, "silero_vad.onnx").writeText("kalmalı")
        depo().kur(trVeri)
        assertEquals(listOf("secili", "silero_vad.onnx", "tr-az.tzf"), dosyalar())
    }

    @Test fun yenidenKurmakZararsiz() {
        val d = depo()
        d.kur(trVeri); d.kur(enVeri); d.ekle("az"); d.secili = "az"
        d.kur(gz(trVeri))
        assertArrayEquals(trVeri, d.dosya(tr).readBytes())
        assertEquals(listOf(en, tr), d.kurulu())
        assertEquals("az", d.secili)
    }

    // 1.0.1'den güncelleme: klasörde yalnızca model dosyaları var, seçim yok.
    @Test fun eskiTurkceTaninir() {
        klasor.mkdirs()
        for (ad in listOf("tr-az.tzf", "silero_vad.onnx", "tinypar.tpar", "surum")) File(klasor, ad).writeText(ad)
        assertEquals(listOf(tr), depo().kurulu())
        assertEquals("tr", depo().secili)
        // Listede önde duran bir dil sonradan kurulsa da seçim Türkçe kalır.
        depo().kur(amVeri)
        assertEquals("tr", depo().secili)
    }

    @Test fun seciliKaliciVeYalnizKuruluDil() {
        val d = depo()
        assertNull(d.secili)
        d.kur(trVeri); d.kur(enVeri)
        assertEquals("tr", d.secili)
        d.ekle("ru"); d.secili = "ru"
        assertEquals("ru", depo().secili)
        d.secili = "am"
        assertEquals("tr", d.secili)
    }

    @Test fun seciliSilinincaKalanaGecer() {
        val d = depo()
        d.kur(trVeri); d.kur(enVeri)
        d.sil(tr)
        assertEquals(listOf(en), d.kurulu())
        assertEquals("en", d.secili)
        // Geçiş kalıcıdır: okurken hesaplanmakla kalmaz, dosyaya yazılır.
        assertEquals("en", File(klasor, "secili").readText())
        d.kur(amVeri)
        assertEquals("en", depo().secili)
    }

    @Test fun okunamayanSecimSecimsizSayilir() {
        depo().kur(trVeri); depo().kur(enVeri)
        depo().ekle("ru"); depo().secili = "ru"
        val secim = File(klasor, "secili")
        assumeTrue(secim.setReadable(false) && !secim.canRead())
        assertEquals("tr", depo().secili)
        depo().kur(amVeri)
        assertEquals(listOf(am, en, tr), depo().kurulu())
    }

    @Test fun dildenKuruluPaket() {
        // "en" iki pakette var; Paketler.dilIcin en-ru-uk der ama yalnızca kuruluysa.
        val diger = paket("en-es", veri(4), "en", "es")
        val d = DilDeposu(klasor, listOf(am, diger, en, tr))
        assertNull(d.paket("en"))
        d.kur(veri(4))
        assertEquals(diger, d.paket("en"))
        assertNull(d.paket("ru"))
        d.kur(enVeri); d.kur(trVeri)
        assertEquals(en, d.paket("en"))
        assertEquals(diger, d.paket("es"))
        assertEquals(tr, d.paket("az"))
        assertNull(d.paket("am"))
        assertNull(d.paket("yok"))
    }

    // 1.0.1 tr-az.tzf'yi doğrudan yazıyor, "surum" dosyasını en son koyuyordu.
    @Test fun yarimKalanEskiKopyaSilinir() {
        klasor.mkdirs()
        val eski = File(klasor, "tr-az.tzf")
        eski.writeText("yarım")
        assertEquals(emptyList<Paket>(), depo().kurulu())
        assertNull(depo().secili)
        assertFalse(eski.exists())
        depo().kur(trVeri)
        assertArrayEquals(trVeri, eski.readBytes())
    }

    /** Kurulum hangi anda kesilirse kesilsin sonraki açılış kurulu paketi silmez. */
    @Test fun kurulanTurkceSonrakiAcilistaSilinmez() {
        depo().kur(trVeri)
        assertEquals(listOf(tr), depo().kurulu())
        // İşaret paketten önce yazılır: arada ölürse paket yok, işaret var.
        assertTrue(File(klasor, "surum").exists())
        depo().sil(tr); depo().kur(trVeri)
        assertEquals(listOf(tr), depo().kurulu())
    }

    @Test fun isaretYazilamazsaKurulmaz() {
        // İşaret konamadan kurulsaydı sonraki açılış paketi yarım kopya sanırdı.
        File(klasor, "surum/dolu").mkdirs()
        File(klasor, "surum/dolu").delete()
        val d = depo()
        hata(Neden.YER_YOK) { d.kur(trVeri) }
        assertEquals(emptyList<String>(), dosyalar())
    }

    @Test fun sonDilSilinincaNull() {
        val d = depo()
        d.kur(trVeri)
        d.sil(tr)
        assertEquals(emptyList<Paket>(), d.kurulu())
        assertNull(d.secili)
        // Sonraki ilk kurulum yeniden seçilir.
        d.kur(enVeri)
        assertEquals("en", d.secili)
    }

    // --- Eklenen diller ---
    @Test fun kurulumIstenenDiliEklerVeSecer() {
        val d = depo()
        assertEquals(emptyList<String>(), d.diller())
        assertEquals(en, d.kur(gz(enVeri).inputStream(), "ru") {})
        assertEquals(listOf("ru"), d.diller())
        assertEquals("ru", d.secili)
        d.kur(trVeri.inputStream(), "az") {}
        assertEquals(listOf("ru", "az"), depo().diller())
        assertEquals("az", depo().secili)
    }

    @Test fun baskaDilinPaketiKendiDiliniEkler() {
        val uzVeri = veri(5)
        val uz = paket("uz", uzVeri, "en", "uz-Latn", "uz-Cyrl")
        val d = DilDeposu(klasor, listOf(am, en, tr, uz))
        d.kur(trVeri.inputStream(), "ru") {}
        assertEquals(listOf("tr"), d.diller())
        // İlk kod "en" olsa da İngilizcenin paketi bu değil.
        assertEquals(uz, d.kur(uzVeri.inputStream(), "ru") {})
        assertEquals(listOf("tr", "uz-Latn"), d.diller())
        assertEquals("uz-Latn", d.secili)
        // İstenen dil pakette varsa o eklenir.
        d.kur(uzVeri.inputStream(), "en") {}
        assertEquals(listOf("tr", "uz-Latn", "en"), d.diller())
        assertEquals("en", d.secili)
    }

    @Test fun basarisizKurulumDilListesiniDegistirmez() {
        val d = depo()
        d.kur(trVeri.inputStream(), "tr") {}
        hata(Neden.TANINMADI) { d.kur(veri(9).inputStream(), "en") {} }
        assertEquals(listOf("tr"), d.diller())
        assertEquals("tr", d.secili)
    }

    @Test fun kuruluPakettenDilEklenir() {
        val d = depo()
        d.kur(trVeri.inputStream(), "tr") {}
        d.ekle("az"); d.ekle("az")
        assertEquals(listOf("tr", "az"), depo().diller())
        assertEquals("tr", d.secili)
        d.ekle("en") // paketi kurulu değil
        assertEquals(listOf("tr", "az"), d.diller())
    }

    // 1.0.1'den güncellemede dil listesi yoktur.
    @Test fun listeYoksaSeciliDilSayilir() {
        klasor.mkdirs()
        for (ad in listOf("tr-az.tzf", "surum")) File(klasor, ad).writeText(ad)
        assertEquals(listOf("tr"), depo().diller())
        File(klasor, "secili").writeText("az")
        assertEquals(listOf("az"), depo().diller())
        depo().kur(enVeri.inputStream(), "en") {}
        assertEquals(listOf("az", "en"), depo().diller())
        assertEquals("en", depo().secili)
    }

    @Test fun dillerYalnizKurulu() {
        val d = depo()
        d.kur(trVeri.inputStream(), "tr") {}; d.kur(enVeri.inputStream(), "en") {}
        d.dosya(en).delete()
        assertEquals(listOf("tr"), d.diller())
        assertEquals("tr", d.secili)
    }

    @Test fun kaldirPaketiYalnizSonDilleSiler() {
        val d = depo()
        d.kur(trVeri.inputStream(), "tr") {}; d.ekle("az"); d.kur(enVeri.inputStream(), "ru") {}
        assertTrue(d.kaldir("tr"))
        assertEquals(listOf("az", "ru"), d.diller())
        assertTrue(d.dosya(tr).isFile)
        assertTrue(d.kaldir("ru"))
        assertFalse(d.dosya(en).exists())
        // Seçili dil gidince kalana geçilir, geçiş kalıcıdır.
        assertEquals("az", File(klasor, "secili").readText())
        assertTrue(d.kaldir("az"))
        assertEquals(emptyList<Paket>(), depo().kurulu())
        assertEquals(emptyList<String>(), depo().diller())
        assertNull(depo().secili)
    }

    @Test fun ortakDilinPaketiBaskasiKullanirkenKalir() {
        val uzVeri = veri(5)
        val uz = paket("uz", uzVeri, "en", "uz-Latn")
        val d = DilDeposu(klasor, listOf(en, uz))
        d.kur(uzVeri.inputStream(), "uz-Latn") {}; d.ekle("en")
        // İngilizce şimdilik Özbekçe paketinden okunuyor.
        assertTrue(d.kaldir("uz-Latn"))
        assertEquals(listOf(uz), d.kurulu())
        // Kendi paketi gelince eskisi işe yaramaz; İngilizce kaldırılınca ikisi de silinir.
        d.kur(enVeri.inputStream(), "en") {}
        assertTrue(d.kaldir("en"))
        assertEquals(emptyList<Paket>(), d.kurulu())
    }

    @Test fun silinemeyenPaketBildirilir() {
        val d = depo()
        d.kur(trVeri.inputStream(), "tr") {}
        assumeTrue(klasor.setWritable(false) && !klasor.canWrite())
        try {
            assertFalse(d.kaldir("tr"))
            assertFalse(d.sil(tr))
            // Dil listede kalır; kullanıcı yeniden deneyebilir.
            assertEquals(listOf("tr"), d.diller())
        } finally { klasor.setWritable(true) }
        assertTrue(d.kaldir("tr"))
    }

    @Test fun silinemeyenYarimKopyaKuruluSayilmaz() {
        klasor.mkdirs()
        File(klasor, "tr-az.tzf").writeText("yarım")
        assumeTrue(klasor.setWritable(false) && !klasor.canWrite())
        try {
            assertEquals(emptyList<Paket>(), depo().kurulu())
            assertNull(depo().secili)
        } finally { klasor.setWritable(true) }
    }

    @Test fun gercekPaketListesi() {
        for (kod in Paketler.hepsi.flatMap { it.diller }) assertTrue(kod, kod in Paketler.dilIcin(kod)!!.diller)
        assertEquals("en-ru-uk", Paketler.dilIcin("en")!!.ad)
        val sha = Paketler.hepsi.map { it.sha }
        assertEquals(sha.size, sha.toSet().size)
        for (s in sha) assertTrue(s, s.matches(Regex("[0-9a-f]{64}")))
    }
}
