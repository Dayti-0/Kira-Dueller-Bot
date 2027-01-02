package simulateur

import net.minecraft.block.Block
import net.minecraft.block.material.Material
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import net.minecraft.world.World

/** Ce que fait un seau : la case qui change, ce qu'elle devient, et le seau qui reste dans la main. */
class Pour private constructor(val cell: BlockPos, val block: Block, val item: Item) {

    companion object {
        private const val REACH = 5.0

        /** Un seau plein verse contre le premier bloc venu, à travers tout liquide ; un vide prend la première source. */
        fun find(world: World, eyes: Vec3, look: Vec3, item: Item): Pour? {
            val end = eyes.addVector(look.xCoord * REACH, look.yCoord * REACH, look.zCoord * REACH)
            val isEmpty = item === Items.bucket
            val hit = world.rayTraceBlocks(eyes, end, isEmpty, false, false) ?: return null
            if (isEmpty) return when (world.getBlockState(hit.blockPos).block.material) {
                Material.water -> Pour(hit.blockPos, Blocks.air, Items.water_bucket)
                Material.lava -> Pour(hit.blockPos, Blocks.air, Items.lava_bucket)
                else -> null
            }
            val cell = hit.blockPos.offset(hit.sideHit)
            if (world.getBlockState(cell).block.material.isSolid) return null
            return Pour(cell, if (item === Items.lava_bucket) Blocks.flowing_lava else Blocks.flowing_water, Items.bucket)
        }
    }
}
