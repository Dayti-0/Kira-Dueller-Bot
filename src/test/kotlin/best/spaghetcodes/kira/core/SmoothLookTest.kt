package best.spaghetcodes.kira.core

import best.spaghetcodes.kira.bot.player.FullTurn
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SmoothLookTest {

    private companion object {
        const val FRAMES_PER_TICK = 6
    }

    private val look = SmoothLook()

    /** Montre un regard qui vaut [yaw] à la fin de chaque tick, et rend l'angle de chaque image. */
    private fun shown(ticks: Int, yaw: (Int) -> Double): List<Double> = (0 until ticks).flatMap { tick ->
        look.tick(yaw(tick), 0.0)
        (0 until FRAMES_PER_TICK).map { look.show(yaw(tick), 0.0, it.toDouble() / FRAMES_PER_TICK).yaw }
    }

    private fun List<Double>.steps() = zipWithNext { a, b -> b - a }

    @Test
    fun `a sudden turn is spread over many frames`() {
        val angles = shown(30) { if (it < 5) 0.0 else 28.0 }
        val steps = angles.steps()
        assertTrue(steps.maxOf { abs(it) } < 3, "${steps.maxOrNull()}")
        assertTrue(steps.all { it > -1e-9 }, "Le regard ne revient jamais en arrière")
        assertEquals(28.0, angles.last(), 0.1)
    }

    @Test
    fun `a steady turn is shown at a steady pace`() {
        val steps = shown(40) { it * 10.0 }.steps().drop(20 * FRAMES_PER_TICK)
        assertTrue(steps.all { abs(it - 10.0 / FRAMES_PER_TICK) < 0.01 }, "$steps")
    }

    @Test
    fun `small corrections do not make it jump`() {
        // Le bot ne corrige sa visée qu'une fois à six degrés de l'adversaire
        val steps = shown(100) { it / 4 * 6.0 }.steps().drop(20 * FRAMES_PER_TICK)
        assertTrue(steps.zipWithNext { a, b -> abs(b - a) }.maxOrNull()!! < 0.2, "$steps")
    }

    @Test
    fun `a full turn more or less changes nothing`() {
        val angles = shown(20) { if (it < 10) 170.0 else -190.0 }
        assertTrue(angles.all { abs(Math.IEEEremainder(it - 170, 360.0)) < 1e-6 }, "$angles")
    }

    @Test
    fun `the first picture is not late`() {
        shown(10) { 0.0 }
        look.restart()
        look.tick(90.0, 10.0)
        val first = look.show(90.0, 10.0, 0.3)
        assertEquals(90.0 to 10.0, first.yaw to first.pitch)
    }

    @Test
    fun `a full turn is shown whole, even the fastest one`() {
        for (pace in FullTurn.Pace.values()) {
            val turn = FullTurn()
            turn.start(0f, pace)
            var yaw = 0f
            val yaws = List(40) {
                repeat(2) { turn.step(Math.IEEEremainder(-yaw.toDouble(), 360.0).toFloat())?.let { step -> yaw += step } }
                yaw.toDouble()
            }
            val angles = shown(yaws.size) { yaws[it] }
            look.restart()
            assertTrue(angles.steps().all { it > -1e-9 }, "$pace : l'image repart en arrière")
            assertEquals(yaws.last(), angles.last(), 0.1, "$pace")
        }
    }
}
