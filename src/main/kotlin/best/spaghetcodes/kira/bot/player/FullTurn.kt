package best.spaghetcodes.kira.bot.player

import kotlin.math.abs

/**
 * Tour complet sur soi-même, qui finit sur l'adversaire.
 *
 * Le bot prend de la vitesse, tourne, puis ralentit avant d'arriver. S'il ne faisait pas face à l'adversaire, il va
 * d'abord dans le sens le plus court pour le retrouver, et fait un tour de plus.
 */
class FullTurn {

    /** Ce qu'il reste à tourner, en degrés, ou null hors d'un tour. */
    private var left: Float? = null
    private var speed = 0f

    val isActive: Boolean
        get() = left != null

    /** [gap] : angle qui sépare le regard de l'adversaire, entre -180 et 180. */
    fun start(gap: Float) {
        left = if (gap < 0) gap - FULL else gap + FULL
        speed = 0f
    }

    /**
     * De combien de degrés tourner pendant ce demi-tick, ou null si le tour est fini.
     *
     * @param gap le même angle qu'au départ, mesuré de nouveau : l'adversaire a pu bouger
     */
    fun step(gap: Float): Float? {
        val before = left ?: return null
        val now = gap + FULL * Math.round((before - gap) / FULL)
        if (abs(now) < ARRIVED) {
            cancel()
            return null
        }
        speed = minOf(speed + GAIN, FASTEST, abs(now) * BRAKING)
        val turn = if (now < 0) -speed else speed
        left = now - turn
        return turn
    }

    fun cancel() {
        left = null
    }

    private companion object {
        const val FULL = 360f

        /** Assez près de l'adversaire pour que la visée ordinaire prenne la suite. */
        const val ARRIVED = 14f

        // En degrés par demi-tick. Un tour dure un peu plus d'une demi-seconde
        const val GAIN = 4f
        const val FASTEST = 24f
        const val BRAKING = 0.3f
    }
}
