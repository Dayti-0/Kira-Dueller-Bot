package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.bot.BotMode.*
import best.spaghetcodes.kira.stats.GameRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WinChancesTest {

    private val games = ArrayList<GameRecord>()
    private val chances get() = WinChances(games, SESSION_START)

    private fun play(mode: BotMode, results: String, time: Long = SESSION_START, byBot: Boolean = true) =
        results.forEach { games += GameRecord(time, mode.displayName, won = it == 'V', byBot = byBot) }

    private fun playBefore(mode: BotMode, results: String) = play(mode, results, time = SESSION_START - 1)

    @Test
    fun `without any game, every mode has the same chances`() {
        assertEquals(1, BotMode.values().map(chances::of).distinct().size)
        assertTrue(chances.of(OP) in 0.5..0.7)
    }

    @Test
    fun `the results of the session decide, whatever happened before`() {
        playBefore(OP, "V".repeat(200))
        playBefore(SUMO, "D".repeat(200))
        assertTrue(chances.of(OP) > 0.9 && chances.of(SUMO) < 0.3, "${chances.of(OP)} et ${chances.of(SUMO)}")

        play(OP, "DDDD")
        play(SUMO, "VVVV")
        assertTrue(chances.of(SUMO) > chances.of(OP) + 0.1, "${chances.of(SUMO)} et ${chances.of(OP)}")
    }

    @Test
    fun `the latest games matter more than the first ones`() {
        play(OP, "VVVVVVVVVVDDDDDDDDDD")
        play(SUMO, "DDDDDDDDDDVVVVVVVVVV")
        assertTrue(chances.of(SUMO) > chances.of(OP) + 0.1, "${chances.of(SUMO)} et ${chances.of(OP)}")
    }

    @Test
    fun `an old result fades, even if its mode is not played any more`() {
        play(SUMO, "DDD")
        val justAfter = chances.of(SUMO)
        play(OP, "VD".repeat(20))
        assertTrue(chances.of(SUMO) > justAfter + 0.1, "$justAfter puis ${chances.of(SUMO)}")
    }

    @Test
    fun `with the same results, the mode played least has a slight edge`() {
        play(OP, "VDDV".repeat(5))
        play(SUMO, "VD")
        assertTrue(chances.of(SUMO) > chances.of(OP))
        assertTrue(chances.of(BOXING) > chances.of(SUMO))
    }

    @Test
    fun `a new mode starts from what the bot does in the others`() {
        playBefore(OP, "V".repeat(30))
        val afterWins = chances.of(SUMO)
        games.clear()
        playBefore(OP, "D".repeat(30))
        assertTrue(afterWins > chances.of(SUMO) + 0.5, "$afterWins et ${chances.of(SUMO)}")
    }

    @Test
    fun `it stays between 0 and 1, and ignores the games of the player`() {
        playBefore(OP, "V".repeat(300))
        play(OP, "V".repeat(300))
        playBefore(SUMO, "D".repeat(300))
        play(SUMO, "D".repeat(300))
        assertTrue(BotMode.values().all { chances.of(it) in 0.0..1.0 })

        val before = BotMode.values().map(chances::of)
        play(OP, "D".repeat(50), byBot = false)
        assertEquals(before, BotMode.values().map(chances::of))
    }

    private companion object {
        const val SESSION_START = 1_000_000L
    }
}
