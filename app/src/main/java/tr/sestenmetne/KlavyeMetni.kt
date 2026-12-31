package tr.sestenmetne

/**
 * Bir kayıtta sesli klavyenin alana yazacağı metinler. [onceki]: imleçten önceki harf (alan boşsa null).
 * [oncekiler]: kayıt sırasında dil değiştiyse o ana kadar yazılanlar.
 * `bitisik` motordan gelir: metin öncekine boşluksuz mu bağlanır (Çince, Japonca, Tayca gibi).
 */
class KlavyeMetni(onceki: Char?, oncekiler: String = "") {
    private val bosluk = if (onceki == null || onceki.isWhitespace()) "" else " "
    private var kesin = ""
    /** Bu kayıtta alana kesin yazılan metnin tamamı; [oncekiler] dahil. */
    var eklenen = oncekiler
        private set

    fun yeniMi(duz: String) = duz != kesin

    /** Motorun kesin metni [duz] oldu; alana eklenecek kısmı (yoksa boş) verir. */
    fun kesinlesen(duz: String, bitisik: Boolean): String {
        val yeni = duz.removePrefix(kesin)
        if (yeni.isEmpty()) return ""
        // Sonraki parçaların arasındaki boşluğu motor koyar.
        val s = if (kesin.isEmpty() && !bitisik) bosluk + yeni else yeni
        kesin = duz; eklenen += s
        return s
    }

    /** Henüz kesinleşmemiş [metin], alanda görüneceği biçimiyle. */
    fun gecici(metin: String, bitisik: Boolean): String = (if (bitisik) "" else if (kesin.isEmpty()) bosluk else " ") + metin.trim()
}
