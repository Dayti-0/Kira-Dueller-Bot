package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.utils.TaskQueue
import kotlin.test.Test
import kotlin.test.assertEquals

class MessageSenderTest {

    private var now = 0L
    private val tasks = TaskQueue({ now }) { throw it }
    private val sent = mutableListOf<String>()
    private val sender = MessageSender(tasks, { now }, MessagePicker { 0 }) { sent += it }

    private fun pass(ms: Long) {
        now += ms
        tasks.runDue()
    }

    private fun refuse() {
        pass(50)
        sender.onRefused()
        pass(1000)
    }

    @Test
    fun `a refused message is replaced by each of the others, then by nothing`() {
        sender.say(listOf("gg", "GG ", "gg wp", "", "bien joué"), 100)
        pass(100)
        assertEquals(listOf("gg"), sent)
        repeat(4) { refuse() }
        assertEquals(listOf("gg", "gg wp", "bien joué"), sent)
    }

    @Test
    fun `a single message is not sent again`() {
        sender.say(listOf("gg"), 0)
        pass(0)
        refuse()
        assertEquals(listOf("gg"), sent)
    }

    @Test
    fun `what the player types is not replaced`() {
        sender.onRefused()
        sender.say(listOf("gg", "gg wp"), 500)
        // Le refus arrive avant que le bot n'ait écrit, puis bien après
        sender.onRefused()
        pass(500)
        pass(MessageSender.ANSWER_MS + 1)
        sender.onRefused()
        pass(1000)
        assertEquals(listOf("gg"), sent)
    }

    @Test
    fun `nothing is replaced in another room, but a planned message still goes`() {
        sender.say(listOf("gg", "gg wp"), 0)
        pass(0)
        sender.onRefused()
        sender.forget()
        pass(1000)
        assertEquals(listOf("gg"), sent)

        sender.say(listOf("gl", "hf"), 100)
        sender.forget()
        pass(100)
        assertEquals(listOf("gg", "gl"), sent)
    }
}
