package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing
import net.minecraft.util.Vec3
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Le coin de deux murs où l'adversaire s'est mis. Deux planches à hauteur de tête ferment les côtés ouverts, et une
 * lave changée en obsidienne dans la case de sa tête l'étouffe sans qu'il puisse rien casser.
 *
 * @param feet la case de ses pieds
 */
class Corner private constructor(private val feet: BlockPos, private val walls: List<EnumFacing>, private val open: List<EnumFacing>) {

    private val head: BlockPos = feet.up()

    /** Il y est encore. */
    fun holds(opponent: EntityPlayer): Boolean = cellOf(opponent) == feet

    /** Les côtés encore ouverts, à hauteur de tête. */
    val gaps: List<BlockPos>
        get() = open.map(head::offset).filter { !isSolid(it) }

    /** Où cliquer depuis [eyes] pour poser une planche dans ce côté. Le clic ne doit pas tomber sur l'adversaire. */
    fun gapSpot(gap: BlockPos, eyes: Vec3, opponent: EntityPlayer): Vec3? {
        val body = opponent.entityBoundingBox.expand(BODY_EDGE, BODY_EDGE, BODY_EDGE)
        return faces(gap, 0.5).firstOrNull { WorldUtils.isClear(eyes, it) && body.calculateIntercept(eyes, it) == null }
    }

    /** Où cliquer pour verser la lave sur sa tête : un seau vise les murs à travers lui. */
    fun headSpot(eyes: Vec3): Vec3? = faces(head, 0.5).firstOrNull { WorldUtils.isClear(eyes, it) }

    /** Où cliquer, au-dessus de sa tête, pour que l'eau coule sur la lave. */
    fun aboveSpot(eyes: Vec3): Vec3? = faces(head.up(), HIGH).firstOrNull { WorldUtils.isClear(eyes, it) }

    /** Une planche ferme le dessus. */
    val isCapped: Boolean
        get() = isSolid(head.up())

    /** Des points sur les murs qui touchent cette case, à cette hauteur : le milieu d'abord, puis les bords. */
    private fun faces(cell: BlockPos, height: Double): List<Vec3> = ACROSS.flatMap { across ->
        walls.filter { isSolid(cell.offset(it)) }.map { side ->
            val x = if (side.frontOffsetX != 0) side.frontOffsetX * HALF else across
            val z = if (side.frontOffsetZ != 0) side.frontOffsetZ * HALF else across
            Vec3(cell.x + 0.5 + x, cell.y + height, cell.z + 0.5 + z)
        }
    }

    companion object {
        private val SIDES = listOf(EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.WEST, EnumFacing.EAST)
        private const val HALF = 0.49

        /** Décalages le long d'un mur, depuis le milieu de la case. */
        private val ACROSS = listOf(0.0, 0.3, -0.3, 0.42, -0.42)

        /** Assez haut pour passer au-dessus des planches. */
        private const val HIGH = 0.85
        private const val BODY_EDGE = 0.15

        /** Il court : le temps du geste, il serait déjà loin. */
        private const val SETTLED_SPEED = 0.1

        /** Le coin où se trouve l'adversaire, si tout peut s'y poser, ou null. */
        fun around(opponent: EntityPlayer): Corner? {
            val speed = opponent.getVelocity()
            if (!opponent.onGround || hypot(speed.xCoord, speed.zCoord) > SETTLED_SPEED) return null
            val feet = cellOf(opponent)
            val (walls, open) = SIDES.partition { isSolid(feet.offset(it)) && isSolid(feet.up().offset(it)) }
            val isCorner = walls.size == 3 || walls.size == 2 && walls[0].axis != walls[1].axis
            if (!isCorner || !mc.theWorld.isAirBlock(feet.up(2))) return null
            val corner = Corner(feet, walls, open)
            val canClose = open.map(corner.head::offset).all { gap -> mc.theWorld.isAirBlock(gap) && walls.any { isSolid(gap.offset(it)) } }
            return corner.takeIf { canClose && walls.any { side -> isSolid(corner.head.up().offset(side)) } }
        }

        /** Il a déjà la tête dans l'obsidienne. */
        fun isTrapped(opponent: EntityPlayer): Boolean = isObsidian(cellOf(opponent).up())

        private fun isObsidian(cell: BlockPos) = mc.theWorld.getBlockState(cell).block === Blocks.obsidian

        private fun cellOf(player: EntityPlayer) = BlockPos(floor(player.posX), floor(player.posY + 0.01), floor(player.posZ))

        private fun isSolid(cell: BlockPos): Boolean = mc.theWorld.getBlockState(cell).block.isFullBlock
    }
}
