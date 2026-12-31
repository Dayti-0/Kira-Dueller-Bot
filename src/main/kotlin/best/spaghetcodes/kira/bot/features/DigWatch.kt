package best.spaghetcodes.kira.bot.features

/** Surveille un bloc en train d'être cassé, et dit quand cela ne sert à rien d'insister. */
class DigWatch {

    private var startedAt = 0L
    private var lastSwingAt = 0L

    fun start(now: Long) {
        startedAt = now
        lastSwingAt = now
    }

    /**
     * Combien de temps laisser ce bloc, ou 0 pour continuer.
     *
     * @param isSwinging le bras bouge : quand le jeu casse vraiment un bloc, il le balance sans arrêt
     * @param ticksToBreak ce qu'il faut pour ce bloc avec l'objet en main
     */
    fun pauseAfter(now: Long, isSwinging: Boolean, ticksToBreak: Float): Long {
        if (isSwinging) lastSwingAt = now
        return when {
            ticksToBreak.isInfinite() || now - startedAt > (ticksToBreak * TICK_MS * MARGIN).coerceAtMost(MAX_DIG_MS) + AIM_MS -> HOPELESS_PAUSE_MS
            now - lastSwingAt > IDLE_MS -> IDLE_PAUSE_MS
            else -> 0L
        }
    }

    private companion object {
        const val TICK_MS = 50

        /** L'obsidienne, à la pioche de diamant Efficacité V, demande 2,2 s. Au-delà, le bloc fait partie de l'arène. */
        const val MAX_DIG_MS = 3000f

        /** De quoi tourner la tête vers le bloc, puis une marge si un saut ralentit la casse. */
        const val AIM_MS = 700L
        const val MARGIN = 1.5f

        /** Après un coup dans le vide, le jeu attend une demi-seconde avant de casser quoi que ce soit. */
        const val IDLE_MS = 700L

        /** Bloc que rien ne casse, ou jeu qui ne frappe pas : dans ce cas, réessayer vite, après avoir tenté de passer à côté. */
        const val HOPELESS_PAUSE_MS = 15_000L
        const val IDLE_PAUSE_MS = 3000L
    }
}
