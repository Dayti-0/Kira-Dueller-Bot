package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.Extensions.yaw
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.Vec3

/**
 * De loin, garder l'adversaire dans le viseur ne sert à rien : le bot court vers lui en zigzag, et regarde où il va.
 *
 * Il ne le fait que si l'adversaire n'a pas d'arc en main : pour éviter une flèche, mieux vaut la voir partir.
 */
class Approach(private val watch: OpponentWatch) {

    private var side = Side.random()
    private var turnAt = 0L
    /** Cette course tient le regard et les touches de côté. */
    var isRunning = false
        private set

    /**
     * À appeler à la place des pas de côté. Vrai quand cette course tient le regard et les touches de côté.
     *
     * @param canLookAway le bot ne lance rien, ne tire pas et ne mange pas
     */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float, canLookAway: Boolean): Boolean {
        if (!canLookAway || distance < MIN_DISTANCE || watch.usedBowWithin(BOW_MS)) return false
        isRunning = true
        val now = Clock.now()
        if (now >= turnAt) {
            side = side.opposite
            turnAt = now + RandomUtils.randomIntInRange(1000, 2000)
        }
        val towards = Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).normalize()
        fun way(side: Side) = towards.rotateLeft(if (side == Side.LEFT) ANGLE else -ANGLE)
        fun hasRoom(side: Side) = WorldUtils.hasRoom(player, way(side), 2)
        if (!hasRoom(side) && hasRoom(side.opposite)) side = side.opposite
        Aim.heldYaw = way(side).yaw
        Strafe.stop()
        return true
    }

    /** Rend le regard à la stratégie. À appeler au début de chaque passage. */
    fun stop() {
        if (!isRunning) return
        isRunning = false
        Aim.heldYaw = null
    }

    private companion object {
        /** Assez loin pour se retourner vers l'adversaire avant que la canne ou l'épée ne servent. */
        const val MIN_DISTANCE = 14f

        /** Celui qui vient de ranger son arc peut le ressortir. */
        const val BOW_MS = 5000L
        const val ANGLE = 45.0
    }
}
