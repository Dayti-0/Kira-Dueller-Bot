package best.spaghetcodes.kira.bot.player

import kotlin.math.abs

/**
 * Tour complet sur soi-même, qui finit sur l'adversaire.
 *
 * Le bot prend de la vitesse, tourne, puis ralentit avant d'arriver. S'il ne faisait pas face à l'adversaire, il va
 * d'abord dans le sens le plus court pour le retrouver, et fait un tour de plus.
 */
class FullTurn {

    /** Vitesses en degrés par demi-tick. [braking] : part de ce qui reste à tourner, au plus, en un demi-tick. */
    enum class Pace(val gain: Float, val fastest: Float, val braking: Float) {
        /** Un peu plus d'une demi-seconde : le temps de bander l'arc le permet. */
        CALM(4f, 24f, 0.3f),

        /** Moins d'une demi-seconde : finit avant la fin d'un saut. */
        LEAP(6f, 30f, 0.35f),

        /**
         * Un tiers de seconde : l'adversaire qui vient d'être touché ne peut pas l'être de nouveau avant. Plus vite,
         * l'image lissée prendrait plus d'un demi-tour de retard et repartirait dans l'autre sens.
         */
        FLASH(18f, 36f, 0.45f)
    }

    /** Ce qu'il reste à tourner, en degrés, ou null hors d'un tour. */
    private var left: Float? = null
    private var speed = 0f
    private var pace = Pace.CALM

    val isActive: Boolean
        get() = left != null

    /** [gap] : angle qui sépare le regard de l'adversaire, entre -180 et 180. */
    fun start(gap: Float, pace: Pace = Pace.CALM, turns: Int = 1) {
        left = if (gap < 0) gap - FULL * turns else gap + FULL * turns
        speed = 0f
        this.pace = pace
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
        speed = minOf(speed + pace.gain, pace.fastest, abs(now) * pace.braking)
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
    }
}
