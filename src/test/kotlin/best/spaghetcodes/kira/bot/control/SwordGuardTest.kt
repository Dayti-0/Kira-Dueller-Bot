package best.spaghetcodes.kira.bot.control

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SwordGuardTest {

    private var time = 10_000L
    private val guard = SwordGuard(HitDelay())

    private fun pass(ms: Long) {
        time += ms
    }

    private fun isUp(parriesNow: Boolean = false, canStrike: Boolean = false) = guard.update(time, parriesNow, canStrike)

    /** Un clic qui touche, confirmé par le serveur un aller-retour plus tard. */
    private fun hit(): Boolean = guard.onClick(time, blocksAfter = true).also {
        pass(100)
        guard.onOpponentHurt(time)
    }

    @Test
    fun `the sword goes up with the click, before the server answers`() {
        assertTrue(guard.onClick(time, blocksAfter = true))
        assertTrue(isUp(canStrike = true))
    }

    @Test
    fun `it stays up while the opponent can hit back, then comes down`() {
        assertTrue(hit())
        assertTrue(isUp(canStrike = true))
        pass(100)
        assertTrue(isUp(canStrike = true))
        pass(100)
        assertFalse(isUp(canStrike = true))
    }

    @Test
    fun `once hit, there is nothing left to block`() {
        hit()
        guard.onHurt(time)
        assertFalse(isUp(parriesNow = true))
        // Protégé 500 ms, moins l'aller-retour et deux ticks d'avance
        pass(250)
        assertFalse(isUp(parriesNow = true))
        pass(50)
        assertTrue(isUp(parriesNow = true))
    }

    @Test
    fun `it comes down one tick before the next hit counts`() {
        hit()
        pass(300)
        assertTrue(isUp(parriesNow = true, canStrike = true))
        pass(50)
        assertFalse(isUp(parriesNow = true, canStrike = true))
        // Trop loin pour frapper : autant parer, si le bot a le droit de parer sans frapper
        assertFalse(isUp(canStrike = false))
        assertTrue(isUp(parriesNow = true, canStrike = false))
    }

    @Test
    fun `a click on a protected opponent does not raise the sword`() {
        // La canne vient de le toucher
        guard.onOpponentHurt(time)
        pass(200)
        assertFalse(guard.onClick(time, blocksAfter = true))
        pass(200)
        assertFalse(guard.onClick(time, blocksAfter = true))
        pass(50)
        assertTrue(guard.onClick(time, blocksAfter = true))
    }

    @Test
    fun `a click that missed is forgotten`() {
        assertTrue(guard.onClick(time, blocksAfter = true))
        pass(300)
        // Sans réponse du serveur, le bot n'attend pas une demi-seconde avant de frapper
        assertFalse(isUp(parriesNow = true, canStrike = true))
        assertTrue(guard.onClick(time, blocksAfter = true))
    }

    @Test
    fun `the sword does not stay up when no hit comes`() {
        val ticks = (1..20).map { isUp(parriesNow = true).also { pass(50) } }
        assertEquals(8, ticks.indexOf(false))
        assertEquals(18, ticks.count { it })
    }

    @Test
    fun `without a hit, the sword stays down`() {
        assertFalse(isUp())
    }

    @Test
    fun `the block after a hit is short`() {
        hit()
        pass(100)
        assertTrue(isUp())
        pass(50)
        assertFalse(isUp())
    }

    @Test
    fun `hit back, it goes up again for the next hit of the chain`() {
        hit()
        guard.onHurt(time)
        pass(250)
        assertFalse(isUp())
        pass(50)
        assertTrue(isUp())
        pass(200)
        assertFalse(isUp())
    }

    @Test
    fun `a hit the opponent cannot answer is not followed by a block`() {
        assertFalse(guard.onClick(time, blocksAfter = false))
        pass(100)
        guard.onOpponentHurt(time)
        assertFalse(isUp())
    }
}
