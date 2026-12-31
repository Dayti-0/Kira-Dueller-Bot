package best.spaghetcodes.kira.bot.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DigWatchTest {

    private val watch = DigWatch().apply { start(0L) }

    @Test
    fun `une planche a la hache de diamant a le temps de ceder`() {
        for (now in 0L..1000L step 50L) assertEquals("à $now ms", 0L, watch.pauseAfter(now, isSwinging = now >= 200L, ticksToBreak = 7.5f))
    }

    @Test
    fun `une planche a la hache de pierre a plus de temps qu'a la hache de diamant`() {
        assertEquals(0L, watch.pauseAfter(1700L, isSwinging = true, ticksToBreak = 15f))
        assertTrue(watch.pauseAfter(1700L, isSwinging = true, ticksToBreak = 7.5f) > 0L)
    }

    /** Vu dans un vrai duel UHC : la hache en main devant deux planches, le bras immobile pendant deux secondes et demie. */
    @Test
    fun `il renonce vite si le bras ne bouge pas`() {
        val gaveUpAt = (0L..3000L step 50L).first { watch.pauseAfter(it, isSwinging = it < 150L, ticksToBreak = 15f) > 0L }
        assertTrue("à $gaveUpAt ms", gaveUpAt in 500L..900L)
    }

    @Test
    fun `il laisse tout de suite un bloc incassable`() {
        assertTrue(watch.pauseAfter(50L, isSwinging = true, ticksToBreak = Float.POSITIVE_INFINITY) > 0L)
    }
}
