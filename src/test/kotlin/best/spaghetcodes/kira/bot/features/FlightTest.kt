package best.spaghetcodes.kira.bot.features

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

class FlightTest {

    private val arena = Arena(18.0, 30.0)

    /** Court comme le bot, poursuivi par des dangers qui vont droit sur lui. Rend la plus petite distance atteinte. */
    private fun chase(startX: Double, startZ: Double, seconds: Int, dangers: List<Pair<Double, Double>>, pace: Double): Double {
        val flight = Flight()
        var x = startX
        var z = startZ
        val hunters = dangers.map { doubleArrayOf(it.first, it.second) }
        var closest = Double.MAX_VALUE
        repeat(seconds * 20) {
            val angle = flight.choose(x, z, hunters.map { h -> Flight.Danger(h[0], h[1], pace, 3.0) }, arena.spaceFrom(x, z))
            val step = minOf(0.28, (arena.room(x, z, cos(angle), sin(angle), 5.0) - 0.4).coerceAtLeast(0.0))
            x += cos(angle) * step
            z += sin(angle) * step
            for (h in hunters) {
                val gap = hypot(x - h[0], z - h[1])
                closest = minOf(closest, gap)
                if (gap > pace) {
                    h[0] += (x - h[0]) / gap * pace
                    h[1] += (z - h[1]) / gap * pace
                }
            }
        }
        return closest
    }

    @Test
    fun `it runs straight away from a danger in the open`() {
        val angle = Flight().choose(0.0, 0.0, listOf(Flight.Danger(6.0, 0.0, 0.2, 3.0)), Arena(100.0, 100.0).spaceFrom(0.0, 0.0))
        assertTrue(cos(angle) < -0.8, "cap $angle")
    }

    @Test
    fun `slow monsters never catch it, even three of them`() {
        val closest = chase(0.0, 0.0, 15, listOf(8.0 to 0.0, 7.0 to 4.0, 7.0 to -4.0), pace = 0.17)
        assertTrue(closest > 3.5, "au plus près à $closest blocs")
    }

    @Test
    fun `it gets out of a corner instead of staying there`() {
        val closest = chase(15.0, 27.0, 10, listOf(6.0 to 18.0), pace = 0.17)
        assertTrue(closest > 3.0, "au plus près à $closest blocs")
    }

    @Test
    fun `an opponent almost as fast does not reach it within the time of a potion`() {
        val closest = chase(0.0, 0.0, 7, listOf(10.0 to 0.0), pace = 0.26)
        assertTrue(closest > 3.5, "au plus près à $closest blocs")
    }
}
