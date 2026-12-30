package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.utils.RandomUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.MathHelper
import kotlin.math.abs

/**
 * Saute de côté en courant, puis pare face à l'adversaire tant qu'il est en l'air, et recommence.
 *
 * Bloquer au sol ralentit cinq fois : le bot devient une cible facile. En l'air, il garde l'élan du saut. L'épée ne
 * se baisse donc que le temps de se tourner et de sauter.
 */
class SideJump(private val parry: SwordParry) {

    private var side = Side.random()
    private var facing = 0f
    private var hasTakenOff = false

    var isActive = false
        private set

    /** Il faut une épée en main, et le bouton droit libre. */
    val isPossible: Boolean
        get() = isActive || parry.isActive || parry.isPossible

    /** À appeler à chaque passage, de préférence en commençant au sol. */
    fun tick(player: EntityPlayer, hasRoom: (Side) -> Boolean) {
        Movement.startForward()
        if (!player.onGround) {
            Aim.heldYaw = null
            parry.hold(AIR_MS)
            hasTakenOff = true
            return
        }
        parry.stop()
        if (!isActive || hasTakenOff) {
            isActive = true
            hasTakenOff = false
            // Le regard est revenu sur l'adversaire pendant le saut
            facing = player.rotationYaw
            if (RandomUtils.randomIntInRange(1, 100) <= SWAP_CHANCE) side = side.opposite
            if (!hasRoom(side)) side = side.opposite
        }
        val heading = facing + (if (side == Side.LEFT) -ANGLE else ANGLE)
        Aim.heldYaw = heading
        Movement.startSprinting()
        Strafe.towards(side)
        if (abs(MathHelper.wrapAngleTo180_float(heading - player.rotationYaw)) < TURNED) Movement.singleJump(60)
    }

    /** Rend le regard. La parade en cours se finit d'elle-même. */
    fun stop() {
        if (!isActive) return
        isActive = false
        Aim.heldYaw = null
    }

    private companion object {
        /** Avec la touche de côté en plus, le bot part à angle droit de l'adversaire. */
        const val ANGLE = 45f
        const val TURNED = 12f

        /** La parade est prolongée à chaque passage tant que le bot est en l'air. */
        const val AIR_MS = 150L

        /** Chance sur cent de changer de côté à chaque saut : ni toujours, ni jamais, pour rester imprévisible. */
        const val SWAP_CHANCE = 40
    }
}
