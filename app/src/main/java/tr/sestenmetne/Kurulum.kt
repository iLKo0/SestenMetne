package tr.sestenmetne

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Log
import java.io.InputStream
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dil paketinin kurulumu. Ekrana bağlı değildir: ekran dönse ya da kapansa da sürer, sonucu bekler.
 * Yalnızca ana iş parçacığından kullanılır.
 */
object Kurulum {
    /** [neden] null ise [istenen] seçilirken verilen dosyadan [eklenen] dil kuruldu. */
    class Sonuc(val istenen: String, val eklenen: String?, val neden: Neden?)

    /** Başlatılmış kurulum. [karar]ı vazgeçen de kesinleştiren de ister; ilk alan kazanır. */
    private class Gorev {
        val karar = AtomicBoolean()
        @Volatile var akis: InputStream? = null
        fun al() = karar.compareAndSet(false, true)
    }
    /** Süren kurulum; vazgeçilenin sonradan söyledikleri sayılmaz. */
    private var gorev: Gorev? = null

    /** Kurulan dil; kurulum sürmüyorsa null. */
    var suren: String? = null
        private set
    var yuzde = 0
        private set
    /** Son kurulumun ekranda henüz kapatılmamış sonucu. */
    var sonuc: Sonuc? = null
    /** Öndeki ekran; ilerleme ve sonuç değiştikçe çağrılır. */
    var dinle: (() -> Unit)? = null

    private val ana = Handler(Looper.getMainLooper())

    private fun ayar(c: Context) = c.getSharedPreferences("ayar", Context.MODE_PRIVATE)

    /**
     * İndirilmek üzere seçilen dil. Kalıcıdır: tarayıcıdayken uygulama kapansa da dönünce kalınan yerden sürer.
     */
    fun hedef(c: Context): String? = ayar(c).getString("hedef_dil", null)?.takeIf { it in Diller.hepsi }
    fun hedefle(c: Context, kod: String?) = ayar(c).edit().putString("hedef_dil", kod).remove("indirme").apply()

    /** Hedefteki dilin indirmesi başlatıldı mı? */
    fun indiriliyor(c: Context) = hedef(c) != null && ayar(c).getBoolean("indirme", false)
    fun indirmeBasladi(c: Context) = ayar(c).edit().putBoolean("indirme", true).apply()

    /** [u] dosyasını kurar. Süren bir kurulum varken bir şey yapmaz. */
    fun basla(c: Context, u: Uri, istenen: String) {
        if (suren != null) return
        suren = istenen; yuzde = 0; sonuc = null
        val bu = Gorev(); gorev = bu
        val app = c.applicationContext
        Thread {
            val s = try {
                val d = Motor.depo(app)
                val boyut = boyut(app, u) ?: Paketler.dilIcin(istenen)!!.boyut
                var son = 0
                val g = app.contentResolver.openInputStream(u) ?: throw PaketHatasi(Neden.OKUNAMADI)
                bu.akis = g
                val p = g.use {
                    // Dosya açılırken vazgeçildiyse iptal kapatacak akış bulamamıştır.
                    if (bu.karar.get()) throw CancellationException()
                    d.kur(it, istenen, bu::al) { okunan ->
                        val y = (okunan * 100 / boyut).toInt().coerceIn(0, 100)
                        if (y != son) { son = y; ana.post { if (gorev === bu) { yuzde = y; dinle?.invoke() } } }
                    }
                }
                // Seçim yazılamadıysa bile kullanıcıya doğru dil söylensin.
                Sonuc(istenen, if (istenen in p.diller) istenen else d.anaDil(p), null)
            } catch (e: Exception) {
                // Dosyayı veren uygulama her türden hata atabilir.
                Log.w("SestenMetne", "dil kurulamadı", e)
                Sonuc(istenen, null, (e as? PaketHatasi)?.neden ?: Neden.OKUNAMADI)
            }
            ana.post {
                if (gorev !== bu) return@post
                if (s.neden == null) hedefle(app, null)
                gorev = null; suren = null; sonuc = s
                dinle?.invoke()
            }
        }.start()
    }

    /**
     * Süren kurulumdan vazgeçer; dosyayı veren uygulama hiç yanıt vermese de ekran hemen serbest kalır, hedef dil durur.
     * Dosya okunmuş, kurulum kesinleşmişse bir şey yapmaz; sonucu birazdan gelir.
     */
    fun iptal(c: Context) {
        val bu = gorev ?: return
        if (!bu.al()) return
        gorev = null; suren = null
        Motor.depo(c).geciciSil()
        // Okuyanı uyandırır. Kapatmanın kendisi de takılabilir, arayüz onu beklemez.
        Thread { runCatching { bu.akis?.close() } }.start()
        dinle?.invoke()
    }

    private fun boyut(c: Context, u: Uri): Long? = runCatching {
        c.contentResolver.query(u, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
    }.getOrNull()?.takeIf { it > 0 }
}
