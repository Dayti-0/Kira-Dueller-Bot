package best.spaghetcodes.kira.bot.player

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SlowTurnTest {

    private companion object {
        const val USUAL = 14f
    }

    private val turn = SlowTurn()

    /** Demi-ticks qu'il faut pour se retourner de [angle] degrés. */
    private fun turnBy(angle: Float): List<Float> {
        var left = angle
        val steps = ArrayList<Float>()
        while (abs(left) > 1 && steps.size < 200) {
            turn.see(20.0, 0.0)
            val limit = turn.limit(left) ?: USUAL
            val step = left.coerceIn(-limit, limit)
            left -= step
            steps += step
        }
        return steps
    }

    private fun teleport() {
        turn.see(0.0, 0.0)
        turn.see(20.0, 0.0)
    }

    @Test
    fun `it turns slowly toward someone who teleported out of sight`() {
        teleport()
        val steps = turnBy(180f)
        // Entre une demi-seconde et une seconde, contre un tiers de seconde d'habitude
        assertTrue(steps.size in 20..40, "${steps.size} demi-ticks")
        assertTrue(steps.first() < steps.maxOrNull()!! / 2, "$steps")
    }

    @Test
    fun `it turns as usual once it sees them`() {
        teleport()
        turnBy(-120f)
        assertNull(turn.limit(90f))
    }

    @Test
    fun `looking away on purpose ends the slow turn`() {
        teleport()
        turn.limit(180f)
        turn.cancel()
        assertNull(turn.limit(120f))
    }

    @Test
    fun `someone still in sight is followed as usual`() {
        teleport()
        assertNull(turn.limit(40f))
    }

    @Test
    fun `someone who runs past is followed as usual`() {
        repeat(20) {
            turn.see(it * 0.6, 0.0)
            assertNull(turn.limit(150f))
        }
    }

    @Test
    fun `the first sight of an opponent is not a teleport`() {
        turn.see(20.0, 0.0)
        assertNull(turn.limit(150f))
        turn.reset()
        turn.see(50.0, 0.0)
        assertNull(turn.limit(150f))
    }
}
