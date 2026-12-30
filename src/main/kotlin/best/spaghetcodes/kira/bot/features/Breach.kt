package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.Extensions.yaw
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Casse le mur que l'adversaire a posé entre les deux joueurs.
 *
 * Seulement quand le bot bute dessus sans voir l'adversaire. Un bloc qui ne cède pas fait partie de l'arène : il
 * renonce pour un moment.
 */
class Breach {

    private var stuckSince = 0L
    private var block: BlockPos? = null
    private var startedAt = 0L
    private var pausedUntil = 0L

    val isActive: Boolean
        get() = block != null

    /** À appeler à chaque passage. Vrai si la stratégie ne doit rien faire d'autre. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        val now = Clock.now()
        val current = block
        if (current != null) {
            if (now - startedAt > MAX_DIG_MS) pausedUntil = now + PAUSE_MS
            if (now < pausedUntil || !isSolid(current) || !isInReach(player, current)) stop() else return dig(player, current)
        }
        val obstacle = if (distance <= NEAR && now >= pausedUntil) obstacle(player, opponent) else null
        // Tant que le mur tombe bloc après bloc, inutile d'attendre d'être de nouveau arrêté
        val isStuck = player.isCollidedHorizontally || now - startedAt < MAX_DIG_MS
        if (obstacle == null || !isStuck) stuckSince = 0L else if (stuckSince == 0L) stuckSince = now
        if (obstacle == null || stuckSince == 0L || now - stuckSince < PATIENCE_MS) return false
        block = obstacle
        startedAt = now
        return dig(player, obstacle)
    }

    fun stop() {
        if (block == null) return
        block = null
        Mouse.stopDigging()
        Aim.heldYaw = null
        Aim.heldPitch = null
        Inventory.select("sword")
    }

    private fun dig(player: EntityPlayer, block: BlockPos): Boolean {
        Strafe.stop()
        Movement.stopJumping()
        Movement.startForward()
        val isWood = mc.theWorld.getBlockState(block).block === Blocks.planks
        if (!Inventory.select(if (isWood) "hatchet" else "pickaxe")) Inventory.select(if (isWood) "pickaxe" else "hatchet")
        val dx = block.x + 0.5 - player.posX
        val dz = block.z + 0.5 - player.posZ
        Aim.heldYaw = Vec3(dx, 0.0, dz).yaw
        Aim.heldPitch = -Math.toDegrees(atan2(block.y + 0.5 - player.posY - player.eyeHeight, hypot(dx, dz))).toFloat()
        Mouse.dig()
        return true
    }

    /** Le premier bloc entre les yeux du bot et l'adversaire, s'il est à portée de main. */
    private fun obstacle(player: EntityPlayer, opponent: EntityPlayer): BlockPos? {
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        val chest = Vec3(opponent.posX, opponent.posY + 1.2, opponent.posZ)
        val hit = mc.theWorld.rayTraceBlocks(eyes, chest, false, true, false) ?: return null
        return hit.blockPos.takeIf { isInReach(player, it) }
    }

    private fun isSolid(block: BlockPos): Boolean = !mc.theWorld.isAirBlock(block)

    private fun isInReach(player: EntityPlayer, block: BlockPos): Boolean =
        player.getDistance(block.x + 0.5, block.y + 0.5 - player.eyeHeight, block.z + 0.5) <= REACH

    private companion object {
        const val NEAR = 12f
        const val REACH = 3.5

        /** Le temps de voir qu'il ne s'agit pas d'un simple frôlement. */
        const val PATIENCE_MS = 250L

        /** Une planche cède en une demi-seconde à la hache, l'obsidienne en deux à la pioche. */
        const val MAX_DIG_MS = 2500L
        const val PAUSE_MS = 15_000L
    }
}
