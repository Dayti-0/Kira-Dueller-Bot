package best.spaghetcodes.kira.bot.player

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Les touches qui gardent le cap pendant un tour complet. */
class CourseTest {

    /** Cap, en degrés vers la droite, où ces touches emmènent un joueur tourné de [turn] degrés vers la droite. */
    private fun heading(keys: Pair<Int, Int>, turn: Float): Double =
        turn - Math.toDegrees(atan2(keys.second.toDouble(), keys.first.toDouble()))

    @Test
    fun `the player keeps running the same way whatever he looks at`() {
        for (turn in -720..720 step 5) {
            val keys = Movement.turnedKeys(1, 0, turn.toFloat())
            assertTrue(keys != 0 to 0)
            val drift = Math.IEEEremainder(heading(keys, turn.toFloat()), 360.0)
            assertTrue(abs(drift) <= 23, "$turn degrés : $drift")
        }
    }

    @Test
    fun `turned to the right, he sidesteps to the left`() {
        assertEquals(1 to 0, Movement.turnedKeys(1, 0, 0f))
        assertEquals(0 to 1, Movement.turnedKeys(1, 0, 90f))
        assertEquals(-1 to 0, Movement.turnedKeys(1, 0, 180f))
        assertEquals(0 to -1, Movement.turnedKeys(1, 0, -90f))
        assertEquals(1 to 1, Movement.turnedKeys(1, 1, 360f))
    }

    @Test
    fun `without any key he does not start walking`() {
        assertEquals(0 to 0, Movement.turnedKeys(0, 0, 120f))
    }
}
