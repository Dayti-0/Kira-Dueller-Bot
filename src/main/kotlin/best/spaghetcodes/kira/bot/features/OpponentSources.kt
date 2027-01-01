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
import net.minecraft.util.EnumFacing
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Retient l'eau et la lave que l'adversaire a versées et laissées au sol. Une planche posée sur la source la fait
 * disparaître : il ne peut plus la reprendre, et son seau est perdu.
 */
class OpponentSources {

    /** Chaque source, et l'heure où elle est apparue. */
    private val poured = HashMap<BlockPos, Long>()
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
        poured.keys.removeAll { !isSource(it, LAVAS) && !isSource(it, WATERS) }
        if (opponent.heldItem?.item === Items.bucket) emptiedAt = now
        if (emptiedAt == 0L || now - emptiedAt > JUST_POURED_MS || now - searchedAt < SEARCH_MS) return
        searchedAt = now
        val feet = BlockPos(opponent.posX, opponent.posY + 0.01, opponent.posZ)
        BlockPos.getAllInBox(feet.add(-HIS_REACH, -2, -HIS_REACH), feet.add(HIS_REACH, 2, HIS_REACH))
            .filter { isSource(it, FRESH) && !isMine(it) }
            .forEach { poured.putIfAbsent(it, now) }
    }

    /**
     * La source à couvrir, ou null. À portée, tout de suite. Une lave laissée là depuis un moment vaut quelques pas : il
     * en fait le tour d'un peu trop loin pour l'atteindre, et couverte, elle ne lui barre plus le chemin.
     *
     * @param keepsWater vrai si le bot n'a plus d'eau : il vaut mieux lui laisser celle-là
     */
    fun toCover(player: EntityPlayer, opponent: EntityPlayer, distance: Float, keepsWater: Boolean): BlockPos? {
        if (poured.isEmpty() || Inventory.find { Cover.isPlank(it) } < 0) return null
        val now = Clock.now()
        return poured.filter { (cell, since) ->
            val isWorthSteps = distance >= STEPS_DISTANCE && now - since >= LEFT_MS && isSource(cell, LAVAS) && isAhead(player, opponent, cell)
            !(keepsWater && isSource(cell, WATERS)) && WorldUtils.isFloor(cell.x, cell.y - 1, cell.z) && isFree(player, cell) && isFree(opponent, cell) &&
                (isInReach(player, cell) || isWorthSteps) && WorldUtils.isClear(eyesOf(player), floorOf(player, cell))
        }.keys.minByOrNull { player.getDistanceSq(it) }
    }

    private fun isAhead(player: EntityPlayer, opponent: EntityPlayer, cell: BlockPos): Boolean {
        val dx = cell.x + 0.5 - player.posX
        val dz = cell.z + 0.5 - player.posZ
        return hypot(dx, dz) <= STEPS_REACH && dx * (opponent.posX - player.posX) + dz * (opponent.posZ - player.posZ) > 0
    }

    /** Une planche ne se pose pas dans un joueur. */
    private fun isFree(player: EntityPlayer, cell: BlockPos): Boolean =
        player.posY >= cell.y + 0.99 || maxOf(abs(cell.x + 0.5 - player.posX), abs(cell.z + 0.5 - player.posZ)) > BODY_ROOM

    companion object {
        private val LAVAS by lazy { setOf<Block>(Blocks.lava, Blocks.flowing_lava) }
        private val WATERS by lazy { setOf<Block>(Blocks.water, Blocks.flowing_water) }

        /** Un seau verse un liquide qui coule. Ce n'est qu'une fois étalé qu'il ressemble à celui du terrain. */
        private val FRESH by lazy { setOf<Block>(Blocks.flowing_lava, Blocks.flowing_water) }

        /** Le point à viser, du côté du joueur : un clic traverse le liquide et touche le bloc d'en dessous. */
        fun floorOf(player: EntityPlayer, cell: BlockPos) = Vec3(
            player.posX.coerceIn(cell.x + INSET, cell.x + 1 - INSET), cell.y + 0.02, player.posZ.coerceIn(cell.z + INSET, cell.z + 1 - INSET)
        )

        fun isInReach(player: EntityPlayer, cell: BlockPos): Boolean = eyesOf(player).distanceTo(floorOf(player, cell)) <= REACH

        /** Vrai si un clic poserait le bloc tenu dans cette case, et pas dans celle d'à côté : de loin, quelques degrés suffisent. */
        fun isAimedAt(player: EntityPlayer, cell: BlockPos): Boolean {
            val yaw = Math.toRadians(player.rotationYaw.toDouble())
            val pitch = Math.toRadians(player.rotationPitch.toDouble())
            val eyes = eyesOf(player)
            val end = eyes.addVector(-sin(yaw) * cos(pitch) * CLICK_REACH, -sin(pitch) * CLICK_REACH, cos(yaw) * cos(pitch) * CLICK_REACH)
            val hit = mc.theWorld.rayTraceBlocks(eyes, end, false, true, false) ?: return false
            return hit.sideHit == EnumFacing.UP && hit.blockPos.up() == cell
        }

        fun isStillThere(cell: BlockPos): Boolean = isSource(cell, LAVAS) || isSource(cell, WATERS)

        private fun eyesOf(player: EntityPlayer) = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)

        private fun isSource(cell: BlockPos, liquid: Set<Block>): Boolean =
            mc.theWorld.getBlockState(cell).let { it.block in liquid && it.block.getMetaFromState(it) == 0 }

        /** Jusqu'où il a pu verser, et le temps que la source mette à s'afficher. */
        private const val HIS_REACH = 5
        private const val JUST_POURED_MS = 300L
        private const val SEARCH_MS = 50L

        private const val REACH = 4.4
        private const val CLICK_REACH = 4.5

        /** Un clic tout au bord du bloc tomberait parfois sur celui d'à côté. */
        private const val INSET = 0.3

        /** Dans les duels enregistrés, les deux tiers des seaux repris le sont dans la seconde : d'ici là, ces pas seraient pour rien. */
        private const val LEFT_MS = 1000L

        /** D'où il fait quelques pas vers la source, et la distance de l'adversaire qui lui en laisse le temps. */
        private const val STEPS_REACH = 7.0
        private const val STEPS_DISTANCE = 7.5f

        /** La moitié d'un bloc et la moitié du corps, avec une petite marge. */
        private const val BODY_ROOM = 0.85
    }
}
