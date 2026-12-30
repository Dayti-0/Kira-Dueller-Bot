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
    private fun run(gap: Float, drift: Float = 0f, pace: FullTurn.Pace = FullTurn.Pace.CALM, turns: Int = 1): List<Float> {
        var left = gap
        val steps = ArrayList<Float>()
        turn.start(gap, pace, turns)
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
    fun `every pace makes a full turn in the time it has`() {
        // Un saut dure vingt-quatre demi-ticks. Un joueur touché ne peut pas l'être de nouveau pendant vingt demi-ticks
        for ((pace, longest) in listOf(FullTurn.Pace.LEAP to 20, FullTurn.Pace.FLASH to 15)) {
            for (gap in listOf(0f, 40f, -40f)) {
                val steps = run(gap, pace = pace)
                assertEquals(360f + abs(gap), abs(steps.sum()), 15f, "$pace")
                assertTrue(steps.size <= longest, "$pace, $gap : ${steps.size}")
            }
        }
    }

    @Test
    fun `it can make two turns without slowing down in between`() {
        val steps = run(0f, turns = 2)
        assertEquals(720f, steps.sum(), 15f)
        assertTrue(steps.size <= 44, "${steps.size}")
    }

    @Test
    fun `it stops when asked`() {
        turn.start(0f)
        turn.step(0f)
        turn.cancel()
        assertNull(turn.step(0f))
    }
}
