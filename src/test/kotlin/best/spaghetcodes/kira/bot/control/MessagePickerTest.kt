package best.spaghetcodes.kira.bot.control

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class MessagePickerTest {

    private val picker = MessagePicker()

    @Test
    fun `the same message never goes twice in a row, and all are used`() {
        for (count in 2..6) {
            val messages = List(count) { "message $it" }
            val sent = List(300) { picker.pick(messages) }
            for ((before, after) in sent.zipWithNext()) assertNotEquals(before, after)
            assertEquals(messages.toSet(), sent.toSet())
        }
    }

    @Test
    fun `the end message avoids the one of the start`() {
        repeat(100) {
            val start = picker.pick(listOf("gg", "gl"))
            val end = picker.pick(listOf("GG ", "gl", "bien joué"))
            assertNotEquals(start, end?.trim()?.lowercase())
        }
    }

    @Test
    fun `empty lines are ignored, and a single message is always sent`() {
        assertNull(picker.pick(listOf("", "  ")))
        repeat(3) { assertEquals("gg", picker.pick(listOf("", " gg ", "GG"))) }
    }
}
