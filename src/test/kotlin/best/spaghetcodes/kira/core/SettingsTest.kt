package best.spaghetcodes.kira.core

import best.spaghetcodes.kira.bot.BlitzKit
import best.spaghetcodes.kira.bot.BotMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SettingsTest {

    private val settings = DefaultSettings()

    @Test
    fun `an unknown saved mode falls back to Classic`() {
        settings.currentBot = 42
        assertEquals(BotMode.CLASSIC, settings.mode)
        settings.mode = BotMode.SUMO
        assertEquals(BotMode.SUMO, settings.mode)
    }

    @Test
    fun `the rotation follows the home page and drops what does not exist`() {
        settings.rotationModes = "Sumo, op,SkyWars,Sumo,,Classic"
        assertEquals(listOf(BotMode.CLASSIC, BotMode.OP, BotMode.SUMO), settings.rotation)

        settings.rotation = listOf(BotMode.BOW, BotMode.BOW, BotMode.BLITZ)
        assertEquals("Bow,Blitz", settings.rotationModes)
    }

    @Test
    fun `several modes make a rotation, and choosing another one ends it`() {
        assertEquals(listOf(BotMode.CLASSIC), settings.playedModes)
        settings.playedModes = listOf(BotMode.CLASSIC, BotMode.OP)
        assertEquals(true to "Classic,OP", settings.enableModeRotation to settings.rotationModes)

        settings.choose(BotMode.OP)
        assertEquals(BotMode.OP, settings.mode)
        assertEquals(listOf(BotMode.CLASSIC, BotMode.OP), settings.playedModes)

        settings.choose(BotMode.SUMO)
        assertEquals(BotMode.SUMO, settings.mode)
        assertEquals(listOf(BotMode.SUMO), settings.playedModes)
        assertFalse(settings.enableModeRotation)
    }

    @Test
    fun `there is always a kit to draw at random`() {
        assertEquals(BlitzKit.values().toList(), settings.randomKits)
        settings.randomKits = listOf(BlitzKit.ROGUE)
        assertEquals(listOf(BlitzKit.ROGUE), settings.randomKits)
        settings.randomKits = emptyList()
        assertEquals(BlitzKit.values().toList(), settings.randomKits)
    }

    @Test
    fun `minimum and maximum can be swapped without any harm`() {
        settings.minCPS = 14
        settings.maxCPS = 10
        assertEquals(10..14, settings.clicksPerSecond)
        settings.minCPS = 0
        settings.maxCPS = 0
        assertEquals(1..1, settings.clicksPerSecond)
    }

    @Test
    fun `messages keep their lines, even empty ones`() {
        for (messages in listOf(listOf("gl"), listOf("gl", ""), listOf("", "gl", ""), listOf("a", "b", "c"))) {
            settings.startMessages = messages
            assertEquals(messages, settings.startMessages)
            assertEquals(messages.first(), settings.startMessage)
        }
        // Écrit à la main dans kira.toml
        settings.moreGgMessages = "bien joué\ngf"
        assertEquals(listOf("gg", "bien joué", "gf"), settings.ggMessages)
    }

    @Test
    fun `an unknown requeue mode means the command`() {
        assertEquals(RequeueMode.PAPER, RequeueMode.fromConfig("paper"))
        assertEquals(RequeueMode.FAST, RequeueMode.fromConfig("autre chose"))
        assertEquals(RequeueMode.FAST, RequeueMode.fromConfig(null))
    }
}
