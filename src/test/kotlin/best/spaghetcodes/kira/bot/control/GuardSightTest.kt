package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.control.GuardSight.Point
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

class GuardSightTest {

    private val start = Point(0.0, 0.0)

    /** Un regard à 0° va vers les z positifs. */
    private fun foresee(speed: Double, onGround: Boolean) = GuardSight.foresee(start, Point(0.0, speed), 0f, onGround, 3)

    @Test
    fun `a running player keeps running`() {
        val place = foresee(speed = 0.28, onGround = true)
        assertTrue(abs(place.x) < 1e-9)
        assertTrue(abs(place.z - 0.84) < 0.02, "${place.z}")
    }

    @Test
    fun `a player pushed back in the air does not come back at once`() {
        assertTrue(foresee(speed = -0.5, onGround = false).z < -1.1)
    }

    @Test
    fun `on the ground, he is soon running again`() {
        val place = foresee(speed = -0.3, onGround = true)
        assertTrue(place.z > -0.1, "${place.z}")
    }
}
