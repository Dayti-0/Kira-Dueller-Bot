package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.stats.GameRecord

/**
 * Les chances de gagner la prochaine partie dans chaque mode, d'après les résultats du bot.
 *
 * Ceux de la session comptent le plus, surtout les derniers : un mode où le bot gagnait peut cesser de lui réussir, si un
 * meilleur joueur y arrive par exemple. Les sessions passées ne donnent que l'avis de départ. Il est un peu optimiste :
 * entre deux modes qui se valent, le moins essayé passe devant.
 *
 * @param games les parties connues, de la plus ancienne à la plus récente
 * @param sessionStart heure du lancement du jeu
 */
class WinChances(games: List<GameRecord>, sessionStart: Long) {

    private val session: List<GameRecord>
    private val past: List<GameRecord>

    init {
        val (session, past) = games.filter { it.byBot }.partition { it.time >= sessionStart }
        this.session = session
        this.past = past
    }

    /** Part de victoires de toutes les sessions passées : l'avis sur un mode encore jamais joué. */
    private val average = estimate(0.5, past.count { it.won }.toDouble(), past.size.toDouble())

    /** Entre 0 et 1. */
    fun of(mode: BotMode): Double {
        val before = past.filter { it.mode == mode.displayName }.takeLast(PAST_GAMES)
        val opinion = estimate(average, before.count { it.won }.toDouble(), before.size.toDouble()) + OPTIMISM

        var wins = 0.0
        var played = 0.0
        var weight = 1.0
        for (game in session.asReversed()) {
            if (game.mode == mode.displayName) {
                played += weight
                if (game.won) wins += weight
            }
            weight *= FADE
        }
        return estimate(opinion.coerceAtMost(1.0), wins, played)
    }

    private companion object {
        /** Poids d'un avis de départ, en nombre de parties, face aux résultats. */
        const val OPINION_GAMES = 3.0
        const val OPTIMISM = 0.1

        /** À chaque partie jouée, les précédentes comptent un peu moins : moitié moins après quatorze parties. */
        const val FADE = 0.95

        /** Parties des sessions passées qui comptent encore, pour chaque mode. */
        const val PAST_GAMES = 20

        fun estimate(opinion: Double, wins: Double, games: Double) = (opinion * OPINION_GAMES + wins) / (OPINION_GAMES + games)
    }
}
