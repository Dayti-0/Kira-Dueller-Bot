package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.EntityLiving
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Court loin d'un danger qui ne dure pas ou qui va moins vite que le bot : un adversaire plein de force, ou des monstres.
 *
 * Les monstres marchent, le bot court : en quelques secondes ils sont loin derrière, et l'adversaire qui a suivi est seul.
 */
class Evasion {

    private val flight = Flight()
    private var threats: List<EntityLiving> = emptyList()
    private var space: OpenSpace? = null
    private var seenAt = 0L
    private var isFurious = false

    var isRunning = false
        private set

    fun isWanted(player: EntityPlayer, distance: Float, isFurious: Boolean, isWary: Boolean, beasts: List<EntityLiving>): Boolean {
        this.isFurious = isFurious || isWary
        threats = beasts
        if (isFurious) return distance <= if (isRunning) FURY_CLEAR else FURY_NEAR
        if (isWary) return distance <= if (isRunning) WARY_CLEAR else WARY_NEAR
        if (beasts.any { Beasts.isHissing(it) && gap(player, it) <= BLAST }) return true
        val nearest = beasts.minOfOrNull { gap(player, it) - Beasts.reachOf(it) } ?: return false
        if (distance < CONTACT) return false
        return nearest <= if (isRunning) BEAST_CLEAR else BEAST_NEAR
    }

    fun run(player: EntityPlayer, opponent: EntityPlayer) {
        isRunning = true
        val dangers = threats.map { Flight.Danger(it.posX, it.posZ, BEAST_PACE, Beasts.reachOf(it)) } +
            Flight.Danger(opponent.posX, opponent.posZ, PLAYER_PACE, if (isFurious) FURY_REACH else REACH)
        val heading = flight.choose(player.posX, player.posZ, dangers, spaceAround(player))
        Aim.projectile = null
        Aim.heldYaw = Math.toDegrees(heading).toFloat() - 90f
        // Le temps de se retourner, reculer éloigne déjà
        val turn = abs(MathHelper.wrapAngleTo180_float(Aim.heldYaw!! - player.rotationYaw))
        if (turn > 90f) Movement.startBackward() else Movement.startForward()
        Movement.startSprinting()
        if (turn > 90f) Movement.stopJumping() else Movement.startJumping()
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        flight.reset()
        Aim.heldYaw = null
        Movement.stopJumping()
        Movement.startForward()
    }

    private fun gap(player: EntityPlayer, beast: EntityLiving) = hypot(beast.posX - player.posX, beast.posZ - player.posZ)

    private fun spaceAround(player: EntityPlayer): OpenSpace {
        val now = Clock.now()
        val known = space
        if (known != null && now - seenAt < LOOK_AGAIN_MS) return known
        seenAt = now
        return OpenSpace(player.posX, player.posZ) { dx, dz -> WorldUtils.roomTowards(player, Vec3(dx, 0.0, dz), SIGHT) }.also { space = it }
    }

    private companion object {
        /** Distances à l'adversaire dopé : la fuite commence, puis s'arrête. */
        const val FURY_NEAR = 14f
        const val FURY_CLEAR = 18f

        /** Il a encore de quoi se doper : le bot reste assez près pour l'y pousser, assez loin pour ne rien prendre. */
        const val WARY_NEAR = 11f
        const val WARY_CLEAR = 14f

        /** Au-delà, l'explosion d'un creeper ne blesse presque plus. */
        const val BLAST = 5.5

        /** Distances au monstre le plus proche, au-delà de sa portée. */
        const val BEAST_NEAR = 2.0
        const val BEAST_CLEAR = 6.0

        /** L'adversaire est au contact : lui tourner le dos coûterait plus que ses monstres. */
        const val CONTACT = 3.6f

        /** En blocs par tick. */
        const val BEAST_PACE = 0.17
        const val PLAYER_PACE = 0.26
        const val REACH = 3.0
        const val FURY_REACH = 5.0

        const val LOOK_AGAIN_MS = 250L
        const val SIGHT = 24
    }
}
