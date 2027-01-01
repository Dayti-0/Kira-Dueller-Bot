package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.bot.player.Walk.Input
import best.spaghetcodes.kira.utils.SafeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Le joueur regarde vers les z croissants : « reculer » va vers les z décroissants, et « gauche » vers les x croissants. */
class BorderGuardTest {

    private val zone = SafeZone(-20.0, -20.0, 20.0, 20.0)
    private val back = Input(forward = -1, left = 0, jumps = false)

    private fun at(x: Double, z: Double) = Walk(x, 64.0, z, ground = 64.0)

    private fun best(from: Walk, wanted: Input, isOpen: (Input) -> Boolean = { true }) = BorderGuard.best(from, wanted, zone, isOpen)

    /** Marche pendant [ticks] en suivant ses choix, comme dans le jeu. */
    private fun follow(from: Walk, wanted: Input, ticks: Int, zone: (Int) -> SafeZone = { this.zone }): Walk = from.apply {
        repeat(ticks) { tick -> step(BorderGuard.best(this, wanted, zone(tick)) { true }) }
    }

    @Test
    fun `far from the edge, the keys do not change`() = assertSame(back, best(at(0.0, 0.0), back))

    @Test
    fun `walking back stops before the edge`() {
        val end = follow(at(0.0, -15.0), back, ticks = 60)
        assertTrue(end.z in -20.0..-18.0, "${end.z}")
    }

    @Test
    fun `a diagonal retreat goes on along the edge`() {
        val end = follow(at(0.0, -18.5), Input(forward = -1, left = 1, jumps = false), ticks = 40)
        assertTrue(end.z >= -20.0, "${end.z}")
        assertTrue(end.x > 5, "${end.x}")
    }

    @Test
    fun `it leaves the edge that closes on him`() {
        // Un bloc toutes les deux secondes
        val end = follow(at(0.0, -19.0), back, ticks = 200) { tick -> SafeZone(-20.0, -20.0 + tick / 40.0, 20.0, 20.0) }
        assertTrue(end.z >= -15.5, "${end.z}")
    }

    @Test
    fun `pushed outside, he comes straight back in`() {
        val end = follow(at(0.0, -22.0), Input(0, 0, false), ticks = 12)
        // Un demi-bloc plus loin, s'arrêter là coûterait plus que de rentrer tout à fait
        assertTrue(end.z >= -20.5, "${end.z}")
    }

    @Test
    fun `charging inwards is left alone`() {
        val charge = Input(forward = 1, left = 0, jumps = false)
        assertSame(charge, best(at(0.0, -19.9), charge))
    }

    @Test
    fun `a wall leaves the other ways`() {
        val way = best(at(0.0, -22.0), back) { it.forward <= 0 }
        assertEquals(0, way.forward)
    }
}
