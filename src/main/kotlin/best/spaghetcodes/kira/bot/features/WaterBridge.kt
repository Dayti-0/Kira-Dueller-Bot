package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.block.Block
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Assèche l'eau que l'adversaire a versée en plein milieu : le bot marche au sec sur des planches posées devant lui, et
 * pose la dernière sur la source. L'eau disparaît, et l'adversaire ne peut plus reprendre son seau.
 *
 * Seulement de loin : le regard baissé, il ne voit rien venir. Celui qui campe derrière ses sources ne vient pas : face à
 * lui, le bot s'y met de plus près, sous les hameçons, et couvre aussi celles d'à côté.
 */
class WaterBridge {

    /** La source à couvrir, ou null. */
    private var source: BlockPos? = null
    private var startedAt = 0L
    private var searchedAt = 0L
    private var retryAt = 0L
    private var clickedAt = 0L
    private var driedAt = 0L
    private var aheadAt = 0L
    private var reach = Reach.FAR

    /** La stratégie ne doit toucher ni au regard, ni à la main, ni aux déplacements. */
    val isRunning: Boolean
        get() = source != null

    /** L'eau met un moment à se retirer : inutile de la contourner. */
    val isDrying: Boolean
        get() = driedAt != 0L && Clock.now() - driedAt < DRYING_MS

    /** Une source à couvrir l'attend plus loin sur son chemin : avancer tout droit jusqu'à l'eau au lieu d'en faire le tour. */
    val isAhead: Boolean
        get() = aheadAt != 0L && Clock.now() - aheadAt < AHEAD_MS

    /**
     * À appeler à chaque passage. Vrai tant que le bot s'en occupe.
     *
     * @param isCamper l'adversaire reste derrière son eau et repousse le bot à la canne
     */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float, canStart: Boolean, isCamper: Boolean = false): Boolean {
        val now = Clock.now()
        reach = if (isCamper) Reach.CAMPER else Reach.FAR
        val source = source ?: start(player, opponent, distance, canStart, now) ?: return false
        if (!isWater(source)) {
            driedAt = now
            stop()
            return false
        }
        if (distance < reach.stop || player.hurtTime > 0 && !isCamper || now - startedAt > MAX_MS || planks(1) < 0) {
            retryAt = now + reach.retryMs
            stop()
            return false
        }
        advance(player, source, now)
        return true
    }

    fun stop() {
        if (source == null) return
        source = null
        Mouse.releaseRight()
        Movement.stopJumping()
        Movement.startForward()
        Movement.startSprinting()
        Aim.isHurried = false
        Aim.heldYaw = null
        Aim.heldPitch = null
        Inventory.select("sword")
    }

    // --- Quelle source

    private fun start(player: EntityPlayer, opponent: EntityPlayer, distance: Float, canStart: Boolean, now: Long): BlockPos? {
        if (!canStart || distance < reach.start || now < retryAt || now - searchedAt < SEARCH_MS || !player.onGround && !player.isInWater) return null
        searchedAt = now
        if (planks(reach.minPlanks) < 0) return null
        val dirX = (opponent.posX - player.posX) / distance
        val dirZ = (opponent.posZ - player.posZ) / distance
        val feet = floor(player.posY + 0.01).toInt()
        val center = BlockPos(player.posX, feet.toDouble(), player.posZ)
        fun asideOf(cell: BlockPos) = abs((cell.x + 0.5 - player.posX) * dirZ - (cell.z + 0.5 - player.posZ) * dirX)
        val found = BlockPos.getAllInBox(center.add(-AHEAD, 0, -AHEAD), center.add(AHEAD, 0, AHEAD)).filter { cell ->
            val dx = cell.x + 0.5 - player.posX
            val dz = cell.z + 0.5 - player.posZ
            val along = dx * dirX + dz * dirZ
            along > 0 && along < distance - reach.margin && asideOf(cell) <= reach.aside && isSource(cell)
        }.minByOrNull { it.distanceSq(center) } ?: return null
        if (asideOf(found) <= STRAIGHT) aheadAt = now
        // Au bord de l'eau, ou déjà dedans : de plus loin, l'adversaire a le temps de la reprendre
        if ((0..EDGE).none { isWater(BlockPos(player.posX + dirX * it, feet.toDouble(), player.posZ + dirZ * it)) }) return null
        source = found
        startedAt = now
        Strafe.stop()
        Mouse.stopClicking()
        Aim.projectile = null
        return found
    }

    private fun planks(count: Int): Int = Inventory.find { Cover.isPlank(it) && it.stackSize >= count }

    // --- Avancer

    private fun advance(player: EntityPlayer, source: BlockPos, now: Long) {
        Inventory.selectSlot(planks(1))
        Aim.isHurried = true
        Movement.stopSprinting()
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        val dx = source.x + 0.5 - player.posX
        val dz = source.z + 0.5 - player.posZ
        val length = hypot(dx, dz).coerceAtLeast(0.01)
        val cell = if (canPlace(player, eyes, source)) source else nextCell(player, eyes, source, dx / length, dz / length)
        val point = floorOf(cell ?: source)
        Aim.heldYaw = Math.toDegrees(atan2(point.zCoord - eyes.zCoord, point.xCoord - eyes.xCoord)).toFloat() - 90f
        Aim.heldPitch = -Math.toDegrees(atan2(point.yCoord - eyes.yCoord, hypot(point.xCoord - eyes.xCoord, point.zCoord - eyes.zCoord))).toFloat()
        // Au bord de sa planche, attendre que la suivante soit posée
        if (cell != null && gapTo(player, cell) < EDGE_GAP) Movement.stopForward() else Movement.startForward()
        val isStep = WorldUtils.isFloor(floor(player.posX + dx / length * STEP_AHEAD).toInt(), floor(player.posY + 0.01).toInt(), floor(player.posZ + dz / length * STEP_AHEAD).toInt())
        if (isStep) Movement.startJumping() else Movement.stopJumping()
        if (now - clickedAt >= CLICK_MS && isAimedAtWater(player, eyes)) {
            clickedAt = now
            Mouse.rightClick(PRESS_MS)
        }
    }

    /** La première case d'eau devant lui, vers la source, où une planche tient. */
    private fun nextCell(player: EntityPlayer, eyes: Vec3, source: BlockPos, dirX: Double, dirZ: Double): BlockPos? =
        (1..PROBES).asSequence()
            .map { BlockPos(player.posX + dirX * it * PROBE, source.y.toDouble(), player.posZ + dirZ * it * PROBE) }
            .firstOrNull { canPlace(player, eyes, it) }

    /** Vrai s'il voit le fond de cette case, et si la planche ne tomberait pas dans ses pieds. */
    private fun canPlace(player: EntityPlayer, eyes: Vec3, cell: BlockPos): Boolean {
        val floor = floorOf(cell)
        val isFree = player.posY >= cell.y + 0.99 || gapTo(player, cell) > BODY
        return isFree && isWater(cell) && WorldUtils.isFloor(cell.x, cell.y - 1, cell.z) && eyes.distanceTo(floor) <= REACH && WorldUtils.isClear(eyes, floor)
    }

    /** Là où il regarde vraiment, une planche tomberait dans l'eau, et pas sur une autre planche. */
    private fun isAimedAtWater(player: EntityPlayer, eyes: Vec3): Boolean {
        val yaw = Math.toRadians(player.rotationYaw.toDouble())
        val pitch = Math.toRadians(player.rotationPitch.toDouble())
        val end = eyes.addVector(-sin(yaw) * cos(pitch) * REACH, -sin(pitch) * REACH, cos(yaw) * cos(pitch) * REACH)
        val hit = mc.theWorld.rayTraceBlocks(eyes, end, false, true, false) ?: return false
        return hit.sideHit == EnumFacing.UP && canPlace(player, eyes, hit.blockPos.offset(EnumFacing.UP))
    }

    /** Distance entre le milieu du bot et le bord de cette case. */
    private fun gapTo(player: EntityPlayer, cell: BlockPos): Double =
        maxOf(abs(cell.x + 0.5 - player.posX), abs(cell.z + 0.5 - player.posZ)) - 0.5

    private fun floorOf(cell: BlockPos) = Vec3(cell.x + 0.5, cell.y + ABOVE_FLOOR, cell.z + 0.5)

    private fun isWater(cell: BlockPos): Boolean = mc.theWorld.getBlockState(cell).block in WATERS

    private fun isSource(cell: BlockPos): Boolean = mc.theWorld.getBlockState(cell).let { it.block in WATERS && it.block.getMetaFromState(it) == 0 }

    /**
     * Quand s'y mettre, selon l'adversaire.
     *
     * @property start distance à laquelle commencer
     * @property stop distance à laquelle arrêter
     * @property margin distance entre l'adversaire et la source la plus proche de lui que le bot va couvrir
     * @property aside écart entre la source et la ligne droite
     */
    private enum class Reach(val start: Float, val stop: Float, val margin: Float, val aside: Double, val minPlanks: Int, val retryMs: Long) {
        /** Assez loin pour finir avant qu'il puisse frapper. Une source plus à l'écart se contourne vite. */
        FAR(start = 9f, stop = 5f, margin = 5f, aside = 2.5, minPlanks = 12, retryMs = 5000L),
        CAMPER(start = 5f, stop = 3.5f, margin = 1f, aside = 6.0, minPlanks = 4, retryMs = 500L)
    }

    private companion object {
        val WATERS by lazy { setOf<Block>(Blocks.water, Blocks.flowing_water) }

        /** Jusqu'où il cherche une source devant lui. */
        const val AHEAD = 16
        const val EDGE = 2

        /** Écart au-delà duquel il n'avance pas exprès vers la source : il s'enliserait à côté sans pouvoir la couvrir. */
        const val STRAIGHT = 1.5

        const val SEARCH_MS = 200L

        /** Un saut entier peut passer entre deux recherches. */
        const val AHEAD_MS = 1000L
        const val MAX_MS = 4000L
        const val DRYING_MS = 2500L

        const val REACH = 4.4
        const val PROBE = 0.25
        const val PROBES = 14
        const val STEP_AHEAD = 0.7
        const val EDGE_GAP = 0.15
        const val BODY = 0.32
        const val ABOVE_FLOOR = 0.02

        const val CLICK_MS = 150L
        const val PRESS_MS = 60
    }
}
