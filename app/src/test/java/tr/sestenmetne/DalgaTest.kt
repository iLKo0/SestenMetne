package tr.sestenmetne

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class DalgaTest {
    private fun ton(g: Double) = FloatArray(800) { (g * sin(2 * PI * 200 * it / 16000)).toFloat() }

    @Test fun duzey() {
        assertEquals(0f, sesDuzeyi(FloatArray(800), 0, 800), 0f)
        assertEquals(0f, sesDuzeyi(ton(0.001), 0, 800), 0f) // oda gürültüsü
        assertEquals(1f, sesDuzeyi(ton(1.0), 0, 800), 0f)
        val sesler = listOf(0.01, 0.03, 0.1).map { sesDuzeyi(ton(it), 0, 800) }
        assertEquals(sesler.sorted(), sesler); assertTrue("$sesler", sesler.all { it > 0.1f && it < 0.95f })
    }

    @Test fun yalnizVerilenParca() {
        val p = FloatArray(800) + ton(1.0)
        assertEquals(0f, sesDuzeyi(p, 0, 800), 0f); assertEquals(1f, sesDuzeyi(p, 800, 800), 0f); assertEquals(0f, sesDuzeyi(p, 0, 0), 0f)
    }

    @Test fun cubuklar() {
        for (ms in 0L..5000L step 37) for (i in 0 until CUBUK) {
            assertEquals(0f, cubukBoyu(i, 0f, ms), 0f)
            assertTrue(cubukBoyu(i, 1f, ms) in 0.01f..1f)
        }
        fun ort(i: Int) = (0L..5000L step 37).map { cubukBoyu(i, 1f, it) }.average()
        assertTrue(ort(CUBUK / 2) > 2 * ort(0))
    }
}
