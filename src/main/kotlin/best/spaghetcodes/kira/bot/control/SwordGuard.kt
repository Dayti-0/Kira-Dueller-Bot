package best.spaghetcodes.kira.bot.control

/**
 * Sait quand tenir l'épée levée, d'après l'heure des coups donnés et reçus.
 *
 * Un joueur touché ne craint plus rien pendant une demi-seconde : avant la fin de ce temps, frapper ne sert à rien,
 * et parer non plus. Le bot pare donc quand l'adversaire peut le blesser et que ce n'est pas à lui de frapper.
 */
class SwordGuard(private val delay: HitDelay) {

    /** Mon dernier clic qui doit toucher, tant que le serveur ne l'a pas confirmé. */
    private var clickAt = 0L

    /** Dernier clic qui l'a sans doute repoussé, confirmé ou non. */
    private var pushedAt = 0L
    private var opponentHurtAt = 0L
    private var hurtAt = 0L
    private var raisedAt = 0L

    /** À partir de là, l'adversaire n'est plus protégé quand le clic arrive au serveur. */
    private val myTurnAt: Long
        get() = maxOf(after(clickAt, PROTECTION_MS), after(opponentHurtAt, PROTECTION_MS - delay.ms))

    /** Le bot clique sur l'adversaire. Vrai s'il faut lever l'épée tout de suite, sans attendre la réponse du serveur. */
    fun onClick(now: Long): Boolean {
        val counts = now >= after(clickAt, PROTECTION_MS) &&
            now >= after(opponentHurtAt, PROTECTION_MS - delay.ms + SURE_MS)
        delay.onClick(now)
        if (!counts) return false
        clickAt = now
        pushedAt = now
        return isExposed(now)
    }

    /** Le serveur annonce que l'adversaire est blessé, par l'épée ou autre chose. */
    fun onOpponentHurt(now: Long) {
        delay.onOpponentHurt(now)
        opponentHurtAt = now
        clickAt = 0L
    }

    fun onHurt(now: Long) {
        hurtAt = now
    }

    /**
     * À appeler une fois par tick. Vrai s'il faut tenir l'épée levée.
     *
     * @param isThreatened l'adversaire peut toucher le bot
     * @param canStrike le bot peut toucher l'adversaire, ou le pourra au tick suivant
     */
    fun update(now: Long, isThreatened: Boolean, canStrike: Boolean): Boolean {
        if (clickAt != 0L && now - clickAt > delay.ms + LATE_MS) {
            // Le serveur n'a rien répondu : ce clic n'a pas touché
            clickAt = 0L
            pushedAt = 0L
        }
        val isMyTurn = canStrike && now + RELEASE_MS >= myTurnAt
        // Il ne sait pas encore qu'il est repoussé, et peut rendre le coup
        val canHitBack = pushedAt != 0L && now - pushedAt < HIT_BACK_MS
        if (isMyTurn || !isExposed(now) || !canHitBack && !isThreatened) {
            raisedAt = 0L
            return false
        }
        if (canHitBack || raisedAt == 0L) raisedAt = now
        // Rien n'est venu : relâcher un instant relance la course
        if (now - raisedAt >= MAX_MS) {
            raisedAt = 0L
            return false
        }
        return true
    }

    /** Le bot n'est plus protégé par le dernier coup reçu. */
    private fun isExposed(now: Long) = now >= after(hurtAt, PROTECTION_MS - delay.ms)

    private fun after(time: Long, ms: Long) = if (time == 0L) 0L else time + ms

    private companion object {
        const val PROTECTION_MS = 500L

        /** L'heure exacte où la protection finit n'est connue qu'à un tick près : un clic plus tôt n'est pas sûr. */
        const val SURE_MS = 50L

        /** Le jeu ignore les clics tant que l'épée est levée, et encore pendant le tick où elle se baisse. */
        const val RELEASE_MS = 50L
        const val HIT_BACK_MS = 250L
        const val LATE_MS = 150L
        const val MAX_MS = 400L
    }
}
