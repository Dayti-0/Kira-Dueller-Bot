package best.spaghetcodes.kira.bot.player

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClickReserveTest {

    private val reserve = ClickReserve()

    /** Nombre de clics donnés en [ticks] ticks par un bot qui clique dès qu'il le peut. */
    private fun clicksIn(ticks: Int, pace: IntRange) = (1..ticks).count {
        reserve.refill(pace)
        reserve.isReady.also { isReady -> if (isReady) reserve.spend() }
    }

    @Test
    fun `several clicks in a row can land`() {
        assertEquals(5, clicksIn(5, 14..19))
    }

    @Test
    fun `the average never exceeds the configured cadence`() {
        for (pace in listOf(5..8, 14..19, 20..20)) {
            clicksIn(40, pace)
            val average = clicksIn(2000, pace) / 100.0
            assertTrue(abs(average - (pace.first + pace.last) / 2.0) < 0.1, "$pace : $average")
        }
    }

    @Test
    fun `a long rest does not pile up clicks`() {
        repeat(1000) { reserve.refill(5..5) }

        // Trois clics gardés, et un quatrième gagné entre-temps
        assertTrue(clicksIn(8, 5..5) in 3..5)
    }
}
