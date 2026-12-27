package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.utils.Clock

/**
 * Dit si l'adversaire fuit vraiment, ou s'il est prêt à se battre.
 *
 * Celui qui recule sans quitter le bot des yeux ne fuit pas : au premier regard ailleurs, il frappe. Ne dépend pas
 * de Minecraft.
 */
class FleeWatch(private val now: () -> Long = Clock::now) {

    /** Il tourne le dos et s'éloigne : le bot peut regarder où il court. */
    var isFleeing = false
        private set

    /** Il est de face et s'approche : la poursuite est finie. */
    var isBack = false
        private set

    private var backSeenAt = 0L
    private var faceSeenAt = 0L
    private var returnSeenAt = 0L

    /**
     * À appeler à chaque passage.
     *
     * @param turned 1 quand il tourne le dos au bot, -1 quand il lui fait face
     * @param leaving vitesse à laquelle il s'éloigne du bot, en blocs par tick
     */
    fun update(turned: Double, leaving: Double, distance: Float) {
        val now = now()
        backSeenAt = since(turned >= BACK_TURNED, backSeenAt, now)
        faceSeenAt = since(turned <= FACING, faceSeenAt, now)
        returnSeenAt = since(turned <= FACING && leaving <= -RETURN_SPEED && distance <= RETURN_DISTANCE, returnSeenAt, now)

        if (hasLasted(backSeenAt, FLEE_AFTER_MS, now) && leaving > FLEE_SPEED) isFleeing = true
        if (hasLasted(faceSeenAt, FACED_AFTER_MS, now)) isFleeing = false
        isBack = hasLasted(returnSeenAt, RETURN_AFTER_MS, now)
    }

    /** Depuis quand [isSeen] est vrai sans interruption, ou 0. */
    private fun since(isSeen: Boolean, start: Long, now: Long): Long = if (!isSeen) 0L else if (start == 0L) now else start

    private fun hasLasted(start: Long, durationMs: Long, now: Long): Boolean = start != 0L && now - start >= durationMs

    private companion object {
        const val BACK_TURNED = 0.1
        const val FACING = -0.7

        /** En blocs par tick. Un joueur court à 0,28. */
        const val FLEE_SPEED = 0.05
        const val RETURN_SPEED = 0.1
        const val RETURN_DISTANCE = 8f

        /** Un coup d'œil derrière soi ne change rien. */
        const val FLEE_AFTER_MS = 250L
        const val FACED_AFTER_MS = 100L
        const val RETURN_AFTER_MS = 200L
    }
}
