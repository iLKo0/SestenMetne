package tr.sestenmetne

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.util.concurrent.LinkedBlockingQueue

/**
 * Mikrofonu dinler, motora verir. Uygulama ve sesli klavye ortak kullanır.
 * Mikrofon model yüklenirken de kaydeder, ilk sözcükler kaybolmaz.
 * Geri çağrılar ana iş parçacığında gelir; [iptal] sonrasında hiçbiri gelmez.
 */
class Dinleyici(
    private val c: Context,
    private val ara: (JSONObject) -> Unit,
    private val bitti: (sonuc: JSONObject, sesSn: Float, isMs: Long) -> Unit,
    private val hata: (Throwable) -> Unit,
    /** 50 ms'de bir ses düzeyi, 0..1. */
    private val ses: (Float) -> Unit = {},
) {
    private val ana = Handler(Looper.getMainLooper())
    @Volatile private var dur = false
    @Volatile private var iptal = false

    fun bitir() { dur = true }

    // Mikrofon kapanınca bir kez çağrılır.
    private var kapaninca: (() -> Unit)? = null
    private var kapandi = false

    /** Dinlemeyi keser. [kapaninca], mikrofon bırakılınca ana iş parçacığında çağrılır. */
    fun iptal(kapaninca: (() -> Unit)? = null) {
        iptal = true; dur = true
        synchronized(this) { if (!kapandi) this.kapaninca = kapaninca else kapaninca?.let { ana.post(it) } }
    }

    private fun bildir(f: () -> Unit) = ana.post { if (!iptal) f() }

    /** [dil] ile dinlemeye başlar. İzin çağırandan önce denetlenmiş olmalı. Mikrofon açılamazsa [SesHatasi] atar. */
    @SuppressLint("MissingPermission")
    fun basla(dil: String) {
        val mik = try {
            val enAz = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT, maxOf(enAz, 64000))
                .also { r ->
                    try { check(r.state == AudioRecord.STATE_INITIALIZED); r.startRecording(); check(r.recordingState == AudioRecord.RECORDSTATE_RECORDING) }
                    catch (e: Exception) { r.release(); throw e }
                }
        } catch (_: Exception) { throw SesHatasi(R.string.mik_acilamadi) }
        val kuyruk = LinkedBlockingQueue<FloatArray>()
        val son = FloatArray(0) // bitiş işareti
        Thread {
            while (!dur) {
                // Motora 200 ms'lik parçalar gider; ses düzeyi daha sık bildirilir.
                val p = FloatArray(3200); var n = 0; var r = 0
                while (n < p.size && !dur) {
                    r = mik.read(p, n, minOf(800, p.size - n), AudioRecord.READ_BLOCKING)
                    if (r <= 0) break
                    val s = sesDuzeyi(p, n, r); n += r
                    bildir { ses(s) }
                }
                if (n > 0) kuyruk.put(if (n == p.size) p else p.copyOf(n))
                if (r < 0) break
            }
            // stop hata atsa da mikrofon bırakılır, motor biter ve kapaninca çağrılır.
            runCatching { mik.stop() }; mik.release(); kuyruk.put(son)
            synchronized(this) { kapandi = true; kapaninca?.let { ana.post(it) } }
        }.start()
        Thread {
            var t = 0L
            try {
                t = Motor.canliBasla(c, dil)
                var ornek = 0L; var isMs = 0L; var tepe = 0f
                while (!iptal) {
                    // Motor geride kalırsa bekleyenleri birleştir.
                    val parcalar = mutableListOf(kuyruk.take()).also { kuyruk.drainTo(it) }
                    val sonMu = parcalar.last() === son
                    val pcm = FloatArray(parcalar.sumOf { it.size }); var i = 0
                    for (p in parcalar) { p.copyInto(pcm, i); i += p.size }
                    ornek += pcm.size
                    for (x in pcm) tepe = maxOf(tepe, Math.abs(x))
                    val t0 = SystemClock.elapsedRealtime()
                    val v = JSONObject(Motor.canliVer(t, pcm, pcm.size, sonMu))
                    isMs += SystemClock.elapsedRealtime() - t0
                    if (sonMu) {
                        android.util.Log.i("SestenMetne", "kayıt ${ornek / 16000f} sn, en yüksek ses $tepe")
                        if (tepe < SESSIZ && v.getString("duz").isBlank()) throw SesHatasi(R.string.mik_sessiz)
                        bildir { bitti(v, ornek / 16000f, isMs) }; break
                    }
                    bildir { ara(v) }
                }
            } catch (e: Throwable) { bildir { hata(e) } }
            finally { dur = true; if (t != 0L) Motor.canliKapat(t) }
        }.start()
    }

    private companion object { const val SESSIZ = 0.0005f }
}
