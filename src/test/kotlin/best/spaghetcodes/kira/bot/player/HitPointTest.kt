package best.spaghetcodes.kira.bot.player

import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals

class HitPointTest {

    /** Un joueur debout à l'origine. */
    private val body = AxisAlignedBB(-0.3, 0.0, -0.3, 0.3, 1.8, 0.3)

    private fun nearest(x: Double, y: Double, z: Double) = HitPoint.nearest(Vec3(x, y, z), body).run { Triple(xCoord, yCoord, zCoord) }

    private fun assertNear(expected: Triple<Double, Double, Double>, actual: Triple<Double, Double, Double>) {
        assertEquals(expected.first, actual.first, 1e-9, "$actual")
        assertEquals(expected.second, actual.second, 1e-9, "$actual")
        assertEquals(expected.third, actual.third, 1e-9, "$actual")
    }

    @Test
    fun `on level ground, it aims straight ahead at the near side`() {
        assertNear(Triple(0.15, 1.62, 0.0), nearest(3.0, 1.62, 0.0))
        assertNear(Triple(-0.15, 1.62, 0.15), nearest(-2.0, 1.62, 2.0))
    }

    @Test
    fun `an opponent in the air is hit in the legs, one below on the head`() {
        assertNear(Triple(0.15, 0.15, 0.0), nearest(2.5, -0.5, 0.0))
        assertNear(Triple(0.15, 1.65, 0.0), nearest(2.5, 2.8, 0.0))
    }

    @Test
    fun `when both overlap, it aims at the nearest side`() {
        assertNear(Triple(0.15, 1.62, 0.02), nearest(0.1, 1.62, 0.02))
    }
}
