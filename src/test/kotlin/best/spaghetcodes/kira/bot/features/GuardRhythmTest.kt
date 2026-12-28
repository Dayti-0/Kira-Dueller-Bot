package best.spaghetcodes.kira.bot.features

import kotlin.test.Test
import kotlin.test.assertEquals

class GuardRhythmTest {
    @Test
    fun `repeated observations cannot extend a block indefinitely`() {
        val guard = GuardRhythm { 200 }
        repeat(10) { cycle ->
            val start = 1000L + 325 * cycle
            for (ms in 0L until 325 step 25) {
                assertEquals((125 - ms).coerceAtLeast(0), guard.remaining(start + ms))
            }
        }
        guard.reset()
        assertEquals(125L, guard.remaining(4230))
    }
}
