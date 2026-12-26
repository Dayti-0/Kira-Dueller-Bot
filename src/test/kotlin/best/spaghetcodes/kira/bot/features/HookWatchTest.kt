package best.spaghetcodes.kira.bot.features

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HookWatchTest {

    private var time = 10_000L
    private val hooks = HookWatch { time }

    /** Joue un lancer, avec [gap] millisecondes jusqu'au suivant. */
    private fun cast(isHit: Boolean, gap: Int = 600, isDodging: Boolean = true) {
        val hook = Any()
        assertTrue(hooks.update(hook, isHurt = false, isDodging))
        for (elapsed in 50..gap step 50) {
            time += 50
            if (elapsed < gap) assertFalse(hooks.update(hook, isHurt = isHit && elapsed == 250, isDodging))
        }
    }

    @Test
    fun `the bot changes side against a player who aims ahead of it`() {
        // Garder le même côté se paie à chaque fois, en changer une fois sur quatre
        var turns = 0
        repeat(80) {
            val isTurning = hooks.shouldTurn
            if (isTurning) turns++
            cast(isHit = !isTurning || turns % 4 == 0)
        }

        assertTrue(turns >= 60, "$turns sur 80")
    }

    @Test
    fun `it keeps the same side against a player who aims at where it stands`() {
        assertTrue(hooks.shouldTurn, "il change d'abord de côté")
        repeat(4) { cast(isHit = hooks.shouldTurn) }

        repeat(20) {
            assertFalse(hooks.shouldTurn)
            cast(isHit = false)
        }
    }

    @Test
    fun `hooks received while the bot does something else teach nothing`() {
        repeat(20) { cast(isHit = true, isDodging = false) }
        assertTrue(hooks.shouldTurn)
    }

    @Test
    fun `the next cast is expected at the usual rhythm`() {
        repeat(12) { cast(isHit = false, gap = 800) }
        val hook = Any()
        hooks.update(hook, isHurt = false, isDodging = true)

        assertTrue(abs(hooks.nextCastAt - time - 800) < 20, "dans ${hooks.nextCastAt - time} ms")
    }

    @Test
    fun `a rod left aside is soon forgotten`() {
        assertFalse(hooks.isActive)
        cast(isHit = false)
        assertTrue(hooks.isActive)
        time += 2000
        assertFalse(hooks.isActive)
    }

    @Test
    fun `the same hook counts once`() {
        val hook = Any()
        assertEquals(listOf(true, false, false), List(3) { hooks.update(hook, isHurt = false, isDodging = false) })
    }
}
