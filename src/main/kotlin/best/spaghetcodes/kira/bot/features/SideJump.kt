package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.RandomUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.MathHelper
import kotlin.math.abs

/**
 * Esquive celui qui bande son arc : se tourne à angle droit, saute en courant, revient face à l'adversaire et finit
 * le saut en parant. Il reste ensuite en garde un court instant au sol, puis repart d'un côté au hasard.
 *
 * Plus le saut va loin, plus il est dur de viser : le bot ne court vite que là où il regarde, et bloquer lui ôte de
 * l'élan. Au sol, la garde le ralentit cinq fois, mais sa durée change à chaque fois : on ne sait pas quand il repart.
 */
class SideJump(private val parry: SwordParry) {

    private var side = Side.random()
    private var facing = 0f
    private var hasTakenOff = false
    private var tookOffAt = 0L

    /** Fin de la garde au sol. Zéro tant que le bot n'est pas retombé. */
    private var restsUntil = 0L

    var isActive = false
        private set

    /** Il faut une épée en main, et le bouton droit libre. */
    val isPossible: Boolean
        get() = isActive || parry.isActive || parry.isPossible

    /** À appeler à chaque passage, de préférence en commençant au sol. */
    fun tick(player: EntityPlayer, hasRoom: (Side) -> Boolean) {
        val now = Clock.now()
        Movement.startForward()
        if (!player.onGround) {
            fly(now)
            return
        }
        if (isActive && hasTakenOff && rest(now)) return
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
        val left = abs(MathHelper.wrapAngleTo180_float(heading - player.rotationYaw))
        Aim.heldYaw = heading
        Movement.startSprinting()
        // Le pas de côté aide à partir, mais freinerait la course une fois tourné
        if (left > SIDESTEP_ANGLE) Strafe.towards(side) else Strafe.stop()
        if (left < JUMP_ANGLE) Movement.singleJump(60)
    }

    private fun fly(now: Long) {
        if (!hasTakenOff) {
            hasTakenOff = true
            tookOffAt = now
            restsUntil = 0L
        }
        if (now - tookOffAt >= LOOK_BACK_MS) Aim.heldYaw = null
        if (now - tookOffAt >= GUARD_MS) parry.hold(HOLD_MS)
    }

    /** Vrai tant que la garde au sol dure. */
    private fun rest(now: Long): Boolean {
        if (restsUntil == 0L) restsUntil = now + RandomUtils.randomIntInRange(0, MAX_REST_MS)
        if (now >= restsUntil) return false
        Aim.heldYaw = null
        Strafe.stop()
        parry.hold(HOLD_MS)
        return true
    }

    /** Rend le regard. La parade en cours se finit d'elle-même. */
    fun stop() {
        if (!isActive) return
        isActive = false
        hasTakenOff = false
        Aim.heldYaw = null
    }

    private companion object {
        const val ANGLE = 90f
        const val SIDESTEP_ANGLE = 40f
        const val JUMP_ANGLE = 30f

        /** Après le décollage : il revient face à l'adversaire, puis lève l'épée une fois l'élan pris. */
        const val LOOK_BACK_MS = 150L
        const val GUARD_MS = 300L

        /** La parade est prolongée d'autant à chaque passage. */
        const val HOLD_MS = 150L

        /** Garde au sol entre deux sauts, au plus. */
        const val MAX_REST_MS = 300

        /** Chance sur cent de changer de côté à chaque saut : ni toujours, ni jamais, pour rester imprévisible. */
        const val SWAP_CHANCE = 45
    }
}
