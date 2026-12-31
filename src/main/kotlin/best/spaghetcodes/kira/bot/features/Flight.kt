package best.spaghetcodes.kira.bot.features

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Choisit par où courir pour semer plusieurs dangers à la fois sans finir dans un coin. Ne dépend pas de Minecraft.
 */
class Flight {

    /** @property pace ce qu'il parcourt en un tick, [reach] la distance à laquelle il blesse */
    class Danger(val x: Double, val z: Double, val pace: Double, val reach: Double)

    /** Direction choisie, en radians depuis l'axe des x, ou null avant le premier choix. */
    var heading: Double? = null
        private set

    fun reset() {
        heading = null
    }

    fun choose(x: Double, z: Double, dangers: List<Danger>, space: OpenSpace): Double {
        val best = HEADINGS.minByOrNull { cost(it, x, z, dangers, space) }!!
        heading = best
        return best
    }

    private fun cost(angle: Double, x: Double, z: Double, dangers: List<Danger>, space: OpenSpace): Double {
        val dx = cos(angle)
        val dz = sin(angle)
        val free = (space.room(x, z, dx, dz, HORIZON * RUN + ROOM) - BODY).coerceAtLeast(0.0)
        var cost = 0.0
        for (danger in dangers) {
            var hisX = danger.x
            var hisZ = danger.z
            for (step in 1..STEPS) {
                val walked = minOf(free, RUN * HORIZON * step / STEPS)
                val gapX = x + dx * walked - hisX
                val gapZ = z + dz * walked - hisZ
                val gap = hypot(gapX, gapZ).coerceAtLeast(0.1)
                val advance = minOf(gap, danger.pace * HORIZON / STEPS)
                hisX += gapX / gap * advance
                hisZ += gapZ / gap * advance
                val left = (danger.reach + COMFORT - (gap - advance)) / COMFORT
                if (left > 0) cost += left * left
            }
        }
        val beyond = (free - HORIZON * RUN).coerceAtMost(ROOM) / ROOM
        cost += CRAMPED * (1 - beyond)
        heading?.let { cost += TURN * abs(Math.IEEEremainder(angle - it, 2 * Math.PI)) }
        return cost
    }

    private companion object {
        val HEADINGS = (0 until 24).map { 2 * Math.PI * it / 24 }

        /** En courant et en sautant, en blocs par tick. */
        const val RUN = 0.3

        /** Durée essayée d'avance, en ticks. */
        const val HORIZON = 24.0
        const val STEPS = 4

        /** Au-delà de sa portée plus cette marge, un danger ne compte plus. */
        const val COMFORT = 6.0
        const val BODY = 0.4

        /** Place voulue au bout de la course, en blocs, et ce que coûte d'en manquer. */
        const val ROOM = 8.0
        const val CRAMPED = 2.0
        const val TURN = 0.15
    }
}
