package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.yaw
import net.minecraft.block.Block
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Casse le mur que l'adversaire a posé entre les deux joueurs.
 *
 * Seulement quand un bloc à portée de main lui cache l'adversaire assez longtemps. Un bloc qui ne cède pas dans le temps voulu,
 * ou que le jeu ne frappe même pas, est laissé pour un moment : le bot passe à côté au lieu d'attendre devant.
 *
 * @param canBreak vrai pour les blocs qui en valent la peine : ceux du terrain se contournent
 */
class Breach(private val canBreak: (Block) -> Boolean = { true }) {

    private var blockedSince = 0L
    private var block: BlockPos? = null
    private var startedAt = 0L
    private var pausedUntil = 0L
    private val watch = DigWatch()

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
        block?.let { chosen ->
            val current = firstOnTheWay(player, chosen)
            if (current != chosen) aimAt(current, now)
            val isLeft = !isWorthIt(current) || !isInReach(player, current) || watch.isRefused(now, current) ||
                watch.givesUp(now, player.isSwingInProgress, ticksToBreak(player, current))
            if (isLeft) stop() else return dig(player, current)
        }
        val obstacle = if (now >= pausedUntil) obstacle(player, opponent)?.takeIf { !watch.isRefused(now, it) } else null
        // Tant que le mur tombe bloc après bloc, inutile d'attendre d'être de nouveau arrêté
        val isStuck = player.isCollidedHorizontally || now - startedAt < MAX_DIG_MS || isAbove(player, opponent)
        if (obstacle == null) blockedSince = 0L else if (blockedSince == 0L) blockedSince = now
        if (obstacle == null || now - blockedSince < if (isStuck) STUCK_MS else BLOCKED_MS) return false
        aimAt(obstacle, now)
        return dig(player, obstacle)
    }

    /** Vrai si un bloc à casser sépare les deux joueurs, même si le bot n'a pas encore pris sa hache. */
    fun canDig(player: EntityPlayer, opponent: EntityPlayer): Boolean =
        obstacle(player, opponent)?.let { !watch.isRefused(Clock.now(), it) } == true

    /** Le milieu du bloc. Pour celui du bas d'un mur, sa face : de près, le bloc du dessus cache le reste. */
    private fun aimPoint(player: EntityPlayer, block: BlockPos): Vec3 {
        val isLow = block.y == floor(player.posY + 0.01).toInt()
        val inside = if (isLow) FACE_DEPTH else 0.5
        return Vec3(
            player.posX.coerceIn(block.x + inside, block.x + 1 - inside), block.y + 0.5,
            player.posZ.coerceIn(block.z + inside, block.z + 1 - inside)
        )
    }

    private fun aimAt(chosen: BlockPos, now: Long) {
        block = chosen
        startedAt = now
        watch.start(now, chosen)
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
        val isWood = isPlanks(block)
        if (!Inventory.select(if (isWood) "hatchet" else "pickaxe")) Inventory.select(if (isWood) "pickaxe" else "hatchet")
        val point = aimPoint(player, block)
        val dx = point.xCoord - player.posX
        val dz = point.zCoord - player.posZ
        val isUnderfoot = block.y < floor(player.posY + 0.01)
        // Un bloc du toit où il se tient : avancer l'en éloignerait
        if (isUnderfoot && hypot(dx, dz) < 1) Movement.stopForward() else Movement.startForward()
        if (isUnderfoot && abs(dx) < SAME_CELL && abs(dz) < SAME_CELL) {
            // La direction n'a plus de sens : la suivre le ferait tourner comme une toupie
            Aim.heldYaw = null
            Aim.heldPitch = STRAIGHT_DOWN
        } else {
            Aim.heldYaw = Vec3(dx, 0.0, dz).yaw
            Aim.heldPitch = -Math.toDegrees(atan2(point.yCoord - player.posY - player.eyeHeight, hypot(dx, dz))).toFloat()
        }
        Mouse.dig()
        return true
    }

    /** Il est sur l'abri de l'adversaire : aucun chemin ne mène en bas, il faut passer par le toit. */
    private fun isAbove(player: EntityPlayer, opponent: EntityPlayer): Boolean =
        player.posY - opponent.posY >= ROOF_HEIGHT && EntityUtils.getDistanceNoY(player, opponent) <= REACH

    /** Le premier bloc qui cache l'adversaire ou qui barre le passage, s'il est à portée de main. */
    private fun obstacle(player: EntityPlayer, opponent: EntityPlayer): BlockPos? {
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        val chest = Vec3(opponent.posX, opponent.posY + 1.2, opponent.posZ)
        val hidden = mc.theWorld.rayTraceBlocks(eyes, chest, false, true, false)?.blockPos ?: lowBlock(player, opponent)
        val block = hidden?.takeIf { isInReach(player, it) && isWorthIt(it) } ?: return null
        return feetBlock(player, opponent, block) ?: block
    }

    /**
     * Le bloc du bas d'un mur, avec l'adversaire juste derrière : par ce trou, [LegStrike] touche ses jambes sans qu'il
     * puisse rendre les coups. Null si ce n'est pas le cas.
     */
    private fun feetBlock(player: EntityPlayer, opponent: EntityPlayer, hidden: BlockPos): BlockPos? {
        val floor = floor(player.posY + 0.01).toInt()
        if (hidden.y != floor + 1 || abs(opponent.posY - player.posY) > SAME_LEVEL) return null
        if (EntityUtils.getDistanceNoY(player, opponent) > THIN_WALL_DISTANCE) return null
        return BlockPos(hidden.x, floor, hidden.z).takeIf { isWorthIt(it) && isInReach(player, it) }
    }

    /** Le bloc que le viseur rencontre en visant [block] : tout contre un mur, c'est souvent son voisin du dessous. */
    private fun firstOnTheWay(player: EntityPlayer, block: BlockPos): BlockPos {
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        return mc.theWorld.rayTraceBlocks(eyes, aimPoint(player, block), false, true, false)?.blockPos ?: block
    }

    /** Avec l'objet en main. Sans fin pour un bloc incassable. */
    private fun ticksToBreak(player: EntityPlayer, block: BlockPos): Float =
        1f / mc.theWorld.getBlockState(block).block.getPlayerRelativeBlockHardness(player, mc.theWorld, block).coerceAtLeast(0f)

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

    private fun isWorthIt(block: BlockPos): Boolean = isSolid(block) && canBreak(mc.theWorld.getBlockState(block).block)

    private fun isInReach(player: EntityPlayer, block: BlockPos): Boolean =
        player.getDistance(block.x + 0.5, block.y + 0.5 - player.eyeHeight, block.z + 0.5) <= REACH

    private companion object {
        const val REACH = 3.5

        /** Assez près pour échanger des coups, et temps à se battre avant de reprendre la hache. */
        const val FIGHT_DISTANCE = 4f
        const val FIGHT_MS = 500L
        const val LOW_REACH = 1.5

        const val SAME_LEVEL = 0.5

        /** Un joueur, un mur d'un bloc, un joueur : pas plus. */
        const val THIN_WALL_DISTANCE = 3.5f

        /** Point visé à l'intérieur d'un bloc du bas, depuis son bord. */
        const val FACE_DEPTH = 0.1

        /** Un joueur debout sous un toit. */
        const val ROOF_HEIGHT = 1.9

        /** Le bloc est sous ses pieds : il n'a qu'à regarder en bas. */
        const val SAME_CELL = 0.45
        const val STRAIGHT_DOWN = 90f

        /** Le temps de voir qu'il ne s'agit pas d'un simple frôlement, puis d'un pilier qu'il contourne en marchant. */
        const val STUCK_MS = 250L
        const val BLOCKED_MS = 1000L

        /** Le mur tombe encore bloc après bloc. */
        const val MAX_DIG_MS = 2500L
    }
}
