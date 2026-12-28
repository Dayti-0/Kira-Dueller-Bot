package best.spaghetcodes.kira.bot.bots

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpTacticsTest {
    @Test
    fun `a charge or a fresh hit cancels a splash even after reaching the requested distance`() {
        assertTrue(SplashWindow.safe(6f, 5.8f, 0.1, 0))
        assertFalse(SplashWindow.safe(6f, 5.8f, 0.35, 0))
        assertFalse(SplashWindow.safe(8f, 5.8f, 0.1, 1))
        assertFalse(SplashWindow.safe(4f, 5.8f, -0.5, 0))
    }

    @Test
    fun `the bot waits for stable feet and aim`() {
        assertTrue(SplashWindow.ready(true, 0.03, 89f))
        assertFalse(SplashWindow.ready(false, 0.03, 89f))
        assertFalse(SplashWindow.ready(true, 0.2, 89f))
        assertFalse(SplashWindow.ready(true, 0.03, 60f))
    }

    @Test
    fun `a distant target cannot collect a whole quiver`() {
        val shots = OpShots()
        fun canShoot(now: Long) = shots.canShoot(now, 20, 25f, healing = false, exposed = true)
        assertTrue(canShoot(0))
        shots.fired(1000)
        repeat(30) {
            shots.observe(24f)
            assertFalse(canShoot(5000L * it + 1000))
        }
        shots.observe(4f)
        assertTrue(canShoot(160000))
    }

    @Test
    fun `a reserve is available for healing opponents and shots are spaced`() {
        val shots = OpShots()
        assertFalse(shots.canShoot(0, 3, 18f, false, true))
        assertFalse(shots.canShoot(0, 12, 18f, false, false))
        assertTrue(shots.canShoot(0, 1, 18f, true, false))
        shots.fired(0)
        assertFalse(shots.canShoot(2000, 10, 18f, true, true))
        assertFalse(shots.canShoot(6000, 0, 18f, true, true))
        assertFalse(shots.canShoot(6000, 10, 6f, true, true))
    }
}
