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

    private fun isUp(isThreatened: Boolean = false, canStrike: Boolean = false) = guard.update(time, isThreatened, canStrike)

    /** Un clic qui touche, confirmé par le serveur un aller-retour plus tard. */
    private fun hit(): Boolean = guard.onClick(time).also {
        pass(100)
        guard.onOpponentHurt(time)
    }

    @Test
    fun `the sword goes up with the click, before the server answers`() {
        assertTrue(guard.onClick(time))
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
        assertFalse(isUp(isThreatened = true))
        // Protégé 500 ms, moins l'aller-retour
        pass(350)
        assertFalse(isUp(isThreatened = true))
        pass(50)
        assertTrue(isUp(isThreatened = true))
    }

    @Test
    fun `it comes down one tick before the next hit counts`() {
        hit()
        pass(300)
        assertTrue(isUp(isThreatened = true, canStrike = true))
        pass(50)
        assertFalse(isUp(isThreatened = true, canStrike = true))
        // Trop loin pour frapper : autant parer
        assertTrue(isUp(isThreatened = true, canStrike = false))
    }

    @Test
    fun `a click on a protected opponent does not raise the sword`() {
        // La canne vient de le toucher
        guard.onOpponentHurt(time)
        pass(200)
        assertFalse(guard.onClick(time))
        pass(200)
        assertFalse(guard.onClick(time))
        pass(50)
        assertTrue(guard.onClick(time))
    }

    @Test
    fun `a click that missed is forgotten`() {
        assertTrue(guard.onClick(time))
        pass(300)
        // Sans réponse du serveur, le bot n'attend pas une demi-seconde avant de frapper
        assertFalse(isUp(isThreatened = true, canStrike = true))
        assertTrue(guard.onClick(time))
    }

    @Test
    fun `the sword does not stay up when no hit comes`() {
        val ticks = (1..20).map { isUp(isThreatened = true).also { pass(50) } }
        assertEquals(8, ticks.indexOf(false))
        assertEquals(18, ticks.count { it })
    }

    @Test
    fun `no threat, no guard`() {
        assertFalse(isUp())
    }
}
