package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.bot.BotMode.*
import best.spaghetcodes.kira.bot.control.ModeRotation.Reason
import best.spaghetcodes.kira.bot.control.ModeRotation.Switch
import best.spaghetcodes.kira.core.DefaultSettings
import best.spaghetcodes.kira.stats.GameRecord
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModeRotationTest {

    private var now = 1_000_000L
    private val sessionStart = now
    private val games = ArrayList<GameRecord>()
    private val rotation = ModeRotation({ games }, { sessionStart }, { now })
    private val settings = DefaultSettings().apply {
        enableModeRotation = true
        smartRotation = false
        modeRotationGames = 2
        this.rotation = listOf(OP, SUMO, BOXING)
        mode = OP
    }

    /** Joue une partie dans le mode en cours, puis change de mode si la rotation le demande. */
    private fun play(won: Boolean? = true): Switch? {
        rotation.onMatchStarted(settings.mode)
        now += 60_000
        if (won != null) remember(settings.mode, won)
        return rotation.onMatchEnded(settings, won)?.also { settings.mode = it.mode }
    }

    private fun remember(mode: BotMode, won: Boolean, times: Int = 1, time: Long = now) = repeat(times) {
        games += GameRecord(time, mode.displayName, won)
    }

    private fun waitInVain(): Switch? {
        rotation.onWaiting(settings)
        now += ModeRotation.NO_OPPONENT_MS
        return rotation.onWaiting(settings)?.also { settings.mode = it.mode }
    }

    @Test
    fun `the mode changes after the chosen number of games, in a loop`() {
        for (next in listOf(SUMO, BOXING, OP)) {
            assertNull(play())
            assertEquals(Switch(next, Reason.GAMES_PLAYED), play(won = false))
        }
    }

    @Test
    fun `two minutes without opponent move on to the next mode`() {
        assertNull(rotation.onWaiting(settings))
        now += 119_999
        assertNull(rotation.onWaiting(settings))
        now += 1
        assertEquals(Switch(SUMO, Reason.NO_OPPONENT), rotation.onWaiting(settings))

        // Le compte à rebours repart pour le mode suivant, et après chaque duel
        now += 100_000
        assertNull(rotation.onWaiting(settings))
        rotation.onMatchStarted(SUMO)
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
            assertNull(play(won = false))
            assertNull(waitInVain())
            settings.rotation = emptyList()
            assertNull(play(won = false))
            settings.rotation = listOf(OP, SUMO)
            settings.enableModeRotation = false
            assertNull(play(won = false))
        }
    }

    // --- Choix intelligent

    @Test
    fun `a smart choice keeps a mode as long as it wins`() {
        settings.smartRotation = true
        remember(OP, won = false, times = 10)
        remember(SUMO, won = true, times = 10)
        repeat(50) { assertNull(play()) }
    }

    @Test
    fun `after a loss, it takes the mode that wins the most in the session`() {
        settings.smartRotation = true
        remember(BOXING, won = true, times = 100, time = sessionStart - 1)
        for ((mode, wins) in listOf(OP to 3, SUMO to 8, BOXING to 2)) {
            remember(mode, won = true, times = wins)
            remember(mode, won = false, times = 10 - wins)
        }
        assertEquals(Switch(SUMO, Reason.BEST_CHANCES), play(won = false))

        // Une défaite de temps en temps ne le fait pas partir
        repeat(3) {
            repeat(3) { assertNull(play()) }
            assertNull(play(won = false))
        }
    }

    @Test
    fun `losing over and over leads to every mode`() {
        settings.smartRotation = true
        settings.rotation = BotMode.values().toList()
        val order = List(BotMode.values().size) { checkNotNull(play(won = false)).mode }
        assertEquals(BotMode.values().toSet(), order.toSet())
    }

    @Test
    fun `a neglected mode is tried again, and kept as long as it wins`() {
        settings.smartRotation = true
        remember(SUMO, won = false, times = 10)
        remember(BOXING, won = false, times = 10)

        // Il gagne trois fois sur quatre en OP : les autres n'y passent que pour être retestés
        fun playUntilRetry(): Switch {
            for (game in 1..40) play(won = game % 4 != 0)?.let { return it }
            error("aucun autre mode n'a été retesté")
        }
        val first = playUntilRetry()
        assertEquals(Reason.RETRY, first.reason)
        val afterLoss = checkNotNull(play(won = false))
        val second = if (afterLoss.reason == Reason.RETRY) afterLoss else playUntilRetry()
        assertEquals(setOf(SUMO, BOXING), setOf(first.mode, second.mode))

        repeat(5) { assertNull(play()) }
        assertEquals(Switch(OP, Reason.BEST_CHANCES), play(won = false))
    }

    @Test
    fun `the best mode gets most of the games, without forgetting the others`() {
        settings.smartRotation = true
        val rates = mapOf(OP to 0.35, SUMO to 0.75, BOXING to 0.55)
        val random = Random(4)
        var wins = 0
        val played = List(3_000) {
            val mode = settings.mode
            val won = random.nextDouble() < rates.getValue(mode)
            if (won) wins++
            play(won)
            mode
        }
        val shares = rates.keys.associateWith { mode -> played.count { it == mode } / 3_000.0 }
        assertTrue(shares.getValue(SUMO) > 0.7, "$shares")
        assertTrue(shares.values.all { it > 0.02 }, "$shares")
        // À tour de rôle, il en gagnerait 55 %
        assertTrue(wins > 0.68 * 3_000, "$wins victoires")

        val longestWait = rates.keys.maxOf { mode ->
            played.indices.filter { played[it] == mode }.zipWithNext { a, b -> b - a }.maxOrNull()!!
        }
        assertTrue(longestWait < 60, "un mode a attendu $longestWait parties")
    }

    @Test
    fun `it follows a mode that starts to win while another one stops`() {
        settings.smartRotation = true
        val random = Random(8)
        fun shareOfSumo(opRate: Double, sumoRate: Double): Double {
            val played = List(200) {
                val mode = settings.mode
                play(won = random.nextDouble() < when (mode) { OP -> opRate; SUMO -> sumoRate; else -> 0.4 })
                mode
            }
            return played.drop(50).count { it == SUMO } / 150.0
        }
        assertTrue(shareOfSumo(opRate = 0.8, sumoRate = 0.3) < 0.2)
        assertTrue(shareOfSumo(opRate = 0.3, sumoRate = 0.8) > 0.6)
    }

    @Test
    fun `without any known result, each mode has its turn`() {
        settings.smartRotation = true
        val order = List(6) { checkNotNull(play(won = null)).mode }
        assertEquals(setOf(SUMO, OP, BOXING), order.take(3).toSet())
        assertEquals(order.take(3), order.drop(3))
    }

    @Test
    fun `an empty mode waits before being tried again, longer each time`() {
        settings.smartRotation = true
        remember(OP, won = true, times = 20)
        remember(SUMO, won = false, times = 20)
        remember(BOXING, won = false, times = 20)

        for (minutes in listOf(10, 20, 40, 40)) {
            settings.mode = OP
            assertEquals(Reason.NO_OPPONENT, waitInVain()?.reason)
            // OP est le meilleur, mais il était vide à l'instant
            repeat(minutes - 1) {
                play(won = false)
                assertTrue(settings.mode in listOf(SUMO, BOXING), "revenu après ${it + 1} minutes au lieu de $minutes")
            }
            play(won = false)
            assertEquals(OP, settings.mode, "après $minutes minutes")
        }

        // Un adversaire est venu : l'attente repart de dix minutes
        play(won = false)
        settings.mode = OP
        waitInVain()
        repeat(10) { play(won = false) }
        assertEquals(OP, settings.mode)
    }

    @Test
    fun `Classic and ClassicV2 wait for the same opponents`() {
        settings.smartRotation = true
        settings.rotation = listOf(CLASSIC, CLASSIC_V2, OP)
        settings.mode = CLASSIC
        remember(CLASSIC_V2, won = true, times = 10)
        assertEquals(Switch(OP, Reason.NO_OPPONENT), waitInVain())

        settings.rotation = listOf(CLASSIC, CLASSIC_V2)
        settings.mode = CLASSIC
        assertTrue(waitInVain()?.mode in listOf(null, CLASSIC_V2))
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
