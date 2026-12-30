package best.spaghetcodes.kira.bot.features

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Vers où jeter une potion pour qu'elle éclate sur soi, en pleine course.
 *
 * Une potion soigne d'autant mieux qu'elle éclate près des pieds, et plus du tout à quatre blocs. Elle met quelques
 * ticks à tomber, pendant lesquels le joueur avance : jetée tout droit vers le bas, elle éclaterait derrière lui.
 * Ne dépend pas de Minecraft.
 */
object SplashThrow {

    /** [pitch] : hauteur du regard, en degrés. [share] : part de la potion reçue, de 0 à 1. [ticks] : durée du vol. */
    class Throw(val pitch: Float, val share: Double, val ticks: Int)

    /**
     * Le meilleur lancer pour un joueur qui regarde où il court.
     *
     * @param speed blocs parcourus par tick en ce moment
     * @param pace blocs parcourus par tick en pleine course : la vitesse y revient vite au sol, lentement en l'air
     * @param height hauteur des pieds au-dessus du sol
     * @param rise vitesse verticale, en blocs par tick
     */
    fun best(speed: Double, pace: Double, height: Double = 0.0, rise: Double = 0.0): Throw =
        PITCHES.map { fly(it.toFloat(), speed, pace, height, rise) }.maxByOrNull { it.share - it.ticks * WAIT }!!

    /** Refait le vol tick par tick, comme le serveur : il compte la distance juste avant que la potion ne touche le sol. */
    private fun fly(pitch: Float, speed: Double, pace: Double, height: Double, rise: Double): Throw {
        val ahead = cos(Math.toRadians(pitch.toDouble()))
        val up = -sin(Math.toRadians(pitch - RAISED))
        val length = hypot(ahead, up)
        var vx = ahead / length * SPEED
        var vy = up / length * SPEED
        var x = 0.0
        var y = height + HAND
        var myX = 0.0
        var myY = height
        var climb = rise
        var mySpeed = speed
        for (tick in 1..MAX_TICKS) {
            myX += mySpeed
            val isFlying = myY > 0 || climb > 0
            mySpeed += (pace * (if (isFlying) AIR_PACE else 1.0) - mySpeed) * (if (isFlying) AIR_GRIP else GRIP)
            if (isFlying) {
                myY = (myY + climb).coerceAtLeast(0.0)
                climb = (climb - FALL) * AIR_DRAG
            }
            if (y + vy <= 0) {
                val distance = sqrt((myX - x) * (myX - x) + (myY - y) * (myY - y) + SIDE * SIDE)
                return Throw(pitch, (1 - distance / RANGE).coerceAtLeast(0.0), tick)
            }
            x += vx
            y += vy
            vx *= DRAG
            vy = vy * DRAG - GRAVITY
        }
        return Throw(pitch, 0.0, MAX_TICKS)
    }

    private val PITCHES = 20..90

    /** Le jeu lance les potions 20° plus haut que le regard. */
    private const val RAISED = 20.0
    private const val SPEED = 0.5
    private const val DRAG = 0.99
    private const val GRAVITY = 0.05

    /** Elle part 10 cm sous les yeux, et 16 cm à droite. */
    private const val HAND = 1.52
    private const val SIDE = 0.16

    /** Chute d'un joueur. */
    private const val FALL = 0.08
    private const val AIR_DRAG = 0.98

    /** Part de l'écart avec la pleine course rattrapée à chaque tick, et vitesse que l'on garde en l'air. */
    private const val GRIP = 0.454
    private const val AIR_GRIP = 0.09
    private const val AIR_PACE = 0.75

    private const val RANGE = 4.0

    /** Ce que coûte un tick d'attente, en part de potion : d'ici là, un coup peut tout changer. */
    private const val WAIT = 0.04
    private const val MAX_TICKS = 40
}
