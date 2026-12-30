package best.spaghetcodes.kira.bot.player

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Demi-tour vers un adversaire qui vient de se téléporter, avec une perle, hors du champ de vision.
 *
 * Le bot se retourne alors posément : il prend de la vitesse, puis ralentit avant d'arriver. Tout le reste du temps,
 * [limit] ne change rien.
 */
class SlowTurn {

    private var x = Double.NaN
    private var z = Double.NaN

    /** Demi-ticks pendant lesquels l'adversaire compte encore comme tout juste téléporté. */
    private var fresh = 0

    /** Vitesse du demi-tour, en degrés par demi-tick, ou null s'il n'y en a pas. */
    private var speed: Float? = null

    /** Où est l'adversaire, à chaque demi-tick. */
    fun see(x: Double, z: Double) {
        // Le jeu fait glisser un joueur téléporté jusqu'à sa nouvelle place, en trois ticks. NaN n'est jamais plus grand
        if (hypot(x - this.x, z - this.z) > TELEPORT) fresh = FRESH_PASSES else if (fresh > 0) fresh--
        this.x = x
        this.z = z
    }

    /** De combien de degrés tourner au plus pendant ce demi-tick, ou null pour tourner comme d'habitude. */
    fun limit(gap: Float): Float? {
        val left = abs(gap)
        val current = speed ?: if (fresh > 0 && left > OUT_OF_SIGHT) START else return null
        if (left < ARRIVED) {
            cancel()
            return null
        }
        speed = minOf(current + GAIN, FASTEST)
        return minOf(current, maxOf(left * BRAKING, START))
    }

    /** Le bot regarde ailleurs exprès : le demi-tour suivant se fera comme d'habitude. */
    fun cancel() {
        fresh = 0
        speed = null
    }

    /** L'adversaire n'est plus suivi des yeux. */
    fun reset() {
        x = Double.NaN
        z = Double.NaN
        cancel()
    }

    private companion object {
        /** En blocs par demi-tick : bien plus que la course, la potion de vitesse ou le recul d'un coup. */
        const val TELEPORT = 1.5
        const val FRESH_PASSES = 10

        /** Moitié de la largeur de l'image, en degrés, avec l'angle de vue du jeu. */
        const val OUT_OF_SIGHT = 50f
        const val ARRIVED = 6f

        // En degrés par demi-tick. Un demi-tour complet dure deux tiers de seconde
        const val START = 3f
        const val GAIN = 1f
        const val FASTEST = 9f
        const val BRAKING = 0.3f
    }
}
