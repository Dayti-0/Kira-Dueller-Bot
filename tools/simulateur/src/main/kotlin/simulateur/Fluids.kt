package simulateur

import net.minecraft.block.Block
import net.minecraft.block.material.Material
import net.minecraft.init.Blocks
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing
import net.minecraft.util.Vec3
import net.minecraft.world.World
import java.util.PriorityQueue
import kotlin.math.floor

private val SIDES = listOf(EnumFacing.NORTH, EnumFacing.SOUTH, EnumFacing.WEST, EnumFacing.EAST)
private val AROUND = SIDES + EnumFacing.UP + EnumFacing.DOWN

/**
 * L'eau et la lave du serveur, recopiées du jeu : elles s'étalent par paliers, l'eau de sept blocs et la lave de trois,
 * sèchent quand leur source disparaît, et se changent en pierre ou en obsidienne quand elles se touchent.
 */
class Fluids(private val world: World) {
    private class Due(val at: Int, val order: Int, val cell: BlockPos, val block: Block)

    private val queue = PriorityQueue<Due>(compareBy<Due> { it.at }.thenBy { it.order })
    private val waiting = HashSet<Pair<BlockPos, Block>>()
    private var ticks = 0
    private var order = 0

    /** Cases changées depuis le dernier envoi aux joueurs. */
    val changed = LinkedHashSet<BlockPos>()

    fun tick() {
        ticks++
        while (queue.isNotEmpty() && queue.peek().at <= ticks) {
            val due = queue.poll()
            waiting -= due.cell to due.block
            if (blockAt(due.cell) === due.block) spread(due.cell, due.block)
        }
    }

    /** Change un bloc et prévient ses voisins, comme le fait le jeu. */
    fun set(cell: BlockPos, block: Block, level: Int = 0) {
        put(cell, block, level)
        for (side in AROUND) wake(cell.offset(side))
    }

    private fun put(cell: BlockPos, block: Block, level: Int) {
        val isNew = blockAt(cell) !== block
        world.setBlock(cell.x, cell.y, cell.z, block, level)
        changed += cell
        if (isNew && block.material.isLiquid && !mixes(cell) && isFlowing(block)) schedule(cell, block, pace(block))
    }

    private fun wake(cell: BlockPos) {
        val block = blockAt(cell)
        if (!block.material.isLiquid || mixes(cell) || isFlowing(block)) return
        put(cell, flowing(block.material), levelAt(cell))
    }

    private fun schedule(cell: BlockPos, block: Block, delay: Int) {
        if (waiting.add(cell to block)) queue += Due(ticks + delay, order++, cell, block)
    }

    private fun spread(cell: BlockPos, block: Block) {
        val material = block.material
        val step = if (material === Material.lava) 2 else 1
        var level = levelAt(cell)
        if (level > 0) {
            val wanted = levelFrom(cell, material, step)
            if (wanted == level) put(cell, still(material), level) else {
                // Trois fois sur quatre, la lave met bien plus longtemps à redescendre
                val isDrying = material === Material.lava && level < 8 && wanted in level + 1..7 && Chance.nextInt(4) != 0
                level = wanted
                if (wanted < 0) set(cell, Blocks.air) else {
                    put(cell, block, wanted)
                    schedule(cell, block, pace(block) * if (isDrying) 4 else 1)
                    for (side in AROUND) wake(cell.offset(side))
                }
            }
        } else put(cell, still(material), 0)

        val below = cell.down()
        if (canFlowInto(below, material)) {
            if (material === Material.lava && blockAt(below).material === Material.water) return set(below, Blocks.stone)
            set(below, flowing(material), if (level >= 8) level else level + 8)
        } else if (level >= 0 && (level == 0 || isSolid(below))) {
            val next = if (level >= 8) 1 else level + step
            if (next < 8) for (side in ways(cell, material)) cell.offset(side).let { if (canFlowInto(it, material)) set(it, flowing(material), next) }
        }
    }

    /** La hauteur que lui donnent ses voisins, ou -1 s'il doit sécher. Deux sources d'eau côte à côte en font une troisième. */
    private fun levelFrom(cell: BlockPos, material: Material, step: Int): Int {
        val around = SIDES.map { cell.offset(it) }.filter { blockAt(it).material === material }.map { levelAt(it).let { level -> if (level >= 8) 0 else level } }
        val sources = SIDES.count { side -> cell.offset(side).let { blockAt(it).material === material && levelAt(it) == 0 } }
        var level = (around.minOrNull() ?: return above(cell, material) ?: -1) + step
        if (level >= 8) level = -1
        above(cell, material)?.let { level = it }
        if (sources >= 2 && material === Material.water && (isSolid(cell.down()) || blockAt(cell.down()).material === material && levelAt(cell.down()) == 0)) level = 0
        return level
    }

    private fun above(cell: BlockPos, material: Material): Int? =
        cell.up().takeIf { blockAt(it).material === material }?.let { levelAt(it).let { level -> if (level >= 8) level else level + 8 } }

    /** Les côtés par où il coule : vers le trou le plus proche à moins de quatre blocs, sinon tous. */
    private fun ways(cell: BlockPos, material: Material): List<EnumFacing> {
        val costs = SIDES.mapNotNull { side ->
            val next = cell.offset(side)
            if (isSolid(next) || blockAt(next).material === material && levelAt(next) == 0) null
            else side to if (isSolid(next.down())) toHole(next, 1, side.opposite, material) else 0
        }
        val least = costs.minOfOrNull { it.second } ?: return emptyList()
        return costs.filter { it.second == least }.map { it.first }
    }

    private fun toHole(cell: BlockPos, distance: Int, from: EnumFacing, material: Material): Int {
        var least = NONE
        for (side in SIDES) {
            if (side == from) continue
            val next = cell.offset(side)
            if (isSolid(next) || blockAt(next).material === material && levelAt(next) == 0) continue
            if (!isSolid(next.down())) return distance
            if (distance < 4) least = minOf(least, toHole(next, distance + 1, side.opposite, material))
        }
        return least
    }

    /** La lave qui touche l'eau : de l'obsidienne à la source, de la pierre juste autour. */
    private fun mixes(cell: BlockPos): Boolean {
        if (blockAt(cell).material !== Material.lava) return false
        if ((SIDES + EnumFacing.UP).none { blockAt(cell.offset(it)).material === Material.water }) return false
        val level = levelAt(cell)
        if (level > 4) return false
        set(cell, if (level == 0) Blocks.obsidian else Blocks.cobblestone)
        return true
    }

    private fun canFlowInto(cell: BlockPos, material: Material): Boolean =
        blockAt(cell).material.let { it !== material && it !== Material.lava && !it.isSolid }

    private fun blockAt(cell: BlockPos): Block = world.blockAt(cell.x, cell.y, cell.z)
    private fun levelAt(cell: BlockPos): Int = world.levelAt(cell.x, cell.y, cell.z)
    private fun isSolid(cell: BlockPos): Boolean = blockAt(cell).material.isSolid
    private fun isFlowing(block: Block) = block === Blocks.flowing_water || block === Blocks.flowing_lava
    private fun flowing(material: Material): Block = if (material === Material.lava) Blocks.flowing_lava else Blocks.flowing_water
    private fun still(material: Material): Block = if (material === Material.lava) Blocks.lava else Blocks.water
    private fun pace(block: Block): Int = if (block.material === Material.lava) LAVA_TICKS else WATER_TICKS

    companion object {
        private const val WATER_TICKS = 5
        private const val LAVA_TICKS = 30
        private const val NONE = 1000
        private const val PUSH = 0.014

        /** Vrai si ce corps est dans l'eau. */
        fun isInWater(world: World, body: AxisAlignedBB): Boolean = world.isMaterialInBB(body.expand(-0.001, -0.401, -0.001), Material.water)

        fun isInLava(world: World, body: AxisAlignedBB): Boolean = world.isMaterialInBB(body.expand(-0.1, -0.4, -0.1), Material.lava)

        /** Ce que le courant ajoute à la vitesse d'un corps, ou null s'il n'est pas dans l'eau. */
        fun current(world: World, body: AxisAlignedBB): Vec3? {
            val box = body.expand(-0.001, -0.401, -0.001)
            if (!world.isMaterialInBB(box, Material.water)) return null
            var x = 0.0; var y = 0.0; var z = 0.0
            for (i in floor(box.minX).toInt()..floor(box.maxX).toInt()) for (j in floor(box.minY).toInt()..floor(box.maxY).toInt())
                for (k in floor(box.minZ).toInt()..floor(box.maxZ).toInt()) if (world.blockAt(i, j, k).material === Material.water) {
                    val flow = flowAt(world, i, j, k)
                    x += flow.xCoord; y += flow.yCoord; z += flow.zCoord
                }
            val length = Math.sqrt(x * x + y * y + z * z)
            return if (length < 1e-4) Vec3(0.0, 0.0, 0.0) else Vec3(x / length * PUSH, y / length * PUSH, z / length * PUSH)
        }

        private fun depth(world: World, x: Int, y: Int, z: Int): Int =
            if (world.blockAt(x, y, z).material !== Material.water) -1 else world.levelAt(x, y, z).let { if (it >= 8) 0 else it }

        private fun flowAt(world: World, x: Int, y: Int, z: Int): Vec3 {
            val here = depth(world, x, y, z)
            var dx = 0.0; var dz = 0.0
            for (side in SIDES) {
                val i = x + side.frontOffsetX
                val k = z + side.frontOffsetZ
                var there = depth(world, i, y, k)
                val fall = if (there >= 0) there - here else {
                    if (world.blockAt(i, y, k).material.isSolid) continue
                    there = depth(world, i, y - 1, k)
                    if (there < 0) continue
                    there - (here - 8)
                }
                dx += side.frontOffsetX * fall
                dz += side.frontOffsetZ * fall
            }
            val length = Math.hypot(dx, dz)
            return if (length < 1e-4) Vec3(0.0, 0.0, 0.0) else Vec3(dx / length, 0.0, dz / length)
        }
    }
}
