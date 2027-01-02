package best.spaghetcodes.kira.bot.control

/**
 * Sait quand tenir l'épée levée, d'après l'heure des coups donnés et reçus.
 *
 * Un joueur touché ne craint plus rien pendant une demi-seconde : avant la fin de ce temps, frapper ne sert à rien,
 * et parer non plus. Un coup donné lève donc l'épée si l'adversaire peut blesser le bot, jusqu'à ce que ce soit de
 * nouveau à lui de frapper.
 *
 * @param expectsChain l'adversaire enchaîne les coups : après en avoir reçu un, l'épée se lève plus tôt et plus longtemps
 */
class SwordGuard(private val delay: HitDelay, private val expectsChain: Boolean = true) {

    /** Mon dernier clic qui doit toucher, tant que le serveur ne l'a pas confirmé. */
    private var clickAt = 0L

    /** Dernier coup à suivre d'un blocage, confirmé ou non. */
    private var followedAt = 0L
    private var opponentHurtAt = 0L
    private var hurtAt = 0L
    private var raisedAt = 0L

    /** À partir de là, l'adversaire n'est plus protégé quand le clic arrive au serveur. */
    private val myTurnAt: Long
        get() = maxOf(after(clickAt, PROTECTION_MS), after(opponentHurtAt, PROTECTION_MS - delay.ms))

    /**
     * Le bot clique sur l'adversaire. Si ce coup doit toucher, [update] lèvera l'épée sans attendre la réponse du serveur.
     *
     * @param blocksAfter ce coup doit être suivi d'un blocage
     */
    fun onClick(now: Long, blocksAfter: Boolean) {
        val counts = now >= after(clickAt, PROTECTION_MS) &&
            now >= after(opponentHurtAt, PROTECTION_MS - delay.ms + SURE_MS)
        if (!counts) return
        clickAt = now
        followedAt = if (blocksAfter) now else 0L
    }

    /** Le serveur annonce que l'adversaire est blessé, par l'épée ou autre chose. */
    fun onOpponentHurt(now: Long) {
        opponentHurtAt = now
        clickAt = 0L
    }

    fun onHurt(now: Long) {
        hurtAt = now
    }

    /**
     * À appeler une fois par tick. Vrai s'il faut tenir l'épée levée.
     *
     * @param parriesNow lever l'épée même sans avoir frappé, car l'adversaire peut toucher le bot
     * @param canStrike le bot peut toucher l'adversaire, ou le pourra au tick suivant
     */
    fun update(now: Long, parriesNow: Boolean, canStrike: Boolean): Boolean {
        if (clickAt != 0L && now - clickAt > delay.ms + LATE_MS) {
            // Le serveur n'a rien répondu : ce clic n'a pas touché
            clickAt = 0L
            followedAt = 0L
        }
        val isMyTurn = canStrike && now + RELEASE_MS >= myTurnAt
        val hasJustHit = followedAt != 0L && now - followedAt < if (expectsChain && hurtAt > followedAt) CHAIN_MS else HOLD_MS
        if (isMyTurn || !isExposed(now) || !hasJustHit && !parriesNow) {
            raisedAt = 0L
            return false
        }
        if (hasJustHit || raisedAt == 0L) raisedAt = now
        // Rien n'est venu : relâcher un instant relance la course
        if (now - raisedAt >= MAX_MS) {
            raisedAt = 0L
            return false
        }
        return true
    }

    /** Le bot n'est plus protégé par le dernier coup reçu, ou ne le sera plus quand le serveur verra l'épée levée. */
    private fun isExposed(now: Long) = now >= after(hurtAt, PROTECTION_MS - delay.ms - if (expectsChain) EARLY_MS else 0L)

    private fun after(time: Long, ms: Long) = if (time == 0L) 0L else time + ms

    private companion object {
        const val PROTECTION_MS = 500L

        /** L'heure exacte où la protection finit n'est connue qu'à un tick près : un clic plus tôt n'est pas sûr. */
        const val SURE_MS = 50L

        /**
         * Celui qui enchaîne frappe dès que la protection finit, et le jeu montre parfois son coup un tick plus tôt.
         * Dans de vrais duels, sans cette avance, l'épée se levait un ou deux ticks trop tard pour un coup sur trois.
         */
        const val EARLY_MS = 100L

        /**
         * Le jeu ignore les clics tant que l'épée est levée, et encore pendant le tick où elle se baisse. Un tick de plus, car
         * la protection finit souvent un peu plus tôt : dans de vrais duels, Kira perdait un demi-tick à chaque coup d'un enchaînement.
         */
        const val RELEASE_MS = 100L

        /** Au-delà, l'adversaire est repoussé trop loin pour rendre le coup. */
        const val HOLD_MS = 250L

        /** S'il a rendu le coup, il n'est pas trop loin : son coup suivant part dès que la protection finit. */
        const val CHAIN_MS = 600L
        const val LATE_MS = 150L
        const val MAX_MS = 400L
    }
}
