package best.spaghetcodes.kira.bot.player

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FullTurnTest {

    private val turn = FullTurn()

    /** Fait le tour, avec un adversaire qui se décale de [drift] degrés à chaque demi-tick, et rend chaque pas. */
    private fun run(gap: Float, drift: Float = 0f): List<Float> {
        var left = gap
        val steps = ArrayList<Float>()
        turn.start(gap)
        while (steps.size < 200) {
            val step = turn.step(left) ?: break
            steps += step
            left = Math.IEEEremainder((left - step + drift).toDouble(), 360.0).toFloat()
        }
        assertTrue(abs(left) < 15, "encore $left degrés")
        assertFalse(turn.isActive)
        return steps
    }

    @Test
    fun `it makes a full turn and ends on the opponent`() {
        val steps = run(0f)
        assertEquals(360f, steps.sum(), 15f)
        assertTrue(steps.all { it > 0 }, "$steps")
    }

    @Test
    fun `it finds the opponent the short way first`() {
        assertEquals(450f, run(90f).sum(), 15f)
        assertEquals(-450f, run(-90f).sum(), 15f)
    }

    @Test
    fun `it leaves enough time to aim`() {
        // Bander l'arc prend un peu plus de quarante demi-ticks
        for (gap in listOf(0f, 90f, -90f, 179f)) assertTrue(run(gap).size <= 32, "$gap")
    }

    @Test
    fun `it follows an opponent who moves meanwhile`() {
        assertEquals(360f, run(0f, drift = 1f).sum(), 60f)
        assertEquals(360f, run(0f, drift = -1f).sum(), 60f)
    }

    @Test
    fun `it speeds up then slows down`() {
        val steps = run(0f)
        val fastest = steps.maxOrNull()!!
        assertTrue(steps.first() < fastest / 2 && steps.last() < fastest / 2, "$steps")
    }

    @Test
    fun `it stops when asked`() {
        turn.start(0f)
        turn.step(0f)
        turn.cancel()
        assertNull(turn.step(0f))
    }
}
