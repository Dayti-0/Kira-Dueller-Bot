package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.bot.BotMode.*
import best.spaghetcodes.kira.bot.control.ModeRotation.Reason
import best.spaghetcodes.kira.bot.control.ModeRotation.Switch
import best.spaghetcodes.kira.core.DefaultSettings
import best.spaghetcodes.kira.stats.GameRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModeRotationTest {

    private var now = 0L
    private val games = ArrayList<GameRecord>()
    private val rotation = ModeRotation({ games }, { now })
    private val settings = DefaultSettings().apply {
        enableModeRotation = true
        smartRotation = false
        modeRotationGames = 2
        this.rotation = listOf(SUMO, OP, BOXING)
        mode = OP
    }

    /** Joue une partie dans le mode en cours, puis change de mode si la rotation le demande. */
    private fun play(won: Boolean = true): Switch? {
        rotation.onMatchStarted(settings.mode)
        now += 60_000
        remember(settings.mode, won)
        return rotation.onMatchEnded(settings, won)?.also { settings.mode = it.mode }
    }

    private fun remember(mode: BotMode, won: Boolean, times: Int = 1) = repeat(times) {
        games += GameRecord(now, mode.displayName, won)
    }

    private fun waitInVain(): Switch? {
        rotation.onWaiting(settings)
        now += ModeRotation.NO_OPPONENT_MS
        return rotation.onWaiting(settings)?.also { settings.mode = it.mode }
    }

    @Test
    fun `the mode changes after the chosen number of games, in a loop`() {
        assertNull(play())
        assertEquals(Switch(BOXING, Reason.GAMES_PLAYED), play())
        assertNull(play())
        assertEquals(Switch(SUMO, Reason.GAMES_PLAYED), play())
    }

    @Test
    fun `starting the bot outside of the sequence goes to its beginning`() {
        assertNull(rotation.onBotStarted(settings))
        settings.mode = BOW
        assertEquals(SUMO, rotation.onBotStarted(settings))
    }

    @Test
    fun `two minutes without opponent move on to the next mode`() {
        assertNull(rotation.onWaiting(settings))
        now += 119_999
        assertNull(rotation.onWaiting(settings))
        now += 1
        assertEquals(Switch(BOXING, Reason.NO_OPPONENT), rotation.onWaiting(settings))

        // Le compte à rebours repart pour le mode suivant, et après chaque duel
        now += 100_000
        assertNull(rotation.onWaiting(settings))
        rotation.onMatchStarted(BOXING)
        now += 100_000
        assertNull(rotation.onWaiting(settings))
    }

    @Test
    fun `nothing changes when the rotation is off, empty or has a single mode`() {
        settings.modeRotationGames = 1
        for (isSmart in listOf(false, true)) {
            settings.smartRotation = isSmart
            settings.enableModeRotation = true
            settings.rotation = listOf(OP)
            assertNull(play())
            settings.rotation = emptyList()
            assertNull(play())
            settings.rotation = listOf(OP, SUMO)
            settings.enableModeRotation = false
            assertNull(play())
            assertNull(rotation.onBotStarted(settings))
        }
    }

    @Test
    fun `a smart rotation stays longer where the bot has more to learn`() {
        settings.smartRotation = true
        settings.modeRotationGames = 6
        settings.rotation = listOf(OP, SUMO)
        remember(OP, won = true, times = 20)
        remember(SUMO, won = false, times = 10)
        remember(SUMO, won = true, times = 10)

        // Il gagne toujours en OP, et une fois sur deux en Sumo
        assertEquals(Switch(SUMO, Reason.GAMES_PLAYED), play())
        var turn = 1
        while (play(won = turn % 2 == 0) == null) turn++
        assertEquals(6, turn)
        assertEquals(OP, settings.mode)
    }

    @Test
    fun `a smart rotation begins with modes never played, and forgets none`() {
        settings.smartRotation = true
        settings.modeRotationGames = 1
        settings.rotation = BotMode.values().toList()
        remember(OP, won = true)
        settings.mode = OP

        val order = List(16) { checkNotNull(play()).mode }
        assertEquals(BotMode.values().toSet() - OP, order.take(7).toSet())
        assertEquals(order.take(8), order.drop(8))
    }

    @Test
    fun `a smart rotation goes round every mode even without any known result`() {
        settings.smartRotation = true
        settings.modeRotationGames = 1
        val order = List(6) {
            rotation.onMatchStarted(settings.mode)
            now += 60_000
            checkNotNull(rotation.onMatchEnded(settings, won = null)).mode.also { settings.mode = it }
        }
        assertEquals(setOf(SUMO, OP, BOXING), order.take(3).toSet())
        assertEquals(order.take(3), order.drop(3))
    }

    @Test
    fun `three losses in a row are enough to change`() {
        settings.smartRotation = true
        settings.modeRotationGames = 10
        settings.rotation = listOf(OP, SUMO)
        assertNull(play(won = false))
        assertNull(play(won = false))
        assertNull(play(won = true))
        assertNull(play(won = false))
        assertNull(play(won = false))
        assertEquals(Switch(SUMO, Reason.LOSSES), play(won = false))
    }

    @Test
    fun `an empty mode waits before being tried again`() {
        settings.smartRotation = true
        settings.modeRotationGames = 1
        assertEquals(Switch(SUMO, Reason.NO_OPPONENT), waitInVain())
        // OP n'a jamais été joué, mais il était vide à l'instant
        repeat(4) { assertTrue(checkNotNull(play()).mode in listOf(SUMO, BOXING)) }

        now += ModeRotation.DESERTED_MS
        assertEquals(OP, checkNotNull(play()).mode)
    }

    @Test
    fun `when every mode is empty, each one is tried again in turn`() {
        settings.smartRotation = true
        val tried = List(9) { checkNotNull(waitInVain()).mode }
        assertEquals(tried.take(3).toSet(), setOf(SUMO, OP, BOXING))
        assertEquals(tried.take(3), tried.drop(3).take(3))
        assertEquals(tried.take(3), tried.drop(6))
    }
}
