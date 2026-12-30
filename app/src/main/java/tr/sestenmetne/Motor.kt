package tr.sestenmetne

import android.content.Context
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Konuşma tanıma motoru. Arayüz motoru yalnızca buradan tanır; motor değişirse burası değişir. */
object Motor {
    init { System.loadLibrary("sesmotoru") }

    @JvmStatic private external fun yukle(klasor: String, cekirdek: Int)
    @JvmStatic private external fun olc(klasor: String, pcm: FloatArray, n: Int, cekirdek: Int): Int
    @JvmStatic external fun canliAc(): Long
    @JvmStatic external fun canliVer(t: Long, pcm: FloatArray, n: Int, bitir: Boolean): String
    @JvmStatic external fun canliKapat(t: Long)
    @JvmStatic external fun dosyaAc(): Long
    @JvmStatic external fun dosyaVer(t: Long, pcm: FloatArray, n: Int, bitir: Boolean): String
    @JvmStatic external fun dosyaKapat(t: Long)

    private fun ayar(c: Context) = c.getSharedPreferences("ayar", Context.MODE_PRIVATE)
    private fun klasor(c: Context) = File(c.noBackupFilesDir, "model")

    /** Modeli açar; ilk seferde telefona en uygun çekirdek sayısını da ölçer. */
    @Synchronized
    fun hazirla(c: Context) {
        val surum = c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime.toString()
        val k = klasor(c)
        val isaret = File(k, "surum")
        if (!isaret.exists() || isaret.readText() != surum) {
            k.mkdirs(); isaret.delete()
            for (ad in listOf("tr-az.tzf", "silero_vad.onnx", "tinypar.tpar"))
                c.assets.open(ad).use { g -> File(k, ad).outputStream().use { g.copyTo(it) } }
            isaret.writeText(surum)
        }
        if (ayar(c).getInt("cekirdek", 0) == 0) hizTesti(c) else yukle(k.path, ayar(c).getInt("cekirdek", 2))
    }

    class Olcum(val cekirdek: Int, val ms: Int, val kat: Float)

    /** 1, 2 ve 4 çekirdeği dener, en hızlısını kaydedip kullanır. */
    @Synchronized
    fun hizTesti(c: Context): List<Olcum> {
        val b = ByteBuffer.wrap(c.assets.open("ornek.pcm").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val bir = FloatArray(b.remaining()) { b.get(it) / 32768f }
        val pcm = FloatArray(bir.size * 4) { bir[it % bir.size] }
        val sonuc = listOf(1, 2, 4).filter { it <= Runtime.getRuntime().availableProcessors() }.map { n ->
            val ms = olc(klasor(c).path, pcm, pcm.size, n).coerceAtLeast(1)
            Olcum(n, ms, pcm.size / 16f / ms)
        }
        val iyi = sonuc.minBy { it.ms }.cekirdek
        ayar(c).edit().putInt("cekirdek", iyi).apply()
        yukle(klasor(c).path, iyi)
        return sonuc
    }
}
