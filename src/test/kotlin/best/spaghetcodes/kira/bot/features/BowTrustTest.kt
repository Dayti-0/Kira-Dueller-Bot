package best.spaghetcodes.kira.bot.features

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BowTrustTest {

    private var time = 10_000L
    private val trust = BowTrust { time }

    /** Laisse passer [ms] millisecondes. L'adversaire est touché au bout de [hitAfter], ou jamais. */
    private fun pass(ms: Int, hitAfter: Int = -1) {
        for (elapsed in 0..ms step 25) {
            val sinceHit = elapsed - hitAfter
            trust.update(if (hitAfter >= 0 && sinceHit in 0..450) 10 - sinceHit / 50 else 0)
            time += 25
        }
    }

    private fun shoot(hits: Boolean) {
        trust.arrowShot()
        pass(1500, if (hits) 300 else -1)
    }

    @Test
    fun `the bow is trusted from the start`() = assertTrue(trust.isWorthIt)

    @Test
    fun `one miss is not enough to give up the bow`() {
        shoot(hits = false)
        assertTrue(trust.isWorthIt)
    }

    @Test
    fun `two misses in a row give up the bow`() {
        shoot(hits = false)
        shoot(hits = false)
        assertFalse(trust.isWorthIt)
    }

    @Test
    fun `a hit forgets the misses before it`() {
        shoot(hits = false)
        shoot(hits = true)
        shoot(hits = false)
        assertTrue(trust.isWorthIt)
    }

    @Test
    fun `an arrow that lands later brings the bow back`() {
        shoot(hits = false)
        shoot(hits = false)
        shoot(hits = true)
        assertTrue(trust.isWorthIt)
    }

    @Test
    fun `a sword hit long before the shot does not count`() {
        pass(1000, hitAfter = 0)
        shoot(hits = false)
        shoot(hits = false)
        assertFalse(trust.isWorthIt)
    }
}
