package best.spaghetcodes.kira.gui.hud

import best.spaghetcodes.kira.gui.render.Atlas
import best.spaghetcodes.kira.gui.render.Canvas
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LifeMotionTest {

    private val motion = LifeMotion()

    private fun show(life: Life, seconds: Double) = repeat((seconds * 60).toInt()) { motion.advance(life, 1 / 60.0) }

    @Test
    fun `the first life shows at once`() {
        motion.advance(Life(7.0, gold = 4.0), 5.0)
        assertEquals(7.0, motion.health)
        assertEquals(7.0, motion.trail)
        assertEquals(4.0, motion.gold)
        assertEquals(0.0, motion.pop(3))
    }

    @Test
    fun `lost life stays visible for a moment, then fades`() {
        show(Life(20.0), 0.5)
        show(Life(13.0), 0.3)
        assertEquals(13.0, motion.health, 0.1)
        assertEquals(20.0, motion.trail, 0.01)
        show(Life(13.0), 1.0)
        assertEquals(motion.health, motion.trail)
    }

    @Test
    fun `only the hearts that changed bounce`() {
        show(Life(20.0), 0.1)
        motion.advance(Life(15.0), 0.01)
        assertEquals((7..9).toList(), (0..9).filter { motion.pop(it) > 0 })
        assertFalse(motion.isGain(8))
        show(Life(15.0), 1.0)
        motion.advance(Life(17.0), 0.01)
        assertEquals(listOf(7, 8), (0..9).filter { motion.pop(it) > 0 })
        assertTrue(motion.isGain(8))
    }

    @Test
    fun `hearts beat under three hearts, gold ones included`() {
        fun hasBeat(life: Life): Boolean {
            motion.restart()
            return (1..120).map { motion.advance(life, 1 / 60.0); motion.beat }.any { it > 0.5 }
        }
        assertFalse(hasBeat(Life(20.0)))
        assertFalse(hasBeat(Life(4.0, gold = 4.0)))
        assertTrue(hasBeat(Life(4.0)))
    }

    @Test
    fun `the bar is centered and never leaves the screen`() {
        val canvas = Canvas(Atlas())
        for ((width, height) in listOf(1920 to 1080, 854 to 480, 640 to 480)) for (life in listOf(Life(20.0), Life(40.0, 40.0, gold = 20.0), Life(500.0, 1000.0))) {
            motion.restart()
            motion.advance(life, 0.0)
            canvas.begin(width, height, LifeBar.scale(width, height))
            val box = LifeBar.place(canvas, motion)
            assertTrue(box.x >= 0 && box.right <= canvas.width && box.bottom <= canvas.height, "$life sur $width : $box")
            assertEquals(canvas.width / 2, box.centerX, 0.01f)
        }
    }
}
