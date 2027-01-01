package tr.sestenmetne

import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.zip.GZIPInputStream

enum class Neden { TANINMADI, YER_YOK, OKUNAMADI }
class PaketHatasi(val neden: Neden) : Exception(neden.name)

/**
 * Kurulu dil paketleri: [klasor] içinde `<ad>.tzf`. Dosya bu adı ancak özeti doğrulanınca alır,
 * bu yüzden adı yeter; her seferinde yeniden özet hesaplanmaz.
 */
class DilDeposu(private val klasor: File, private val paketler: List<Paket>) {
    private val secim = File(klasor, "secili")
    // Bir pakette on iki dil olabilir; kullanıcının eklediği diller ayrıca tutulur, satır başına bir kod.
    private val liste = File(klasor, "diller")
    // 1.0.1 tr-az.tzf'yi doğrudan yazar, bu işareti en son koyardı; işaretsiz dosya yarım kopyadır. İşaret hiç
    // silinmez ve her kurulumdan önce konur; böylece bu sınıfın kurduğu paket yarım sanılamaz.
    private val isaret = File(klasor, "surum")
    private val eski = File(klasor, "tr-az.tzf")
    // Açılmış paket inen dosyadan biraz büyüktür; bunun dört katını aşan şey paket olamaz.
    private val sinir = 4 * paketler.maxOf { it.boyut }

    // Kilit yalnızca gerektiğinde alınır: süren bir kurulum arayüzü bekletmesin.
    init { if (yarimMi()) synchronized(KILIT) { yarimiSil() } }

    // Sıra önemli: önce paket, sonra işaret. Kurulum işareti önce koyduğu için arada yanlış yanıt çıkmaz.
    private fun yarimMi() = eski.isFile && !isaret.isFile
    private fun yarimiSil() = !yarimMi() || eski.delete()

    /** Seçili dil kodu; her zaman [diller] içindedir, hiç dil yoksa null. */
    var secili: String?
        get() {
            val d = diller()
            val kayit = oku(secim)
            return if (kayit in d) kayit else d.firstOrNull()
        }
        set(kod) {
            if (kod == null) secim.delete() else yaz(secim, kod)
        }

    /**
     * Kullanıcının eklediği, paketi kurulu diller; ekleme sırasıyla. Liste dosyası yoksa (1.0.1'den güncelleme)
     * o güne dek kullanılan tek dil.
     */
    fun diller(): List<String> {
        val kurulu = kurulu()
        val kodlar = kurulu.flatMapTo(HashSet()) { it.diller }
        return oku(liste)?.lines()?.filter { it in kodlar }
            ?: listOfNotNull(oku(secim)?.takeIf { it in kodlar } ?: kurulu.firstOrNull()?.let(::anaDil))
    }

    /** Kurulu bir paketin dilini listeye ekler; paketi yoksa bir şey yapmaz. Yazılamazsa [PaketHatasi] atar. */
    fun ekle(kod: String) = synchronized(KILIT) { if (paket(kod) != null) listele(diller() + kod) }

    /**
     * Dili listeden çıkarır; eklenmiş başka bir dilin kullanmadığı paketini de siler.
     * Yapılamazsa false döner ve dil listede kalır.
     */
    fun kaldir(kod: String): Boolean = synchronized(KILIT) {
        val kalan = diller() - kod
        val silindi = silinecek(kod).map { sil(it) }.all { it }
        if (silindi) try { listele(kalan) } catch (_: PaketHatasi) {}
        sec(secili)
        silindi && kod !in diller()
    }

    /** Dil kaldırılınca silinecek paketler. */
    fun silinecek(kod: String): List<Paket> {
        val gereken = (diller() - kod).mapNotNull { paket(it)?.ad }
        return kurulu().filter { kod in it.diller && it.ad !in gereken }
    }

    private fun listele(kodlar: List<String>) = dene(Neden.YER_YOK) { yaz(liste, kodlar.distinct().joinToString("\n")) }

    /** Paketin kendi dili: başka bir paketin önerildiği ortak diller (Özbekçe paketindeki İngilizce gibi) atlanır. */
    fun anaDil(p: Paket) = p.diller.firstOrNull { Paketler.dilIcin(it)?.ad == p.ad } ?: p.diller.first()

    private fun oku(f: File): String? = try { if (f.isFile) f.readText() else null } catch (_: IOException) { null }

    // Yarıda kesilirse eski içerik kalır.
    private fun yaz(f: File, s: String) {
        klasor.mkdirs()
        val yeni = File(klasor, "${f.name}.yeni")
        yeni.writeText(s)
        if (!yeni.renameTo(f)) throw IOException(f.name)
    }

    /** Yarım kalmış eski kopya, silinemediyse de kurulu sayılmaz. */
    fun kurulu(): List<Paket> = paketler.filter { dosya(it).isFile && (dosya(it) != eski || isaret.isFile) }

    /** Dilin kurulu paketi: önerilen paket kuruluysa o, değilse dili içeren ilk paket. */
    fun paket(kod: String): Paket? {
        val adaylar = kurulu().filter { kod in it.diller }
        val onerilen = Paketler.dilIcin(kod)?.ad
        return adaylar.find { it.ad == onerilen } ?: adaylar.firstOrNull()
    }

    fun dosya(p: Paket): File = File(klasor, "${p.ad}.tzf")

    /**
     * İndirilen .tzf.gz (ya da tarayıcının açtığı .tzf) dosyasını tanıyıp kurar; [g] kapatılmaz.
     * Paketteki [istenen] dili, pakette yoksa paketin kendi dilini ekler. [istenen] verildiyse eklenen dil seçilir;
     * verilmediyse yalnızca seçili dil yokken seçilir. [ilerleme], [g]'den o ana dek okunan bayt sayısını alır.
     * [kesinlestir], dosya okunup tanındıktan sonra, kurulmadan hemen önce bir kez sorulur; false dönerse hiçbir şey
     * kurulmaz ve [CancellationException] atılır. Başka hata olursa [PaketHatasi] atar.
     */
    fun kur(g: InputStream, istenen: String? = null, kesinlestir: () -> Boolean = { true }, ilerleme: (Long) -> Unit): Paket {
        var okunan = 0L
        val sayac = object : FilterInputStream(g) {
            override fun read() = super.read().also { if (it >= 0) okunan++ }
            override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, len).also { if (it > 0) okunan += it }
            override fun close() {}
        }
        klasor.mkdirs()
        geciciSil() // süreç yarıda öldürüldüyse kalanlar
        val gecici = dene(Neden.YER_YOK) { File.createTempFile(ONEK, SONEK, klasor) }
        // Okuma kilitsizdir: dosyayı veren uygulama takılırsa depoyu kullananlar beklemesin.
        try {
            val ozet = MessageDigest.getInstance("SHA-256")
            // Yazarken çıkan her hata yer sorunu, okurken çıkan her hata bozuk dosya sayılır.
            dene(Neden.YER_YOK) {
                FileOutputStream(gecici).use { cikti ->
                    dene(Neden.OKUNAMADI) { ac(sayac) }.use { akis ->
                        val tampon = ByteArray(1 shl 16)
                        var toplam = 0L
                        while (true) {
                            val n = dene(Neden.OKUNAMADI) { akis.read(tampon) }
                            ilerleme(okunan)
                            if (n < 0) break
                            toplam += n
                            if (toplam > sinir) throw PaketHatasi(Neden.TANINMADI)
                            ozet.update(tampon, 0, n)
                            cikti.write(tampon, 0, n)
                        }
                    }
                    cikti.fd.sync()
                }
            }
            val sha = ozet.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
            val p = paketler.find { it.sha == sha } ?: throw PaketHatasi(Neden.TANINMADI)
            if (!kesinlestir()) throw CancellationException()
            synchronized(KILIT) {
                // İşaret konamazsa kurulmaz: sonraki açılış paketi yarım sanıp silerdi.
                if (!yarimiSil() || !dene(Neden.YER_YOK) { isaret.createNewFile() || isaret.isFile }) throw PaketHatasi(Neden.YER_YOK)
                val (onceki, eklenmis) = secili to diller()
                if (!gecici.renameTo(dosya(p))) throw PaketHatasi(Neden.YER_YOK)
                val dil = istenen?.takeIf { it in p.diller } ?: anaDil(p)
                listele(eklenmis + dil)
                sec(if (istenen != null) dil else onceki ?: dil)
            }
            return p
        } finally {
            gecici.delete()
        }
    }

    /** Yarım kalan kurulumların geçici dosyalarını siler. Aynı anda tek kurulum sürer; bunu [Kurulum] sağlar. */
    fun geciciSil() {
        klasor.listFiles()?.filter { it.name.startsWith(ONEK) && it.name.endsWith(SONEK) }?.forEach { it.delete() }
    }

    /** Paketi siler; silinemediyse false. */
    fun sil(p: Paket): Boolean {
        val f = dosya(p)
        val silindi = f.delete() || !f.exists()
        // Seçili dil gittiyse kalanlardan biri kalıcı olarak seçilir.
        sec(secili)
        return silindi
    }

    // Seçim yazılamazsa asıl iş (kurma, silme) yine de tamamdır; secili eklenmiş bir dile düşer.
    private fun sec(kod: String?) {
        try { secili = kod } catch (_: IOException) {}
    }

    // İlk iki bayt gzip imzasıysa açarak okur.
    private fun ac(g: InputStream): InputStream {
        val b = BufferedInputStream(g)
        b.mark(2)
        val gzip = b.read() == 0x1f && b.read() == 0x8b
        b.reset()
        return if (gzip) GZIPInputStream(b, 1 shl 16) else b
    }

    private inline fun <T> dene(neden: Neden, blok: () -> T): T =
        try { blok() } catch (_: IOException) { throw PaketHatasi(neden) }

    private companion object {
        const val ONEK = "kurulum-"
        const val SONEK = ".tmp"
        // Paketler ile liste, seçim ve işaret birlikte değişir; araya başka bir değişiklik girmesin.
        val KILIT = Any()
    }
}
