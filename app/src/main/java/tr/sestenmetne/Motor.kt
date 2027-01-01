package tr.sestenmetne

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Konuşma tanıma motoru. Arayüz motoru yalnızca buradan tanır; motor değişirse burası değişir. */
object Motor {
    init { System.loadLibrary("sesmotoru") }

    @JvmStatic private external fun yukle(klasor: String, model: String, cekirdek: Int)
    @JvmStatic private external fun olc(klasor: String, model: String, dil: String, pcm: FloatArray, n: Int, cekirdek: Int): Int
    @JvmStatic private external fun canliAc(dil: String): Long
    @JvmStatic external fun canliVer(t: Long, pcm: FloatArray, n: Int, bitir: Boolean): String
    @JvmStatic external fun canliKapat(t: Long)
    @JvmStatic private external fun dosyaAc(dil: String): Long
    @JvmStatic external fun dosyaVer(t: Long, pcm: FloatArray, n: Int, bitir: Boolean): String
    @JvmStatic external fun dosyaKapat(t: Long)

    private fun ayar(c: Context) = c.getSharedPreferences("ayar", Context.MODE_PRIVATE)
    private fun klasor(c: Context) = File(c.noBackupFilesDir, "model")

    fun depo(c: Context) = DilDeposu(klasor(c), Paketler.hepsi)

    private fun model(c: Context, dil: String): String =
        depo(c).run { paket(dil)?.let { dosya(it).path } } ?: throw SesHatasi(R.string.paket_yok, Diller.ad(c, dil))

    /**
     * [dil] için modeli açar; ilk seferde telefona en uygun çekirdek sayısını da ölçer.
     * Dilin paketi kurulu değilse [SesHatasi] atar.
     */
    @Synchronized
    fun hazirla(c: Context, dil: String) {
        val m = model(c, dil)
        ortakDosyalar(c)
        val n = ayar(c).getInt("cekirdek", 0)
        if (n == 0) hizTesti(c, dil) else yukle(klasor(c).path, m, n)
        Log.i("SestenMetne", "motor hazır: $dil")
    }

    /** Dilden bağımsız dosyalar; uygulama güncellenince yenilenir. Kurulu dil paketlerine dokunmaz. */
    private fun ortakDosyalar(c: Context) {
        val surum = c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime.toString()
        val k = klasor(c)
        val isaret = File(k, "ortak-surum")
        if (isaret.exists() && isaret.readText() == surum) return
        // Dil kurarken olduğu gibi, yazarken çıkan hata yer sorunu sayılır.
        try {
            k.mkdirs(); isaret.delete()
            for (ad in listOf("silero_vad.onnx", "tinypar.tpar"))
                c.assets.open(ad).use { g -> File(k, ad).outputStream().use { g.copyTo(it) } }
            isaret.writeText(surum)
        } catch (e: IOException) {
            Log.w("SestenMetne", "ortak dosyalar yazılamadı", e)
            throw SesHatasi(R.string.kur_yer_yok)
        }
    }

    // Hazırlama ve açma tek kilitte: araya giren başka iş parçacığı modeli değiştiremesin.
    /** Canlı dinleme açar; [canliKapat] ile kapatılır. */
    @Synchronized
    fun canliBasla(c: Context, dil: String): Long { hazirla(c, dil); return canliAc(dil) }

    /** Dosya çevirisi açar; [dosyaKapat] ile kapatılır. */
    @Synchronized
    fun dosyaBasla(c: Context, dil: String): Long { hazirla(c, dil); return dosyaAc(dil) }

    class Olcum(val cekirdek: Int, val ms: Int, val kat: Float)

    /** 1, 2 ve 4 çekirdeği [dil] modeliyle dener, en hızlısını kaydedip kullanır. */
    @Synchronized
    fun hizTesti(c: Context, dil: String): List<Olcum> {
        val m = model(c, dil)
        ortakDosyalar(c)
        val b = ByteBuffer.wrap(c.assets.open("ornek.pcm").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val bir = FloatArray(b.remaining()) { b.get(it) / 32768f }
        val pcm = FloatArray(bir.size * 4) { bir[it % bir.size] }
        val sonuc = listOf(1, 2, 4).filter { it <= Runtime.getRuntime().availableProcessors() }.map { n ->
            val ms = olc(klasor(c).path, m, dil, pcm, pcm.size, n).coerceAtLeast(1)
            Olcum(n, ms, pcm.size / 16f / ms)
        }
        val iyi = sonuc.minBy { it.ms }.cekirdek
        ayar(c).edit().putInt("cekirdek", iyi).apply()
        yukle(klasor(c).path, m, iyi)
        return sonuc
    }
}
