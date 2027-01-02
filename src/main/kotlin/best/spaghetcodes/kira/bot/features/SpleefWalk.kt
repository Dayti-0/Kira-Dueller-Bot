package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Walk
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Où courir sur un sol plein de trous. Essaie d'avance chaque façon de marcher ou de sauter, et garde celle qui laisse
 * le plus de sol autour du joueur, à la bonne distance de l'adversaire.
 *
 * Ne dépend pas de Minecraft.
 *
 * @property fightDistance distance voulue avec l'adversaire, en blocs
 */
class SpleefWalk(private val fightDistance: Double) {

    /**
     * Une façon de marcher.
     *
     * @property yaw cap à prendre pour cela, ou null si le regard peut rester où il est
     * @property fallsIn ticks avant de tomber dans le vide, ou null s'il n'y tombe pas
     */
    class Way(val input: Walk.Input, val yaw: Float?, val fallsIn: Int?, val x: Double, val z: Double, val cost: Double)

    /**
     * La meilleure façon de marcher depuis [start].
     *
     * @param bowTicks ticks pendant lesquels son arc bandé le ralentit
     * @param level hauteur du dernier sol où il s'est posé : là où remonter s'il n'y a que du vide dessous
     * @param mayTurn faux si le regard doit rester sur l'adversaire
     * @param whim direction du moment, en radians : sans elle, le joueur irait toujours au même endroit
     */
    fun best(
        start: Walk, floor: SpleefFloor, opponentX: Double, opponentZ: Double, whim: Double, mayTurn: Boolean, mayJump: Boolean = true,
        bowTicks: Int = 0, level: Double = start.y
    ): Way {
        val isFlying = !start.isOnGround
        var best: Way? = null
        fun consider(input: Walk.Input, yaw: Float?) {
            val way = follow(start.copy(), floor, input, yaw, opponentX, opponentZ, whim, bowTicks, level)
            if (way.cost < (best?.cost ?: Double.MAX_VALUE)) best = way
        }
        for (forward in -1..1) for (left in -1..1) {
            consider(Walk.Input(forward, left, false), null)
            if (!isFlying && mayJump && (forward != 0 || left != 0)) consider(Walk.Input(forward, left, true), null)
        }
        val kept = best!!
        if (!mayTurn || kept.cost < TURN_COST) return kept
        for (i in 0 until HEADINGS) consider(Walk.Input(1, 0, mayJump && !isFlying), start.yaw + 360f * i / HEADINGS)
        return best!!
    }

    private fun follow(
        walk: Walk, floor: SpleefFloor, input: Walk.Input, yaw: Float?, opponentX: Double, opponentZ: Double, whim: Double,
        bowTicks: Int, level: Double
    ): Way {
        val fromX = walk.x
        val fromZ = walk.z
        walk.fits = floor::isClear
        val top = floor.under(walk.x, walk.y, walk.z)
        var turned = 0f
        var hasLeftGround = !walk.isOnGround
        var ticks = 0
        var fallsIn: Int? = null
        // En plein saut au-dessus d'un trou, rien n'est perdu tant qu'il n'est pas plus bas que le sol
        var lowest = if (top == SpleefFloor.NOTHING) minOf(walk.y, level) else top
        while (ticks < (if (hasLeftGround) MAX_FLIGHT_TICKS else RUN_TICKS)) {
            if (yaw != null) {
                val gap = wrap(yaw - walk.yaw)
                val step = gap.coerceIn(-TURN_SPEED, TURN_SPEED)
                walk.yaw += step
                turned = abs(gap - step)
            }
            walk.ground = floor.under(walk.x, walk.y, walk.z, ticks)
            walk.isUsingItem = ticks < bowTicks
            // Tourner d'abord : un saut part dans la direction du regard
            walk.step(if (turned > ALIGNED) Walk.Input(0, 0, false) else input)
            ticks++
            if (walk.ground == SpleefFloor.NOTHING && walk.y < lowest - DEEP) {
                fallsIn = ticks
                break
            }
            if (walk.isOnGround) {
                if (hasLeftGround) break
            } else {
                hasLeftGround = true
            }
            if (walk.ground != SpleefFloor.NOTHING) lowest = walk.ground
        }
        val cost = cost(walk, floor, ticks, fallsIn, fromX, fromZ, opponentX, opponentZ, whim, dropped = top - walk.y, level) +
            if (yaw != null) TURN_COST else 0.0
        return Way(input, yaw, fallsIn, walk.x, walk.z, cost)
    }

    private fun cost(
        walk: Walk, floor: SpleefFloor, ticks: Int, fallsIn: Int?, fromX: Double, fromZ: Double,
        opponentX: Double, opponentZ: Double, whim: Double, dropped: Double, level: Double
    ): Double {
        // Rien à faire ? Au moins se rapprocher du sol : le double saut partira de là
        if (fallsIn != null) return FALL_COST - fallsIn + floor.gapTo(walk.x, level, walk.z, ticks) * GAP_COST
        val room = floor.roomAround(walk.x, walk.ground, walk.z, ticks)
        // Un peu plus loin dans le même élan : c'est là que mènera le saut suivant
        val dx = (walk.x - fromX) / ticks
        val dz = (walk.z - fromZ) / ticks
        val ahead = floor.roomAround(walk.x + dx * AHEAD_TICKS, walk.ground, walk.z + dz * AHEAD_TICKS, ticks)
        val distance = hypot(opponentX - walk.x, opponentZ - walk.z)
        val pace = hypot(dx, dz).coerceAtMost(FULL_PACE)
        val wish = (dx * cos(whim) + dz * sin(whim)).coerceIn(-FULL_PACE, FULL_PACE)
        val missing = (FULL_ROOM - room) / FULL_ROOM
        return missing * ROOM_COST + missing * missing * TIGHT_COST + (FULL_ROOM - ahead) / FULL_ROOM * AHEAD_COST +
            abs(distance - fightDistance) * DISTANCE_COST - pace * PACE_GAIN - wish * WISH_GAIN +
            (if (dropped > 0.5) LOWER_COST else 0.0)
    }

    companion object {
        private const val HEADINGS = 8

        /** En degrés par tick : la vitesse de rotation d'origine du bot. */
        private const val TURN_SPEED = 28f
        private const val ALIGNED = 20f

        private const val RUN_TICKS = 10
        private const val MAX_FLIGHT_TICKS = 70
        private const val AHEAD_TICKS = 6

        /** Assez bas sous le sol pour ne plus pouvoir y remonter. */
        private const val DEEP = 0.6
        private const val FULL_ROOM = 25.0
        private const val FULL_PACE = 0.3

        /** Quitter l'adversaire des yeux ne vaut la peine que si le sol manque vraiment. */
        private const val TURN_COST = 5.0
        const val FALL_COST = 100.0
        private const val GAP_COST = 5.0
        private const val ROOM_COST = 4.0
        private const val TIGHT_COST = 6.0
        private const val AHEAD_COST = 2.0
        private const val DISTANCE_COST = 0.12
        private const val PACE_GAIN = 10.0
        private const val WISH_GAIN = 1.0
        private const val LOWER_COST = 3.0

        fun wrap(angle: Float): Float {
            val turned = angle % 360f
            return if (turned >= 180f) turned - 360f else if (turned < -180f) turned + 360f else turned
        }
    }
}
