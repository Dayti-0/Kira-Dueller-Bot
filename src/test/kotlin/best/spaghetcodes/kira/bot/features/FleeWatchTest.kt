package best.spaghetcodes.kira.bot.features

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FleeWatchTest {

    private var time = 10_000L
    private val watch = FleeWatch { time }

    /** L'adversaire garde la même attitude pendant [ms] millisecondes. */
    private fun hold(turned: Double, leaving: Double, ms: Int, distance: Float = 6f) {
        repeat(ms / 25 + 1) {
            watch.update(turned, leaving, distance)
            time += 25
        }
    }

    @Test
    fun `turning the back and leaving is fleeing`() {
        hold(turned = 0.9, leaving = 0.25, ms = 300)
        assertTrue(watch.isFleeing)
    }

    @Test
    fun `stepping back while facing the bot is not fleeing`() {
        hold(turned = -1.0, leaving = 0.2, ms = 3000)
        assertFalse(watch.isFleeing)
    }

    @Test
    fun `a glance away is not fleeing`() {
        hold(turned = -1.0, leaving = 0.2, ms = 500)
        hold(turned = 0.8, leaving = 0.2, ms = 100)
        hold(turned = -1.0, leaving = 0.2, ms = 500)
        assertFalse(watch.isFleeing)
    }

    @Test
    fun `a runner who turns to face the bot stops fleeing at once`() {
        hold(turned = 0.9, leaving = 0.25, ms = 1000)
        hold(turned = -0.9, leaving = 0.1, ms = 100)
        assertFalse(watch.isFleeing)
    }

    @Test
    fun `an opponent who comes back facing the bot is ready to fight`() {
        hold(turned = -0.95, leaving = -0.25, ms = 225)
        assertTrue(watch.isBack)
    }

    @Test
    fun `running past the bot or coming from afar is not coming back to fight`() {
        hold(turned = -0.3, leaving = -0.25, ms = 500)
        assertFalse(watch.isBack, "il passe à côté")
        hold(turned = -0.95, leaving = -0.25, ms = 500, distance = 15f)
        assertFalse(watch.isBack, "il est encore loin")
        hold(turned = -0.95, leaving = 0.15, ms = 500)
        assertFalse(watch.isBack, "il recule")
    }

    @Test
    fun `turning away while stationary does not prime the next single step`() {
        hold(0.9, 0.0, 3000)
        hold(0.9, 0.2, 25)
        assertFalse(watch.isFleeing)
        hold(0.9, 0.2, 300)
        assertTrue(watch.isFleeing)
        hold(0.9, 0.0, 25)
        assertFalse(watch.isFleeing)
    }

    @Test
    fun `intercept sustained retreat but keep facing the rod`() {
        hold(-1.0, 0.0, 5000)
        assertFalse(watch.isRetreating)
        hold(-1.0, 0.16, 300)
        assertTrue(watch.isRetreating)
        assertFalse(watch.isFleeing)
        hold(-1.0, 0.1, 25, distance = 4f)
        assertFalse(watch.isRetreating)
    }
}
