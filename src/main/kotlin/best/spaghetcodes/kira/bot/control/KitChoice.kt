package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.BlitzKit
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.stats.GameRecord

/**
 * Le kit à prendre en Blitz, parmi ceux que le joueur a cochés.
 *
 * Même idée que pour le choix intelligent des modes : le bot garde un kit tant qu'il gagne avec. Après une défaite, il
 * prend celui avec lequel il a le plus de chances de gagner ([WinChances]). Un kit délaissé depuis longtemps repasse
 * devant, le temps d'une partie.
 *
 * @param games les parties connues, de la plus ancienne à la plus récente
 * @param sessionStart heure du lancement du jeu
 */
class KitChoice(games: List<GameRecord>, sessionStart: Long) {

    private val games = games.filter { it.byBot && it.mode == BotMode.BLITZ.displayName && it.kit != null }
    private val session = this.games.filter { it.time >= sessionStart }
    private val chances = WinChances(this.games, sessionStart) { it.kit }

    /** [kits] du meilleur choix au moins bon : si le premier manque dans le menu du serveur, le suivant fera l'affaire. */
    fun order(kits: List<BlitzKit>): List<BlitzKit> {
        val byChances = kits.sortedByDescending { chances.of(it.displayName) }
        val last = session.lastOrNull()
        val first = kits.firstOrNull { last != null && last.won && it.displayName == last.kit }
            ?: kits.filter { gamesSince(it) >= RETRY_AFTER * (kits.size - 1) }.maxByOrNull(::gamesSince)
            ?: return byChances
        return listOf(first) + (byChances - first)
    }

    /** Parties de la session jouées depuis la dernière avec ce kit. */
    private fun gamesSince(kit: BlitzKit): Int = session.size - 1 - session.indexOfLast { it.kit == kit.displayName }

    private companion object {
        /** Comme pour les modes : avec trois kits, chacun est rejoué au moins toutes les vingt parties environ. */
        const val RETRY_AFTER = 10
    }
}
