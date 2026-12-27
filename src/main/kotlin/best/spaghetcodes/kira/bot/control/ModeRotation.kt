package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.core.KiraLog
import best.spaghetcodes.kira.core.Settings
import best.spaghetcodes.kira.stats.GameRecord
import kotlin.math.roundToInt

/**
 * Change de mode entre deux parties, parmi ceux que le joueur a choisis.
 *
 * À tour de rôle, chaque mode dure le nombre de parties réglé, puis laisse la place au suivant.
 *
 * Le choix intelligent cherche à gagner le plus souvent possible. Il garde un mode tant qu'il y gagne. Après une défaite,
 * il prend celui où le bot a le plus de chances de gagner ([WinChances]). Un mode délaissé depuis longtemps passe quand
 * même devant, le temps d'une partie : s'il la gagne, il y reste.
 *
 * Dans les deux cas, deux minutes sans adversaire font changer de mode. Le choix intelligent ne revient ensuite dans ce
 * mode qu'après un moment, de plus en plus long si personne n'y vient jamais.
 *
 * Chaque méthode renvoie le mode à lancer, ou null s'il n'y a rien à changer.
 *
 * @param games les parties connues, de la plus ancienne à la plus récente
 * @param sessionStart heure du lancement du jeu
 */
class ModeRotation(
    private val games: () -> List<GameRecord>,
    private val sessionStart: () -> Long,
    private val clock: () -> Long
) {

    enum class Reason { GAMES_PLAYED, BEST_CHANCES, RETRY, NO_OPPONENT }

    data class Switch(val mode: BotMode, val reason: Reason)

    /** Une file d'attente quittée faute d'adversaire, [times] fois de suite. */
    private class EmptyQueue(val leftAt: Long, val times: Int)

    /** Parties d'affilée dans le mode en cours, à tour de rôle. */
    private var turn = 0
    private var waitingSince: Long? = null

    /** Parties terminées depuis le lancement du jeu, et combien il y en avait au dernier essai de chaque mode. */
    private var gamesPlayed = 0
    private val triedAt = HashMap<BotMode, Int>()

    /** Par commande de recherche : Classic et ClassicV2 attendent les mêmes adversaires. */
    private val emptyQueues = HashMap<String, EmptyQueue>()

    fun onMatchStarted(mode: BotMode) {
        waitingSince = null
        emptyQueues -= mode.queueCommand
    }

    /** À appeler une fois le résultat enregistré. [won] est null quand il n'est pas connu. */
    fun onMatchEnded(settings: Settings, won: Boolean?): Switch? {
        turn++
        gamesPlayed++
        triedAt[settings.mode] = gamesPlayed
        val modes = rotatingModes(settings) ?: return null
        return when {
            !settings.smartRotation -> if (turn >= settings.modeRotationGames) nextInTurn(modes, settings.mode) else null
            won == true -> null
            else -> smartest(modes, hasResult = won != null)
        }?.takeIf { it.mode != settings.mode }
    }

    /** À appeler régulièrement tant qu'aucun duel n'est en cours. */
    fun onWaiting(settings: Settings): Switch? {
        val since = waitingSince ?: clock().also { waitingSince = it }
        if (clock() - since < NO_OPPONENT_MS) return null
        waitingSince = null
        val modes = rotatingModes(settings) ?: return null
        leaveEmpty(settings.mode)
        val next = if (settings.smartRotation) smartest(modes) else nextInTurn(modes, settings.mode)
        return if (next.mode == settings.mode) null else Switch(next.mode, Reason.NO_OPPONENT)
    }

    /** Le bot est mis en marche, ou le joueur a choisi un autre mode lui-même. */
    fun reset() {
        turn = 0
        waitingSince = null
        emptyQueues.clear()
    }

    private fun rotatingModes(settings: Settings): List<BotMode>? =
        if (settings.enableModeRotation) settings.rotation.takeIf { it.isNotEmpty() } else null

    private fun nextInTurn(modes: List<BotMode>, current: BotMode): Switch {
        turn = 0
        return Switch(modes[(modes.indexOf(current) + 1) % modes.size], Reason.GAMES_PLAYED)
    }

    // --- Choix intelligent

    private fun smartest(modes: List<BotMode>, hasResult: Boolean = true): Switch {
        val open = modes.filter(::isOpen).ifEmpty { listOf(modes.minByOrNull { emptyQueues.getValue(it.queueCommand).leftAt }!!) }
        val all = WinChances(games(), sessionStart())
        val chances = open.associateWith(all::of)
        KiraLog.debug("Chances de gagner : " + chances.entries.joinToString { (mode, chance) -> "${mode.displayName} ${(chance * 100).roundToInt()} %" })

        val best = open.maxByOrNull(chances::getValue)!!
        // Sans résultat, rien ne dit où le bot gagne : chaque mode a son tour
        val patience = if (hasResult) RETRY_AFTER * (open.size - 1) else 1
        val forgotten = open.filter { gamesSince(it) >= patience }
            .maxWithOrNull(compareBy(::gamesSince, chances::getValue))
        return if (forgotten == null || forgotten == best) Switch(best, Reason.BEST_CHANCES) else Switch(forgotten, Reason.RETRY)
    }

    /** Parties jouées depuis le dernier essai de [mode], ou depuis le lancement du jeu. */
    private fun gamesSince(mode: BotMode): Int = gamesPlayed - (triedAt[mode] ?: 0)

    private fun leaveEmpty(mode: BotMode) {
        val times = emptyQueues[mode.queueCommand]?.times ?: 0
        emptyQueues[mode.queueCommand] = EmptyQueue(clock(), times + 1)
        BotMode.values().filter { it.queueCommand == mode.queueCommand }.forEach { triedAt[it] = gamesPlayed }
    }

    /** Une file vide est évitée dix minutes, puis vingt, puis quarante. */
    private fun isOpen(mode: BotMode): Boolean {
        val empty = emptyQueues[mode.queueCommand] ?: return true
        return clock() - empty.leftAt >= EMPTY_QUEUE_MS shl minOf(empty.times - 1, 2)
    }

    companion object {
        const val NO_OPPONENT_MS = 120_000L

        /** Temps laissé à une file vide pour se remplir, la première fois. */
        const val EMPTY_QUEUE_MS = 600_000L

        /** Avec trois modes, chacun est donc rejoué au moins toutes les vingt parties environ. */
        private const val RETRY_AFTER = 10
    }
}
