package best.spaghetcodes.kira.bot.control

import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemBow
import net.minecraft.item.ItemSword
import net.minecraft.util.MathHelper
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Qui peut toucher qui.
 *
 * Le jeu montre l'adversaire là où il était quelques ticks plus tôt, et l'adversaire voit le bot avec le même retard.
 * Ce qui compte est la distance que lui voit : de sa vraie place d'aujourd'hui à l'ancienne place du bot.
 */
class GuardSight {

    /** Anciennes places du bot, de la plus vieille à la plus récente. */
    private val places = ArrayDeque<Point>()
    private var opponentPlace: Point? = null
    private var opponentSpeed = Point(0.0, 0.0)

    class Point(val x: Double, val z: Double) {
        fun distanceTo(other: Point) = hypot(x - other.x, z - other.z)
    }

    /** À appeler une fois par tick. */
    fun observe(player: EntityPlayer, opponent: EntityPlayer) {
        places.addLast(Point(player.posX, player.posZ))
        if (places.size > LAG_TICKS + 1) places.removeFirst()
        val place = Point(opponent.posX, opponent.posZ)
        opponentSpeed = opponentPlace?.let { Point(place.x - it.x, place.z - it.z) } ?: Point(0.0, 0.0)
        opponentPlace = place
    }

    /** L'adversaire a de quoi frapper en main, regarde le bot et le voit à portée. */
    fun isThreatened(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        val place = opponentPlace ?: return false
        if (opponent.isUsingItem || !canHitBack(player, opponent)) return false
        val now = foresee(place, opponentSpeed, opponent.rotationYaw, opponent.onGround, LAG_TICKS)
        return now.distanceTo(places.first()) <= HIS_REACH
    }

    /** L'adversaire a de quoi frapper en main et regarde le bot : touché de près, il peut rendre le coup. */
    fun canHitBack(player: EntityPlayer, opponent: EntityPlayer): Boolean =
        angleTo(opponent, player) <= FACING && when (opponent.heldItem?.item) {
            is ItemBow -> false
            is ItemSword -> true
            else -> !opponent.isUsingItem
        }

    /** Le bot a l'adversaire devant lui, à portée d'épée ou presque. */
    fun canStrike(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        if (angleTo(player, opponent) > AIMED) return false
        val x = opponent.posX - player.posX
        val z = opponent.posZ - player.posZ
        val distance = hypot(x, z)
        val speedX = opponentSpeed.x - (player.posX - player.lastTickPosX)
        val speedZ = opponentSpeed.z - (player.posZ - player.lastTickPosZ)
        val closing = -(x * speedX + z * speedZ) / distance.coerceAtLeast(0.1)
        return distance - closing.coerceAtLeast(0.0) <= MY_REACH
    }

    /** Angle, en degrés, entre le regard de [from] et la direction de [to]. */
    private fun angleTo(from: EntityPlayer, to: EntityPlayer): Double {
        val yaw = Math.toDegrees(atan2(to.posZ - from.posZ, to.posX - from.posX)) - 90
        return abs(MathHelper.wrapAngleTo180_double(yaw - from.rotationYaw))
    }

    internal companion object {
        const val LAG_TICKS = 3

        /** Portées de centre à centre : trois blocs, plus la moitié du corps visé. */
        const val HIS_REACH = 3.6
        const val MY_REACH = 3.6

        const val FACING = 45.0
        const val AIMED = 36.0

        // Déplacements de Minecraft : part de vitesse gardée à chaque tick, et élan donné par la course
        private const val GROUND_FRICTION = 0.546
        private const val AIR_FRICTION = 0.91
        private const val GROUND_PUSH = 0.127
        private const val AIR_PUSH = 0.0255

        /** Place d'un joueur dans [ticks] ticks, s'il court droit devant lui. */
        fun foresee(place: Point, speed: Point, yaw: Float, onGround: Boolean, ticks: Int): Point {
            val friction = if (onGround) GROUND_FRICTION else AIR_FRICTION
            val push = if (onGround) GROUND_PUSH else AIR_PUSH
            val angle = Math.toRadians(yaw.toDouble())
            var x = place.x
            var z = place.z
            var speedX = speed.x
            var speedZ = speed.z
            repeat(ticks) {
                speedX = speedX * friction - sin(angle) * push
                speedZ = speedZ * friction + cos(angle) * push
                x += speedX
                z += speedZ
            }
            return Point(x, z)
        }
    }
}
