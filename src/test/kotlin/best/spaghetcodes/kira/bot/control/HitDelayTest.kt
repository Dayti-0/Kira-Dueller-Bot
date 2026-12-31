package best.spaghetcodes.kira.bot.control

import kotlin.test.Test
import kotlin.test.assertEquals

class HitDelayTest {

    private var time = 10_000L
    private val delay = HitDelay()

    private fun hit(answerMs: Long) {
        time += 2000
        delay.onClick(time)
        time += answerMs
        delay.onOpponentHurt(time)
    }

    @Test
    fun `the hook gives the delay too, and the delay follows the connection`() {
        val delay = HitDelay()
        repeat(7) { delay.onHookSeen(160) }
        assertEquals(160, delay.ms)
        delay.onHookSeen(3000)
        assertEquals(160, delay.ms)
        repeat(7) { delay.onHookSeen(140) }
        assertEquals(140, delay.ms)
    }

    @Test
    fun `it is guessed, then measured`() {
        assertEquals(100, delay.ms)
        assertEquals(null, delay.measuredMs)
        hit(60)
        assertEquals(60, delay.ms)
        assertEquals(60L, delay.measuredMs)
        delay.reset()
        assertEquals(100, delay.ms)
    }

    @Test
    fun `an odd measure does not count`() {
        listOf(60L, 60L, 400L, 60L, 700L).forEach(::hit)
        assertEquals(60, delay.ms)
    }

    @Test
    fun `only the first click on a rested opponent is measured`() {
        hit(60)
        // Il est encore protégé : la prochaine blessure ne répond pas à ce clic
        time += 300
        delay.onClick(time)
        time += 200
        delay.onClick(time)
        time += 60
        delay.onOpponentHurt(time)
        assertEquals(60, delay.ms)
    }

    @Test
    fun `it follows a connection that slows down`() {
        repeat(7) { hit(60) }
        repeat(4) { hit(180) }
        assertEquals(180, delay.ms)
    }
}
