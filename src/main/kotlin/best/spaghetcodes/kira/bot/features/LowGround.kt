package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer

/**
 * Garde le bot plus bas que l'adversaire : l'avantage est à celui qui est dessous.
 *
 * Il ne monte sur un bloc près de l'adversaire que s'il ne peut pas l'atteindre autrement, et presque jamais plus haut que lui.
 */
class LowGround {

    private var refusedSince = 0L
    private var refusedAt = 0L

    /**
     * Vrai s'il peut monter à la hauteur [top].
     *
     * @param canDig il peut casser ce qui le sépare de l'adversaire
     */
    fun mayClimb(player: EntityPlayer, opponent: EntityPlayer, top: Double, canDig: Boolean): Boolean {
        val distance = EntityUtils.getDistanceNoY(player, opponent)
        val isAbove = top > WorldUtils.groundBelow(opponent) + SAME_LEVEL
        if (distance > if (isAbove) FAR else NEAR) return true
        val now = Clock.now()
        if (now - refusedAt > FORGET_MS) refusedSince = now
        refusedAt = now
        // Il l'atteint déjà d'ici
        if (distance <= REACH && player.canEntityBeSeen(opponent)) {
            refusedSince = now
            return false
        }
        return now - refusedSince >= if (isAbove && canDig) DIG_MS else if (isAbove) ABOVE_MS else LEVEL_MS
    }

    private companion object {
        /** De plus loin, une marche n'est que du terrain. */
        const val NEAR = 6f
        const val FAR = 12f
        const val REACH = 3f
        const val SAME_LEVEL = 0.1

        /** Temps passé bloqué au pied d'une marche avant d'y monter quand même. */
        const val LEVEL_MS = 700L
        const val ABOVE_MS = 1500L

        /** Le temps d'ouvrir un passage à sa hauteur : sur l'abri de l'adversaire, il ne pourrait plus le frapper. */
        const val DIG_MS = 6000L
        const val FORGET_MS = 500L
    }
}
