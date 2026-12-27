package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.ArrowFlight
import best.spaghetcodes.kira.core.mc
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.projectile.EntityArrow
import net.minecraft.util.Vec3
import kotlin.math.abs

/**
 * Une flèche adverse en vol.
 *
 * @property pass son passage à hauteur du bot, s'il restait sur place
 */
internal class IncomingArrow private constructor(
    val entity: EntityArrow, private val flight: ArrowFlight, val pass: ArrowFlight.Pass
) {

    /** Écart entre le bot et la flèche à son passage, compté vers la gauche de celui qui l'a tirée. */
    val side: Double = sideOf(Vec3(pass.dx, 0.0, pass.dz))

    private val halfWidth = halfWidth(flight.directionX, flight.directionZ)

    val isAtBodyHeight: Boolean
        get() = pass.height in -MARGIN..HEIGHT + MARGIN

    /** Part de [vector] perpendiculaire au tir, comptée comme [side]. */
    fun sideOf(vector: Vec3): Double = vector.xCoord * flight.directionZ - vector.zCoord * flight.directionX

    /** Place qui reste entre le corps et la flèche si le bot se décale de [shift]. Négative, elle touche. */
    fun gap(shift: Double): Double = abs(side - shift) - halfWidth

    /** Direction qui s'écarte de la flèche, du côté [side] (1 ou -1), en gagnant un peu de terrain. */
    fun wayOut(side: Int, advance: Double): Vec3 = Vec3(
        flight.directionZ * side - flight.directionX * advance, 0.0, -flight.directionX * side - flight.directionZ * advance
    ).normalize()

    companion object {
        /** Une flèche touche jusqu'à 30 cm du corps, large de 60 cm. */
        private const val MARGIN = 0.3
        private const val HALF_WIDTH = 0.6
        private const val HEIGHT = 1.8
        private const val MAX_FLIGHT_TICKS = 40

        /** Un corps est un carré posé droit sur la carte : vu de biais, il est plus large. */
        fun halfWidth(directionX: Double, directionZ: Double): Double = HALF_WIDTH * (abs(directionX) + abs(directionZ))

        /** Les flèches en vol que le bot n'a pas tirées, et qui ne l'ont pas encore dépassé. */
        fun all(player: EntityPlayer): List<IncomingArrow> = mc.theWorld.loadedEntityList
            .filterIsInstance<EntityArrow>()
            .filter { isFlying(it) && !isShotBy(player, it) }
            .mapNotNull { arrow ->
                val flight = ArrowFlight.of(arrow, arrow.shootingEntity)
                flight.passAt(player.posX, player.posY, player.posZ, MAX_FLIGHT_TICKS)?.let { IncomingArrow(arrow, flight, it) }
            }
            .filter { it.pass.ticks > 0 }

        /** Une flèche plantée ne bouge plus. */
        fun isFlying(arrow: EntityArrow) = !arrow.isDead && (arrow.posX != arrow.prevPosX || arrow.posZ != arrow.prevPosZ)
    }
}
