package tr.sestenmetne

import java.io.File
import java.io.InputStream

enum class Neden { TANINMADI, YER_YOK, OKUNAMADI }
class PaketHatasi(val neden: Neden) : Exception(neden.name)

class DilDeposu(private val klasor: File, private val paketler: List<Paket>) {
    var secili: String?
        get() = null
        set(kod) {}
    fun kurulu(): List<Paket> = emptyList()
    fun dosya(p: Paket): File = File(klasor, p.ad)
    fun kur(g: InputStream, ilerleme: (Long) -> Unit): Paket = throw PaketHatasi(Neden.TANINMADI)
    fun sil(p: Paket) {}
}
