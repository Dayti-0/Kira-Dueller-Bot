package best.spaghetcodes.kira.bot.features

import kotlin.test.Test
import kotlin.test.assertTrue

class SplashThrowTest {

    @Test
    fun `running, almost all of the potion is received`() {
        for (pace in listOf(0.28, 0.34)) {
            val thrown = SplashThrow.best(speed = pace, pace = pace)
            assertTrue(thrown.share > 0.8, "à $pace bloc par tick : ${thrown.share} de la potion")
        }
    }

    @Test
    fun `the faster the bot runs, the further ahead it throws`() {
        val standing = SplashThrow.best(speed = 0.0, pace = 0.0)
        val running = SplashThrow.best(speed = 0.34, pace = 0.34)
        assertTrue(standing.pitch > running.pitch + 5, "${standing.pitch}° à l'arrêt, ${running.pitch}° en courant")
    }

    @Test
    fun `thrown while falling back to the ground, it still heals`() {
        val thrown = SplashThrow.best(speed = 0.3, pace = 0.28, height = 0.8, rise = -0.2)
        assertTrue(thrown.share > 0.6, "${thrown.share} de la potion")
    }

    @Test
    fun `the bot does not have to wait long`() {
        for (speed in listOf(0.0, 0.1, 0.2, 0.3)) {
            val thrown = SplashThrow.best(speed, pace = 0.34)
            assertTrue(thrown.ticks <= 12, "à $speed bloc par tick : ${thrown.ticks} ticks de vol")
        }
    }
}
