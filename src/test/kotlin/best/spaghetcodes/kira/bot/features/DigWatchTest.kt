package best.spaghetcodes.kira.bot.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DigWatchTest {

    private val watch = DigWatch().apply { start(0L, PLANK) }

    /** L'heure où il lâche le bloc, ou null. */
    private fun gaveUpAt(from: Long, until: Long, isSwinging: (Long) -> Boolean = { true }, ticksToBreak: (Long) -> Float): Long? =
        (from..until step 25L).firstOrNull { watch.givesUp(it, isSwinging(it - from), ticksToBreak(it - from)) }

    @Test
    fun `une planche a la hache de diamant a le temps de ceder`() {
        assertEquals(null, gaveUpAt(0L, 1000L, { it >= 200L }) { 7.5f })
    }

    @Test
    fun `une planche a la hache de pierre a plus de temps qu'a la hache de diamant`() {
        assertEquals(null, gaveUpAt(0L, 1700L) { 15f })
        watch.start(5000L, PLANK)
        assertTrue(gaveUpAt(5000L, 6700L) { 7.5f } != null)
    }

    /** Vu dans un vrai duel UHC : la hache en main devant deux planches, le bras immobile pendant deux secondes et demie. */
    @Test
    fun `il renonce vite si le bras ne bouge pas`() {
        val at = gaveUpAt(0L, 3000L, { it < 150L }) { 15f }
        assertTrue("à $at ms", at in 500L..900L)
        assertTrue(watch.isRefused(at!! + 1000L, OTHER))
    }

    @Test
    fun `il laisse un bloc incassable, mais pas ses voisins`() {
        assertEquals(0L, gaveUpAt(0L, 100L) { Float.POSITIVE_INFINITY })
        assertTrue(watch.isRefused(10_000L, PLANK))
        assertFalse(watch.isRefused(10_000L, OTHER))
    }

    /** Vu dans un vrai duel UHC : une planche cassée en sautant, et quinze secondes à taper l'abri à l'épée. */
    @Test
    fun `une planche cassee en l'air a cinq fois plus de temps`() {
        assertEquals(null, gaveUpAt(0L, 2000L) { if (it < 1700L) 37.5f else 7.5f })
    }

    @Test
    fun `une planche qui resiste est vite reessayee, un mur de l'arene finit par etre laisse`() {
        var now = 0L
        val pauses = (1..7).map {
            watch.start(now, PLANK)
            val at = gaveUpAt(now, now + 5000L) { 7.5f }!!
            now = (at..at + 20_000L step 25L).first { time -> !watch.isRefused(time, PLANK) }
            now - at
        }
        assertTrue("$pauses", pauses.first() <= 500L && pauses.last() == 15_000L)
    }

    private companion object {
        const val PLANK = "planche"
        const val OTHER = "voisine"
    }
}
