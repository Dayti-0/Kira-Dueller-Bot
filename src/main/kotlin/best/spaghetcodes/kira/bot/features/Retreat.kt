package best.spaghetcodes.kira.bot.features

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Choisit de quel côté aller pour tenir l'adversaire à distance sans se laisser enfermer.
 *
 * Reculer tout droit mène contre un mur, puis dans un coin. Le bot essaie donc d'avance chaque direction, et garde
 * celle qui laisse à la fois de la distance avec l'adversaire et de la place derrière lui : il finit par tourner
 * autour de l'adversaire au lieu de traverser l'arène à reculons. Ne dépend pas de Minecraft.
 */
class Retreat {

    /** Touches à tenir. [forward] et [left] valent -1, 0 ou 1. */
    class Way(val forward: Int, val left: Int)

    var way = Way(0, 0)
        private set

    /**
     * À appeler à chaque passage.
     *
     * @param lookX direction du regard, de longueur 1
     * @param side côté préféré quand tout se vaut
     */
    fun choose(
        x: Double, z: Double, lookX: Double, lookZ: Double, opponentX: Double, opponentZ: Double, space: OpenSpace, side: Side,
        mySpeed: Double = 1.0, hisSpeed: Double = 1.0
    ): Way {
        way = WAYS.minByOrNull { cost(it, x, z, lookX, lookZ, opponentX, opponentZ, space, side, mySpeed, hisSpeed) } ?: way
        return way
    }

    private fun cost(
        way: Way, x: Double, z: Double, lookX: Double, lookZ: Double, opponentX: Double, opponentZ: Double, space: OpenSpace, side: Side,
        mySpeed: Double, hisSpeed: Double
    ): Double {
        val length = hypot(way.forward.toDouble(), way.left.toDouble())
        val dx = (lookX * way.forward + lookZ * way.left) / length
        val dz = (lookZ * way.forward - lookX * way.left) / length
        val free = (space.room(x, z, dx, dz, 2 * RANGE) - BODY).coerceAtLeast(0.0)
        val speed = (if (way.forward > 0) RUN else WALK) * mySpeed

        // Il avance vers le bot pendant que celui-ci se déplace
        var hisX = opponentX
        var hisZ = opponentZ
        var myX = x
        var myZ = z
        var closest = Double.MAX_VALUE
        for (step in 1..STEPS) {
            val walked = minOf(free, speed * HORIZON * step / STEPS)
            myX = x + dx * walked
            myZ = z + dz * walked
            val gap = hypot(myX - hisX, myZ - hisZ).coerceAtLeast(0.1)
            val advance = minOf(gap, APPROACH * hisSpeed * HORIZON / STEPS)
            hisX += (myX - hisX) / gap * advance
            hisZ += (myZ - hisZ) / gap * advance
            closest = minOf(closest, gap - advance)
        }
        val gap = hypot(myX - hisX, myZ - hisZ).coerceAtLeast(0.1)
        val danger = ((COMFORT - closest) / (COMFORT - REACH)).coerceAtLeast(0.0)
        val cramped = 1 - roomBehind(myX, myZ, (myX - hisX) / gap, (myZ - hisZ) / gap, space)
        val changes = abs(way.forward - this.way.forward) + abs(way.left - this.way.left)
        val preferred = if (way.left == (if (side == Side.LEFT) 1 else -1)) 0.0 else SIDE
        return danger * danger + ROOM * cramped + CHANGE * changes + preferred +
            (if (way.forward > 0) FORWARD else if (way.forward < 0) BACK else 0.0)
    }

    /** De 0 (dans un coin) à 1 (rien derrière lui sur [RANGE] blocs), dans le demi-cercle opposé à l'adversaire. */
    private fun roomBehind(x: Double, z: Double, awayX: Double, awayZ: Double, space: OpenSpace): Double {
        var sum = 0.0
        for (angle in ANGLES) {
            val c = cos(angle)
            val s = sin(angle)
            sum += space.room(x, z, awayX * c - awayZ * s, awayX * s + awayZ * c, RANGE)
        }
        return sum / (RANGE * ANGLES.size)
    }

    companion object {
        /** En blocs par tick : à reculons ou de côté, puis en courant en avant. */
        private const val WALK = 0.216
        private const val RUN = 0.28

        /** Vitesse moyenne de l'adversaire vers le bot, ralenti par les coups de canne. */
        private const val APPROACH = 0.16

        /** Durée essayée d'avance, en ticks. */
        private const val HORIZON = 16.0
        private const val STEPS = 4

        /** Plus près que [COMFORT], le danger monte. À [REACH], l'adversaire frappe. */
        private const val COMFORT = 6.0
        private const val REACH = 3.0

        /** Marge gardée devant un mur, et distance au-delà de laquelle avoir plus de place n'apporte rien. */
        private const val BODY = 0.4
        private const val RANGE = 12.0

        /** Ce que pèse la place qui manque, le danger pesant 1. */
        private const val ROOM = 2.0

        /** Petites préférences, pour départager : garder ses touches, son côté, et reculer plutôt qu'avancer. */
        private const val CHANGE = 0.02
        private const val SIDE = 0.02
        private const val FORWARD = 0.1
        private const val BACK = 0.05

        private val ANGLES = listOf(0.0, 45.0, -45.0, 90.0, -90.0).map { Math.toRadians(it) }

        private val WAYS = (-1..1).flatMap { forward -> (-1..1).map { left -> Way(forward, left) } }
            .filterNot { it.left == 0 && it.forward >= 0 }
    }
}
