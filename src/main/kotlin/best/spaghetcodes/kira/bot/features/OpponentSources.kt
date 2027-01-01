package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.block.Block
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import kotlin.math.abs

/**
 * Retient l'eau et la lave que l'adversaire a versées et laissées au sol. Une planche posée sur la source la fait
 * disparaître : il ne peut plus la reprendre, et son seau est perdu.
 */
class OpponentSources {

    private val poured = HashSet<BlockPos>()
    private var emptiedAt = 0L
    private var searchedAt = 0L

    /**
     * À appeler à chaque passage. Une source qui apparaît près de lui pendant qu'il tient un seau vide est la sienne : le
     * terrain peut avoir les siennes, qui ne sont pas à couvrir.
     *
     * @param isMine vrai pour ce que le bot a versé lui-même
     */
    fun update(opponent: EntityPlayer, isMine: (BlockPos) -> Boolean) {
        val now = Clock.now()
        poured.removeAll { !isSource(it, LAVAS) && !isSource(it, WATERS) }
        if (opponent.heldItem?.item === Items.bucket) emptiedAt = now
        if (emptiedAt == 0L || now - emptiedAt > JUST_POURED_MS || now - searchedAt < SEARCH_MS) return
        searchedAt = now
        val feet = BlockPos(opponent.posX, opponent.posY + 0.01, opponent.posZ)
        BlockPos.getAllInBox(feet.add(-HIS_REACH, -2, -HIS_REACH), feet.add(HIS_REACH, 2, HIS_REACH)).filterTo(poured) { isSource(it, FRESH) && !isMine(it) }
    }

    /**
     * La source à couvrir tout de suite, ou null s'il n'y en a pas à portée.
     *
     * @param keepsWater vrai si le bot n'a plus d'eau : il vaut mieux lui laisser celle-là
     */
    fun inReach(player: EntityPlayer, opponent: EntityPlayer, keepsWater: Boolean): BlockPos? {
        if (poured.isEmpty() || Inventory.find { Cover.isPlank(it) } < 0) return null
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        return poured.filter { cell ->
            val floor = floorOf(cell)
            !(keepsWater && isSource(cell, WATERS)) && WorldUtils.isFloor(cell.x, cell.y - 1, cell.z) && eyes.distanceTo(floor) <= REACH &&
                isFree(player, cell) && isFree(opponent, cell) && WorldUtils.isClear(eyes, floor)
        }.minByOrNull { player.getDistanceSq(it) }
    }

    /** Une planche ne se pose pas dans un joueur. */
    private fun isFree(player: EntityPlayer, cell: BlockPos): Boolean =
        player.posY >= cell.y + 0.99 || maxOf(abs(cell.x + 0.5 - player.posX), abs(cell.z + 0.5 - player.posZ)) > BODY_ROOM

    companion object {
        private val LAVAS by lazy { setOf<Block>(Blocks.lava, Blocks.flowing_lava) }
        private val WATERS by lazy { setOf<Block>(Blocks.water, Blocks.flowing_water) }

        /** Un seau verse un liquide qui coule. Ce n'est qu'une fois étalé qu'il ressemble à celui du terrain. */
        private val FRESH by lazy { setOf<Block>(Blocks.flowing_lava, Blocks.flowing_water) }

        /** Le point à viser : le seul bloc qu'un clic touche est celui d'en dessous. */
        fun floorOf(cell: BlockPos) = Vec3(cell.x + 0.5, cell.y + 0.02, cell.z + 0.5)

        private fun isSource(cell: BlockPos, liquid: Set<Block>): Boolean =
            mc.theWorld.getBlockState(cell).let { it.block in liquid && it.block.getMetaFromState(it) == 0 }

        /** Jusqu'où il a pu verser, et le temps que la source mette à s'afficher. */
        private const val HIS_REACH = 5
        private const val JUST_POURED_MS = 300L
        private const val SEARCH_MS = 50L

        private const val REACH = 4.4

        /** La moitié d'un bloc et la moitié du corps, avec une petite marge. */
        private const val BODY_ROOM = 0.85
    }
}
