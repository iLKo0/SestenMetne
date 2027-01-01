package tr.sestenmetne

import android.content.Context
import android.media.*
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Kullanıcıya gösterilecek hata: [metin] yazının kaynağı, [ek] içine konacaklar. */
class SesHatasi(val metin: Int, vararg val ek: Any) : Exception()

/** Ses/video dosyasını Android'in çözücüsüyle açar, 16 kHz mono parçalar halinde verir. */
object SesOkuyucu {
    /** [al] false dönerse durur. İkinci değer 0..1 ilerlemedir (süre bilinmiyorsa -1). */
    fun oku(c: Context, uri: Uri, al: (FloatArray, Int, Float) -> Boolean) {
        val x = MediaExtractor()
        var kod: MediaCodec? = null
        try {
            try { x.setDataSource(c, uri, null) } catch (_: Exception) { throw SesHatasi(R.string.dosya_acilamadi) }
            val iz = (0 until x.trackCount).firstOrNull { x.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
                ?: throw SesHatasi(R.string.dosyada_ses_yok)
            x.selectTrack(iz)
            val bicim = x.getTrackFormat(iz)
            val sure = if (bicim.containsKey(MediaFormat.KEY_DURATION)) bicim.getLong(MediaFormat.KEY_DURATION) else 0L
            kod = try { MediaCodec.createDecoderByType(bicim.getString(MediaFormat.KEY_MIME)!!).apply { configure(bicim, null, null, 0); start() } }
                catch (_: Exception) { throw SesHatasi(R.string.bicim_yok) }
            var donusturucu: Donusturucu? = null
            val bilgi = MediaCodec.BufferInfo()
            var girdiBitti = false
            while (true) {
                while (!girdiBitti) {
                    val i = kod.dequeueInputBuffer(0)
                    if (i < 0) break
                    run {
                        val n = x.readSampleData(kod.getInputBuffer(i)!!, 0)
                        if (n < 0) { kod.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); girdiBitti = true }
                        else { kod.queueInputBuffer(i, 0, n, x.sampleTime, 0); x.advance() }
                    }
                }
                val o = kod.dequeueOutputBuffer(bilgi, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) donusturucu = null
                if (o < 0) continue
                if (bilgi.size > 0) {
                    val d = donusturucu ?: kod.outputFormat.let { f ->
                        Donusturucu(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                            f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT)
                    }.also { donusturucu = it }
                    val b = kod.getOutputBuffer(o)!!.apply { position(bilgi.offset); limit(bilgi.offset + bilgi.size) }
                    val n = d.cevir(b)
                    val ilerleme = if (sure > 0) (bilgi.presentationTimeUs.toFloat() / sure).coerceIn(0f, 1f) else -1f
                    if (!al(d.cikti, n, ilerleme)) return
                }
                val son = bilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                kod.releaseOutputBuffer(o, false)
                if (son) return
            }
        } catch (_: IllegalStateException) {
            throw SesHatasi(R.string.cozme_hatasi)
        } finally {
            kod?.release(); x.release()
        }
    }
}

/** Kanalları birleştirir ve pencereli sinc süzgeciyle 16 kHz'e örnekler. Parçalar arasında durumunu korur. */
class Donusturucu(private val hiz: Int, private val kanal: Int, private val kayan: Boolean) {
    var cikti = FloatArray(0)
        private set
    private val oran = hiz / 16000.0
    private val kesim = minOf(1.0, 16000.0 / hiz) * 0.94
    private val yari = Math.ceil(16 / kesim).toInt()
    private val adim = 128
    // tablo[faz][k]: k. komşunun ağırlığı
    private val tablo = Array(adim + 1) { f ->
        val w = DoubleArray(2 * yari) { k ->
            val t = k - yari + 1 - f / adim.toDouble()
            val s = if (t == 0.0) 1.0 else Math.sin(Math.PI * t * kesim) / (Math.PI * t * kesim)
            if (Math.abs(t) >= yari) 0.0 else s * (0.5 + 0.5 * Math.cos(Math.PI * t / yari))
        }
        val top = w.sum()
        FloatArray(2 * yari) { (w[it] / top).toFloat() }
    }
    private var ham = FloatArray(yari) // başta sessizlik
    private var dolu = yari - 1
    private var konum = (yari - 1).toDouble()

    fun cevir(b: ByteBuffer): Int {
        b.order(ByteOrder.nativeOrder())
        val kare = b.remaining() / (if (kayan) 4 else 2) / kanal
        if (ham.size < dolu + kare) ham = ham.copyOf((dolu + kare) * 2)
        repeat(kare) {
            var t = 0f
            repeat(kanal) { t += if (kayan) b.float else b.short / 32768f }
            ham[dolu++] = t / kanal
        }
        if (hiz == 16000) {
            if (cikti.size < dolu) cikti = FloatArray(dolu * 2)
            val n = dolu - konum.toInt()
            System.arraycopy(ham, konum.toInt(), cikti, 0, n)
            dolu = konum.toInt()
            return n
        }
        val enCok = (kare / oran).toInt() + 2 + yari
        if (cikti.size < enCok) cikti = FloatArray(enCok * 2)
        var n = 0
        while (konum.toInt() + yari < dolu) {
            val i = konum.toInt()
            val w = tablo[((konum - i) * adim + 0.5).toInt()]
            var t = 0f
            val bas = i - yari + 1
            for (k in w.indices) t += ham[bas + k] * w[k]
            cikti[n++] = t
            konum += oran
        }
        val at = konum.toInt() - yari + 1
        if (at > 0) { System.arraycopy(ham, at, ham, 0, dolu - at); dolu -= at; konum -= at }
        return n
    }
}
