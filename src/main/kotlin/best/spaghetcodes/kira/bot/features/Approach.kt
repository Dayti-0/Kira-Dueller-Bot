package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.Extensions.yaw
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.Vec3

/** De loin, viser ne sert à rien : court vers l'adversaire en zigzag, en regardant où il va. */
class Approach {

    private var side = Side.random()
    private var turnAt = 0L
    private var isRunning = false

    fun tick(player: EntityPlayer, opponent: EntityPlayer) {
        isRunning = true
        val now = Clock.now()
        if (now >= turnAt) {
            side = side.opposite
            turnAt = now + RandomUtils.randomIntInRange(TURN_MIN, TURN_MAX)
        }
        val towards = Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).normalize()
        fun way(side: Side) = towards.rotateLeft(if (side == Side.LEFT) ANGLE else -ANGLE)
        if (!WorldUtils.hasRoom(player, way(side), 2) && WorldUtils.hasRoom(player, way(side.opposite), 2)) side = side.opposite
        Aim.heldYaw = way(side).yaw
        Strafe.stop()
        Movement.startForward()
        Movement.startSprinting()
    }

    fun stop() {
        if (!isRunning) return
        isRunning = false
        Aim.heldYaw = null
    }

    private companion object {
        const val ANGLE = 45.0
        const val TURN_MIN = 1000
        const val TURN_MAX = 2000
    }
}
