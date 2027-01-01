package best.spaghetcodes.kira.bot.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WaterHopTest {

    private val run = Walk.Input(1, 0, false)
    private val dry = { _: Int, _: Int -> false }

    /** Court vers les z croissants et saute quand il le faut. Renvoie les z où ses pieds sont dans l'eau. */
    private fun cross(water: IntRange): List<Double> {
        val walk = Walk(0.5, 0.0, 0.0, 0.0)
        val wet = mutableListOf<Double>()
        repeat(40) {
            val hops = WaterHop.isTimeToHop(walk, run, { _, z -> z in water }, dry)
            walk.step(Walk.Input(1, 0, hops))
            if (walk.y < 0.6 && (walk.z + 0.3).toInt() >= water.first && (walk.z - 0.3) < water.last + 1) wet += walk.z
        }
        return wet
    }

    @Test
    fun `une eau d'un bloc se saute sans y toucher`() = assertEquals(emptyList(), cross(4..4))

    @Test
    fun `dans une eau plus large, il retombe le plus loin possible`() = assertTrue(cross(4..12).first() > 6.0)

    @Test
    fun `pas de saut sans eau devant lui`() =
        assertFalse(WaterHop.isTimeToHop(Walk(0.5, 0.0, 0.0, 0.0), run, { _, z -> z < -1 }, dry))

    @Test
    fun `pas de saut qui retombe dans la lave`() {
        val walk = Walk(0.5, 0.0, 0.0, 0.0)
        repeat(40) {
            assertFalse(WaterHop.isTimeToHop(walk, run, { _, z -> z == 4 }, { _, z -> z in 5..9 }))
            walk.step(run)
        }
    }
}
