package tr.sestenmetne

import org.junit.Assert.assertEquals
import org.junit.Test

class KlavyeMetniTest {
    @Test fun turkceBosluklar() {
        val m = KlavyeMetni('a')
        assertEquals(" mer", m.gecici("mer", false))
        assertEquals(" Merhaba.", m.kesinlesen("Merhaba.", false))
        assertEquals(" na", m.gecici(" na ", false))
        assertEquals("", m.kesinlesen("Merhaba.", false))
        assertEquals(" Nasılsın?", m.kesinlesen("Merhaba. Nasılsın?", false))
        assertEquals(" Merhaba. Nasılsın?", m.eklenen)
    }

    @Test fun bosAlandaVeBosluktanSonraBoslukYok() {
        for (c in listOf(null, ' ', '\n')) {
            assertEquals("mer", KlavyeMetni(c).gecici("mer", false))
            assertEquals("Merhaba.", KlavyeMetni(c).kesinlesen("Merhaba.", false))
        }
    }

    @Test fun bosluksuzDildeAraBosluksuz() {
        // Alandaki yazı, ilk kesin söz ve sonraki geçici söz birbirine bitişir.
        val m = KlavyeMetni('a')
        assertEquals("你好", m.gecici("你好", true))
        assertEquals("你好。", m.kesinlesen("你好。", true))
        assertEquals("今天", m.gecici("今天", true))
        assertEquals("今天。", m.kesinlesen("你好。今天。", true))
        assertEquals("你好。今天。", m.eklenen)
    }

    // Çince konuşma içinde Latin harfli söz: karar her parça için motordan gelir.
    @Test fun kararHerParcaIcinAyri() {
        val m = KlavyeMetni('a')
        assertEquals(" OK.", m.kesinlesen("OK.", false))
        assertEquals("好", m.gecici("好", true))
        assertEquals(" Yes", m.gecici("Yes", false))
    }
}
