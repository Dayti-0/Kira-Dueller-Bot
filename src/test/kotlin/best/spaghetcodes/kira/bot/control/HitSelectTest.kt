package best.spaghetcodes.kira.bot.control

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HitSelectTest {

    private var time = 10_000L
    private val select = HitSelect(HitDelay())

    private fun isUseful(power: Double = NORMAL, hurtTime: Int = 0) = select.isUseful(time, power, hurtTime)

    /** Un coup donné, annoncé par le serveur 100 ms plus tard. */
    private fun hit(power: Double = NORMAL) {
        select.onClick(time, power)
        time += 100
        select.onOpponentHurt(time, isMine = true)
    }

    @Test
    fun `a protected opponent is not worth a click`() {
        assertTrue(isUseful())
        hit()
        assertFalse(isUseful())
        time += 240
        assertFalse(isUseful())
        time += 10
        assertTrue(isUseful())
    }

    @Test
    fun `a stronger blow goes through, once, and stops the sprint`() {
        hit()
        assertTrue(isUseful(CRITICAL))
        assertTrue(select.onClick(time, CRITICAL))
        assertFalse(isUseful(CRITICAL))
        assertFalse(select.onClick(time, CRITICAL))
    }

    @Test
    fun `nothing goes through a critical hit`() {
        hit(CRITICAL)
        assertFalse(isUseful(CRITICAL))
    }

    @Test
    fun `the rod does not protect from the sword`() {
        select.onOpponentHurt(time, isMine = false)
        assertTrue(isUseful())
        assertTrue(select.onClick(time, NORMAL))
        assertFalse(isUseful())
    }

    @Test
    fun `a click slows down a bot that is being knocked back`() {
        hit()
        assertTrue(isUseful(hurtTime = 9))
        assertFalse(isUseful(hurtTime = 4))
    }

    @Test
    fun `an ordinary hit does not stop the sprint by surprise`() {
        assertFalse(select.onClick(time, NORMAL))
    }

    @Test
    fun `every click counts in combo`() {
        val combo = HitSelect(HitDelay(), HitSelect.COMBO_PROTECTION_MS)
        combo.onClick(time, NORMAL)
        combo.onOpponentHurt(time + 100, isMine = true)
        assertTrue(combo.isUseful(time + 100, NORMAL, 0))
    }

    private companion object {
        const val NORMAL = 1.0
        const val CRITICAL = 1.5
    }
}
