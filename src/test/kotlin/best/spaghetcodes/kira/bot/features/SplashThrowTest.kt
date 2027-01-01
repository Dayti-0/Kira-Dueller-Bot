package best.spaghetcodes.kira.bot.features

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SplashThrowTest {

    @Test
    fun `running, the bot meets the potion in the air and gets all of it`() {
        for (pace in listOf(0.28, 0.34)) {
            val thrown = SplashThrow.best(SplashThrow.Run(speed = pace, pace = pace))
            assertTrue(thrown.share > 0.95, "à $pace bloc par tick : ${thrown.share} de la potion")
        }
    }

    @Test
    fun `it throws the potion in front of itself, never above its head`() {
        for (speed in listOf(0.1, 0.2, 0.28, 0.34)) {
            val thrown = SplashThrow.best(SplashThrow.Run(speed, pace = 0.34))
            assertTrue(thrown.pitch > -45, "à $speed bloc par tick : ${thrown.pitch}°")
        }
    }

    @Test
    fun `the potion goes through its thrower at first`() {
        for (pitch in -40..90 step 10) {
            val thrown = SplashThrow.at(pitch.toFloat(), SplashThrow.Run(speed = 0.34, pace = 0.34))
            if (thrown.share == 1.0) assertTrue(thrown.ticks >= 5, "à $pitch° : ${thrown.ticks} ticks")
        }
    }

    @Test
    fun `in the air, it cannot jump again`() {
        assertFalse(SplashThrow.best(SplashThrow.Run(speed = 0.3, pace = 0.28, height = 0.8, rise = -0.2)).isJumping)
    }

    @Test
    fun `thrown while falling back to the ground, it still heals`() {
        val thrown = SplashThrow.best(SplashThrow.Run(speed = 0.3, pace = 0.28, height = 0.8, rise = -0.2))
        assertTrue(thrown.share > 0.6, "${thrown.share} de la potion")
    }

    @Test
    fun `sliding sideways costs some of the potion`() {
        val straight = SplashThrow.best(SplashThrow.Run(speed = 0.2, pace = 0.28))
        val sliding = SplashThrow.best(SplashThrow.Run(speed = 0.2, pace = 0.28, side = 0.5))
        assertTrue(sliding.share < straight.share, "${sliding.share} de la potion en glissant, ${straight.share} sinon")
    }

    @Test
    fun `the look it asks for gives what it promised`() {
        val run = SplashThrow.Run(speed = 0.28, pace = 0.34)
        val best = SplashThrow.best(run)
        assertEquals(best.share, SplashThrow.at(best.pitch, run).share, 0.001)
    }

    @Test
    fun `the bot does not have to wait long`() {
        for (speed in listOf(0.0, 0.1, 0.2, 0.3)) {
            val thrown = SplashThrow.best(SplashThrow.Run(speed, pace = 0.34))
            assertTrue(thrown.ticks <= 10, "à $speed bloc par tick : ${thrown.ticks} ticks de vol")
        }
    }

    @Test
    fun `throwing straight ahead and jumping into the potion gives all of it, with or without speed`() {
        for (pace in listOf(0.28, 0.34, 0.39)) for (pitch in listOf(-6f, -5f, -4f, -3f)) {
            val thrown = SplashThrow.leap(pitch, SplashThrow.Run(speed = pace, pace = pace))
            assertTrue(thrown.isJumping && thrown.share > 0.95, "à $pace bloc par tick, regard à $pitch° : ${thrown.share} de la potion")
        }
    }
}
