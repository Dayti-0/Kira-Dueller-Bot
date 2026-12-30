package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.BlitzKit
import best.spaghetcodes.kira.bot.BlitzKit.*
import best.spaghetcodes.kira.stats.GameRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class KitChoiceTest {

    private val games = ArrayList<GameRecord>()
    private val kits = listOf(ARCHER, ROGUE, KNIGHT)

    private fun play(kit: BlitzKit, results: String, time: Long = SESSION_START) =
        results.forEach { games += GameRecord(time, "Blitz", won = it == 'V', kit = kit.displayName) }

    private fun order() = KitChoice(games, SESSION_START).order(kits)

    @Test
    fun `without any game, the order of the menu decides`() = assertEquals(kits, order())

    @Test
    fun `a winning kit is kept, even if another one wins more often`() {
        play(ARCHER, "VVVVV")
        play(KNIGHT, "DDV")
        assertEquals(listOf(KNIGHT, ARCHER, ROGUE), order())
    }

    @Test
    fun `after a defeat, the best chances come first`() {
        play(ROGUE, "VVVV")
        play(KNIGHT, "DDD")
        play(ARCHER, "DD")
        assertEquals(ROGUE, order().first())
        assertEquals(KNIGHT, order().last())
    }

    @Test
    fun `a kit left aside for a long time gets another try`() {
        play(KNIGHT, "D")
        play(ARCHER, "D")
        play(ROGUE, "VVVVVVVVVVVVVVVVVD")
        assertEquals(ROGUE, order().first())
        play(ROGUE, "VD")
        assertEquals(KNIGHT, order().first())
    }

    @Test
    fun `past sessions only give the first opinion`() {
        play(KNIGHT, "VVVVVVVVVV", time = SESSION_START - 1)
        play(ARCHER, "DDDDDDDDDD", time = SESSION_START - 1)
        assertEquals(KNIGHT, order().first())
        play(KNIGHT, "DDDDD")
        assertNotEquals(KNIGHT, order().first())
    }

    @Test
    fun `a kit the player no longer wants is never taken`() {
        play(TROLL, "VVVV")
        assertEquals(kits, order())
    }

    private companion object {
        const val SESSION_START = 1_000_000L
    }
}
