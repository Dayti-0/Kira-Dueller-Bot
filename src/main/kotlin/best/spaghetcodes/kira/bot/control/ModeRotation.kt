package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.core.Settings
import best.spaghetcodes.kira.stats.GameRecord
import kotlin.math.roundToInt

/**
 * Change de mode après un certain nombre de parties, ou quand un mode n'a pas d'adversaire.
 *
 * Le choix intelligent regarde aussi les résultats. Un mode où le bot débute ou perd dure plus longtemps qu'un mode
 * où il gagne déjà : c'est là qu'il a le plus à apprendre. Trois défaites de suite l'en font sortir, le temps de
 * changer d'adversaire. Et un mode sans adversaire attend avant d'être essayé de nouveau.
 *
 * Chaque méthode renvoie le mode à lancer, ou null s'il n'y a rien à changer.
 *
 * @param games les parties passées, de la plus ancienne à la plus récente
 */
class ModeRotation(private val games: () -> List<GameRecord>, private val clock: () -> Long) {

    enum class Reason { GAMES_PLAYED, LOSSES, NO_OPPONENT }

    data class Switch(val mode: BotMode, val reason: Reason)

    private var gamesPlayed = 0
    private var lossesInARow = 0
    private var waitingSince: Long? = null

    /** Quand chaque mode a été joué, même sans résultat connu, depuis le lancement du jeu. */
    private val playedAt = HashMap<BotMode, Long>()

    /** Quand chaque mode a été quitté faute d'adversaire. */
    private val desertedAt = HashMap<BotMode, Long>()

    /** Le bot est mis en marche : si le mode choisi ne fait pas partie de la rotation, elle commence. */
    fun onBotStarted(settings: Settings): BotMode? {
        reset()
        val modes = rotatingModes(settings) ?: return null
        if (settings.mode in modes) return null
        return if (settings.smartRotation) leastRecent(modes) else modes.first()
    }

    fun onMatchStarted(mode: BotMode) {
        waitingSince = null
        playedAt[mode] = clock()
        desertedAt -= mode
    }

    /** [won] est null quand le résultat n'est pas connu. */
    fun onMatchEnded(settings: Settings, won: Boolean?): Switch? {
        gamesPlayed++
        lossesInARow = if (won == false) lossesInARow + 1 else 0
        return when {
            gamesPlayed >= turnLength(settings) -> next(settings, Reason.GAMES_PLAYED)
            settings.smartRotation && lossesInARow >= MAX_LOSSES -> next(settings, Reason.LOSSES)
            else -> null
        }
    }

    /** À appeler régulièrement tant qu'aucun duel n'est en cours. */
    fun onWaiting(settings: Settings): Switch? {
        val since = waitingSince ?: clock().also { waitingSince = it }
        if (clock() - since < NO_OPPONENT_MS) return null
        waitingSince = null
        desertedAt[settings.mode] = clock()
        return next(settings, Reason.NO_OPPONENT)
    }

    /** Le joueur a choisi un autre mode lui-même. */
    fun reset() {
        gamesPlayed = 0
        lossesInARow = 0
        waitingSince = null
        desertedAt.clear()
    }

    private fun next(settings: Settings, reason: Reason): Switch? {
        gamesPlayed = 0
        lossesInARow = 0
        val modes = rotatingModes(settings) ?: return null
        val next = if (settings.smartRotation) best(modes - settings.mode) else modes[(modes.indexOf(settings.mode) + 1) % modes.size]
        return if (next == null || next == settings.mode) null else Switch(next, reason)
    }

    // --- Choix intelligent

    /** Parties d'affilée dans le mode en cours : le plus possible là où il reste le plus à apprendre. */
    private fun turnLength(settings: Settings): Int {
        val most = settings.modeRotationGames.coerceAtLeast(1)
        val modes = rotatingModes(settings)
        if (modes == null || !settings.smartRotation) return most
        val games = games()
        return (most * toLearn(settings.mode, games) / modes.maxOf { toLearn(it, games) }).roundToInt().coerceIn(1, most)
    }

    /** Ce qui reste à apprendre dans [mode] : 1 au tout début, puis la part de défaites dans les dernières parties. */
    private fun toLearn(mode: BotMode, games: List<GameRecord>): Double {
        val last = games.filter { it.isIn(mode) }.takeLast(RECENT_GAMES)
        return (last.count { !it.won } + DOUBT) / (last.size + DOUBT)
    }

    /** Le mode oublié depuis le plus longtemps, sans revenir trop tôt dans un mode vide. */
    private fun best(modes: List<BotMode>): BotMode? {
        val open = modes.filter { mode -> desertedAt[mode].let { it == null || clock() - it >= DESERTED_MS } }
        return if (open.isEmpty()) modes.minByOrNull { desertedAt.getValue(it) } else leastRecent(open)
    }

    private fun leastRecent(modes: List<BotMode>): BotMode? {
        val games = games()
        return modes.minWithOrNull(compareBy({ playedAt[it] ?: 0L }, { mode -> games.indexOfLast { it.isIn(mode) } }))
    }

    private fun GameRecord.isIn(mode: BotMode) = byBot && this.mode == mode.displayName

    private fun rotatingModes(settings: Settings): List<BotMode>? =
        if (settings.enableModeRotation) settings.rotation.takeIf { it.isNotEmpty() } else null

    companion object {
        const val NO_OPPONENT_MS = 120_000L

        /** Temps laissé à un mode vide pour se remplir. */
        const val DESERTED_MS = 600_000L

        private const val MAX_LOSSES = 3
        private const val RECENT_GAMES = 20

        /** Compte comme autant de défaites : quelques victoires au début ne prouvent encore rien. */
        private const val DOUBT = 2.0
    }
}
