package best.spaghetcodes.kira.bot.features

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecoveryTest {

    private var time = 100_000L
    private val recovery = Recovery { time }

    private fun update(mine: Float, his: Float, timeLeftMs: Long = 300_000) = recovery.update(mine, his, timeLeftMs)

    @Test
    fun `against someone who shoots, it does not start but it carries on`() {
        assertFalse(recovery.update(6f, 20f, 200_000, canStart = false))
        assertTrue(recovery.update(6f, 20f, 200_000, canStart = true))
        assertTrue(recovery.update(6f, 20f, 200_000, canStart = false))
    }

    @Test
    fun `it starts with little life left, against an opponent who has more`() {
        assertFalse(update(mine = 12f, his = 20f))
        assertFalse(update(mine = 6f, his = 7f))
        assertTrue(update(mine = 6f, his = 12f))
    }

    @Test
    fun `it lasts until the lead of the opponent is gone`() {
        var mine = 6f
        assertTrue(update(mine, his = 20f))
        while (mine < 18f) {
            time += 8_000
            mine++
            assertTrue(update(mine, his = 20f), "à $mine points de vie")
        }
        time += 8_000
        assertFalse(update(mine = 19f, his = 20f))
        assertFalse(update(mine = 15f, his = 20f), "il faut avoir de nouveau peu de vie")
    }

    @Test
    fun `hits taken in the meantime do not stop it`() {
        assertTrue(update(mine = 8f, his = 20f))
        repeat(20) {
            time += 8_000
            assertTrue(update(mine = 4f, his = 20f))
            assertTrue(update(mine = 5f, his = 20f))
        }
    }

    @Test
    fun `it gives up for good where life does not come back`() {
        assertTrue(update(mine = 6f, his = 20f))
        time += 15_000
        assertTrue(update(mine = 6f, his = 20f))
        time += 2_000
        assertFalse(update(mine = 6f, his = 20f))
        assertFalse(update(mine = 3f, his = 20f))
    }

    @Test
    fun `the last minute is for fighting`() {
        assertTrue(update(mine = 6f, his = 20f, timeLeftMs = 61_000))
        assertFalse(update(mine = 6f, his = 20f, timeLeftMs = 59_000))
    }
}
