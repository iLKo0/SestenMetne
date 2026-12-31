package tr.sestenmetne

import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

enum class Neden { TANINMADI, YER_YOK, OKUNAMADI }
class PaketHatasi(val neden: Neden) : Exception(neden.name)

/**
 * Kurulu dil paketleri: [klasor] içinde `<ad>.tzf`. Dosya bu adı ancak özeti doğrulanınca alır,
 * bu yüzden adı yeter; her seferinde yeniden özet hesaplanmaz.
 */
class DilDeposu(private val klasor: File, private val paketler: List<Paket>) {
    private val secim = File(klasor, "secili")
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

    /** Seçili dil kodu; her zaman kurulu bir paketin dilidir, hiç paket yoksa null. */
    var secili: String?
        get() {
            val diller = kurulu().flatMap { it.diller }
            val kayit = try { if (secim.isFile) secim.readText() else null } catch (_: IOException) { null }
            return if (kayit in diller) kayit else diller.firstOrNull()
        }
        set(kod) {
            if (kod == null) secim.delete() else { klasor.mkdirs(); secim.writeText(kod) }
        }

    fun kurulu(): List<Paket> = paketler.filter { dosya(it).isFile }

    /** Dilin kurulu paketi: önerilen paket kuruluysa o, değilse dili içeren ilk paket. */
    fun paket(kod: String): Paket? {
        val adaylar = kurulu().filter { kod in it.diller }
        val onerilen = Paketler.dilIcin(kod)?.ad
        return adaylar.find { it.ad == onerilen } ?: adaylar.firstOrNull()
    }

    fun dosya(p: Paket): File = File(klasor, "${p.ad}.tzf")

    /**
     * İndirilen .tzf.gz (ya da tarayıcının açtığı .tzf) dosyasını tanıyıp kurar; [g] kapatılmaz.
     * [ilerleme], [g]'den o ana dek okunan bayt sayısını alır. Hata olursa [PaketHatasi] atar.
     */
    fun kur(g: InputStream, istenen: String? = null, ilerleme: (Long) -> Unit): Paket = synchronized(KILIT) {
        var okunan = 0L
        val sayac = object : FilterInputStream(g) {
            override fun read() = super.read().also { if (it >= 0) okunan++ }
            override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, len).also { if (it > 0) okunan += it }
            override fun close() {}
        }
        klasor.mkdirs()
        // Süreç yarıda öldürüldüyse kalan geçici dosyalar.
        klasor.listFiles()?.filter { it.name.startsWith(ONEK) && it.name.endsWith(SONEK) }?.forEach { it.delete() }
        val gecici = dene(Neden.YER_YOK) { File.createTempFile(ONEK, SONEK, klasor) }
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
            val sha = ozet.digest().joinToString("") { "%02x".format(it) }
            val p = paketler.find { it.sha == sha } ?: throw PaketHatasi(Neden.TANINMADI)
            // İşaret konamazsa kurulmaz: sonraki açılış paketi yarım sanıp silerdi.
            if (!yarimiSil() || !dene(Neden.YER_YOK) { isaret.createNewFile() || isaret.isFile }) throw PaketHatasi(Neden.YER_YOK)
            val onceki = secili
            if (!gecici.renameTo(dosya(p))) throw PaketHatasi(Neden.YER_YOK)
            sec(onceki ?: p.diller.first())
            p
        } finally {
            gecici.delete()
        }
    }

    fun sil(p: Paket): Boolean {
        dosya(p).delete()
        // Seçili dil gittiyse kalanlardan biri kalıcı olarak seçilir.
        sec(secili)
        return true
    }

    fun diller(): List<String> = emptyList()
    fun ekle(kod: String) {}
    fun kaldir(kod: String): Boolean = true

    // Seçim yazılamazsa asıl iş (kurma, silme) yine de tamamdır; secili kurulu bir dile düşer.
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
        // Aynı klasörü kullanan iki kurulum birbirinin geçici dosyasını silmesin.
        val KILIT = Any()
    }
}
