package best.spaghetcodes.kira.bot.features

import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OpenSpaceTest {

    private val arena = Arena(18.0, 30.0)

    @Test
    fun `the room left is right from where the walls were measured`() {
        val space = arena.spaceFrom(10.0, -22.0)
        assertEquals(8.0, space.room(10.0, -22.0, 1.0, 0.0, 50.0), 1e-6)
        assertEquals(8.0, space.room(10.0, -22.0, 0.0, -1.0, 50.0), 1e-6)
        assertEquals(12.0, space.room(10.0, -22.0, 0.0, 1.0, 12.0), 1e-6, "pas plus que ce qui est demandé")
    }

    @Test
    fun `it stays right a few blocks further`() {
        val space = arena.spaceFrom(5.0, -20.0)
        for ((x, z) in listOf(9.0 to -20.0, 5.0 to -25.0, 8.0 to -17.0, 1.0 to -23.0)) {
            for (degrees in 0 until 360 step 10) {
                val angle = Math.toRadians(degrees.toDouble())
                val real = arena.room(x, z, cos(angle), sin(angle), 12.0)
                val seen = space.room(x, z, cos(angle), sin(angle), 12.0)
                // Un coin entre deux directions relevées est vu un peu coupé, jamais plus grand qu'il n'est
                assertTrue(seen in real - 2.5..real + 1e-6, "$degrees degrés depuis ($x, $z) : $seen au lieu de $real")
            }
        }
    }

    @Test
    fun `a wall in the middle of the arena counts too`() {
        val space = OpenSpace(0.0, 0.0) { dx, dz -> if (dx > 0.5) 3 / dx else arena.room(0.0, 0.0, dx, dz, 20.0) }
        assertEquals(3.0, space.room(0.0, 0.0, 1.0, 0.0, 12.0), 1e-6)
        assertEquals(12.0, space.room(0.0, 0.0, -1.0, 0.0, 12.0), 1e-6)
    }
}
