package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.utils.Clock

/**
 * Dit si l'arc touche encore cet adversaire.
 *
 * Bander l'arc prend une seconde, pendant laquelle celui qui s'éloigne gagne du terrain. Tant que les flèches touchent,
 * l'échange est bon. Après plusieurs ratées de suite, mieux vaut courir sur lui. Ne dépend pas de Minecraft.
 */
class BowTrust(private val now: () -> Long = Clock::now) {

    /** Faux après plusieurs flèches ratées de suite. */
    val isWorthIt: Boolean
        get() = misses < MAX_MISSES

    private var misses = 0
    private var shotAt = 0L
    private var hurtAt = 0L
    private var lastHurtTime = 0

    fun arrowShot() {
        shotAt = now()
    }

    /** À appeler à chaque passage, avec le temps de douleur qu'il reste à l'adversaire. */
    fun update(hurtTime: Int) {
        if (hurtTime > lastHurtTime) hurtAt = now()
        lastHurtTime = hurtTime
        if (shotAt == 0L) return
        when {
            hurtAt >= shotAt - EARLY_MS -> misses = 0
            now() - shotAt > FLIGHT_MS -> misses++
            else -> return
        }
        shotAt = 0L
    }

    private companion object {
        const val MAX_MISSES = 2

        /** Le tir est annoncé juste après le départ de la flèche : de près, elle a déjà touché. */
        const val EARLY_MS = 100L
        const val FLIGHT_MS = 1200L
    }
}
