package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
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
 * Seulement quand un bloc à portée de main lui cache l'adversaire assez longtemps. Un bloc qui ne cède pas fait partie de l'arène : il
 * renonce pour un moment.
 */
class Breach {

    private var blockedSince = 0L
    private var block: BlockPos? = null
    private var startedAt = 0L
    private var pausedUntil = 0L

    val isActive: Boolean
        get() = block != null

    /** À appeler à chaque passage. Vrai si la stratégie ne doit rien faire d'autre. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        val now = Clock.now()
        // Il peut frapper : casser un bloc sous ses coups coûterait plus que le mur
        val isFight = player.hurtTime > 0 ||
            EntityUtils.getDistanceNoY(player, opponent) <= FIGHT_DISTANCE && player.canEntityBeSeen(opponent)
        if (isFight) {
            stop()
            pausedUntil = maxOf(pausedUntil, now + FIGHT_MS)
            return false
        }
        val current = block
        if (current != null) {
            if (now - startedAt > if (isPlanks(current)) MAX_PLANKS_MS else MAX_DIG_MS) pausedUntil = now + PAUSE_MS
            if (now < pausedUntil || !isSolid(current) || !isInReach(player, current)) stop() else return dig(player, current)
        }
        val obstacle = if (now >= pausedUntil) obstacle(player, opponent) else null
        // Tant que le mur tombe bloc après bloc, inutile d'attendre d'être de nouveau arrêté
        val isStuck = player.isCollidedHorizontally || now - startedAt < MAX_DIG_MS
        if (obstacle == null) blockedSince = 0L else if (blockedSince == 0L) blockedSince = now
        if (obstacle == null || now - blockedSince < if (isStuck) STUCK_MS else BLOCKED_MS) return false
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
        val isWood = isPlanks(block)
        if (!Inventory.select(if (isWood) "hatchet" else "pickaxe")) Inventory.select(if (isWood) "pickaxe" else "hatchet")
        val dx = block.x + 0.5 - player.posX
        val dz = block.z + 0.5 - player.posZ
        Aim.heldYaw = Vec3(dx, 0.0, dz).yaw
        Aim.heldPitch = -Math.toDegrees(atan2(block.y + 0.5 - player.posY - player.eyeHeight, hypot(dx, dz))).toFloat()
        Mouse.dig()
        return true
    }

    /** Le premier bloc qui cache l'adversaire ou qui barre le passage, s'il est à portée de main. */
    private fun obstacle(player: EntityPlayer, opponent: EntityPlayer): BlockPos? {
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        val chest = Vec3(opponent.posX, opponent.posY + 1.2, opponent.posZ)
        val block = mc.theWorld.rayTraceBlocks(eyes, chest, false, true, false)?.blockPos ?: lowBlock(player, opponent)
        return block?.takeIf { isInReach(player, it) }
    }

    /** Une fois le trou fait à hauteur des yeux, il reste le bloc du bas : à casser aussi, si l'on ne peut pas sauter dessus. */
    private fun lowBlock(player: EntityPlayer, opponent: EntityPlayer): BlockPos? {
        val dx = opponent.posX - player.posX
        val dz = opponent.posZ - player.posZ
        val step = LOW_REACH / hypot(dx, dz).coerceAtLeast(LOW_REACH)
        val knees = Vec3(player.posX, player.posY + 0.5, player.posZ)
        val ahead = Vec3(knees.xCoord + dx * step, knees.yCoord, knees.zCoord + dz * step)
        return mc.theWorld.rayTraceBlocks(knees, ahead, false, true, false)?.blockPos?.takeIf { isSolid(it.add(0, 2, 0)) }
    }

    private fun isPlanks(block: BlockPos): Boolean = mc.theWorld.getBlockState(block).block === Blocks.planks

    private fun isSolid(block: BlockPos): Boolean = !mc.theWorld.isAirBlock(block)

    private fun isInReach(player: EntityPlayer, block: BlockPos): Boolean =
        player.getDistance(block.x + 0.5, block.y + 0.5 - player.eyeHeight, block.z + 0.5) <= REACH

    private companion object {
        const val REACH = 3.5

        /** Assez près pour échanger des coups, et temps à se battre avant de reprendre la hache. */
        const val FIGHT_DISTANCE = 4f
        const val FIGHT_MS = 500L
        const val LOW_REACH = 1.5

        /** Le temps de voir qu'il ne s'agit pas d'un simple frôlement, puis d'un pilier qu'il contourne en marchant. */
        const val STUCK_MS = 250L
        const val BLOCKED_MS = 1000L

        /** Une planche cède en une demi-seconde à la hache de diamant, une et demie à celle en bois, l'obsidienne en deux à la pioche. */
        const val MAX_DIG_MS = 2500L
        const val MAX_PLANKS_MS = 1800L
        const val PAUSE_MS = 15_000L
    }
}
