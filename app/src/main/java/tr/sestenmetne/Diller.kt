package tr.sestenmetne

import java.util.Locale

/** Konuşma dillerinin adları, aranması ve telefon diliyle eşleşmesi. */
object Diller {
    val hepsi: List<String> = emptyList()
    fun telefon(l: Locale): String = ""
    fun kendiAdi(kod: String): String = ""
    fun ad(kod: String, arayuz: Locale): String = ""
    fun uyar(sorgu: String, kod: String, vararg adlar: String): Boolean = false
}
