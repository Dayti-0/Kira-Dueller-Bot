package best.spaghetcodes.kira.bot.features

/** Surveille les blocs que le bot casse, et retient ceux sur lesquels cela ne sert à rien d'insister. */
class DigWatch {

    private class Refusal(val until: Long, val count: Int)

    private val refusals = HashMap<Any, Refusal>()

    /** Le jeu ne frappait plus rien : tous les blocs attendent. */
    private var idleUntil = 0L

    private var block: Any = Unit
    private var startedAt = 0L
    private var lastSwingAt = 0L
    private var updatedAt = 0L

    /** Ce que l'objet en main aurait déjà dû faire : 1 quand le bloc aurait dû céder. */
    private var progress = 0f

    fun start(now: Long, block: Any) {
        this.block = block
        startedAt = now
        lastSwingAt = now
        updatedAt = now
        progress = 0f
    }

    /** Vrai si ce bloc est à laisser pour l'instant. */
    fun isRefused(now: Long, block: Any): Boolean = now < idleUntil || refusals[block]?.let { now < it.until } == true

    /**
     * À appeler à chaque passage. Vrai s'il faut lâcher le bloc en cours.
     *
     * @param isSwinging le bras bouge : quand le jeu casse vraiment un bloc, il le balance sans arrêt
     * @param ticksToBreak ce qu'il faut pour ce bloc avec l'objet en main, là où est le bot : cinq fois plus en l'air
     */
    fun givesUp(now: Long, isSwinging: Boolean, ticksToBreak: Float): Boolean {
        if (isSwinging) lastSwingAt = now
        if (now - startedAt > AIM_MS) progress += (now - updatedAt) / (ticksToBreak * TICK_MS)
        updatedAt = now
        when {
            ticksToBreak.isInfinite() -> refuse(now, HOPELESS_PAUSE_MS)
            now - lastSwingAt > IDLE_MS -> idleUntil = now + IDLE_PAUSE_MS
            // Une planche reposée au même endroit ressemble à une planche qui ne cède pas : ne pas la laisser longtemps
            progress > MARGIN || now - startedAt > MAX_DIG_MS ->
                refuse(now, (FIRST_PAUSE_MS shl (refusals[block]?.count ?: 0).coerceAtMost(MAX_DOUBLINGS)).coerceAtMost(HOPELESS_PAUSE_MS))
            else -> return false
        }
        return true
    }

    private fun refuse(now: Long, pauseMs: Long) {
        refusals[block] = Refusal(now + pauseMs, (refusals[block]?.count ?: 0) + 1)
    }

    private companion object {
        const val TICK_MS = 50

        /** L'obsidienne, à la pioche de diamant Efficacité V, demande 2,2 s. */
        const val MAX_DIG_MS = 3700L

        /** De quoi tourner la tête vers le bloc, puis une marge. */
        const val AIM_MS = 700L
        const val MARGIN = 1.5f

        /** Après un coup dans le vide, le jeu attend une demi-seconde avant de casser quoi que ce soit. */
        const val IDLE_MS = 700L
        const val IDLE_PAUSE_MS = 3000L

        /** Un bloc qui résiste attend une demi-seconde, puis deux fois plus à chaque essai : le mur de l'arène finit par être laissé. */
        const val FIRST_PAUSE_MS = 500L
        const val MAX_DOUBLINGS = 5
        const val HOPELESS_PAUSE_MS = 15_000L
    }
}
