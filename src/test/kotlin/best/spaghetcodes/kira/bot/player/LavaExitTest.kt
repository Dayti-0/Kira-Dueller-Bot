package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.bot.player.Walk.Input
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Une lave ronde de trois blocs, le regard vers les z croissants, et l'adversaire devant. */
class LavaExitTest {

    private val ahead = Input(forward = 1, left = 0, jumps = false)

    @Test
    fun `wading covers less than a block a second`() {
        // Mesuré dans les duels : 0,04 bloc par tick, même en courant
        val walk = Walk(0.0, 64.0, 0.0, ground = 64.0)
        repeat(40) { walk.wade(ahead) }
        val z = walk.z
        repeat(20) { walk.wade(ahead) }
        assertEquals(0.78, walk.z - z, 0.03)
    }

    @Test
    fun `he leaves by the nearest edge even if the opponent is on the other side`() {
        assertEquals(-1, find(0.0, -1.5)!!.input.forward)
        assertEquals(1, find(0.0, 1.5)!!.input.forward)
        // La gauche est du côté des x croissants
        assertEquals(1, find(2.0, 0.0)!!.input.left)
    }

    @Test
    fun `from the middle he keeps going where the strategy wanted`() {
        assertEquals(1, find(0.0, 0.0)!!.input.forward)
    }

    @Test
    fun `a wall on the near side sends him another way`() {
        val way = find(0.0, -1.5) { input, _ -> input.forward >= 0 }!!
        assertTrue(way.input.forward >= 0)
        assertNull(find(0.0, -1.5) { _, _ -> false })
    }

    private fun find(x: Double, z: Double, isOpen: (Input, Double) -> Boolean = { _, _ -> true }) = LavaExit.find(
        ahead, { Walk(x, 64.0, z, ground = 64.0) },
        isInLava = { hypot(it.x, it.z) < 3.0 },
        isOut = { hypot(it.x, it.z) > 3.2 },
        isOpen = isOpen
    )
}
