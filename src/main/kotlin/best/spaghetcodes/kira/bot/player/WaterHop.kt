package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.block.Block
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.util.BlockPos
import kotlin.math.floor

/**
 * Saute l'eau au lieu d'y marcher. Il s'élance au dernier moment avant le bord, et passe ainsi trois blocs au sec. S'il
 * retombe dedans, il garde la touche enfoncée : il flotte à la surface, où l'eau ne le freine qu'un tick sur deux.
 */
object WaterHop {

    /** À appeler à chaque demi-tick, une fois les touches choisies. */
    fun tick(player: EntityPlayer) {
        // Sans la touche de course, la stratégie avance exprès à petits pas, comme pour poser ses planches
        if (Keys.hasReflex || Mouse.isDigging || player.isUsingItem || !Keys.isHeld(Key.SPRINT)) return
        if (Movement.direction(player) == null) return
        if (isAfloat(player) || isAtEdge(player)) Keys.force(Key.JUMP, true)
    }

    /** Dans l'eau, ou juste à sa surface entre deux poussées. */
    fun isAfloat(player: EntityPlayer): Boolean = player.isInWater || !player.onGround && blockAt(player.posX, player.posY, player.posZ) in WATERS

    private fun isAtEdge(player: EntityPlayer): Boolean {
        if (!player.onGround || !player.isSprinting) return false
        val input = Walk.Input(down(Key.FORWARD) - down(Key.BACK), down(Key.LEFT) - down(Key.RIGHT), false)
        val ground = WorldUtils.groundBelow(player)
        fun isOver(x: Int, z: Int, liquids: Set<Block>) = blockAt(x + 0.5, ground + 0.01, z + 0.5) in liquids
        return isTimeToHop(Walk(player, ground), input, { x, z -> isOver(x, z, WATERS) }, { x, z -> isOver(x, z, LAVAS) })
    }

    private fun down(key: Key): Int = if (Keys.isHeld(key)) 1 else 0

    private fun blockAt(x: Double, y: Double, z: Double): Block = mc.theWorld.getBlockState(BlockPos(x, y, z)).block

    /**
     * Vrai au dernier tick où un saut part encore au sec : plus tôt, il retomberait moins loin ; plus tard, l'eau lui
     * prendrait son élan. Jamais s'il retombe dans la lave.
     */
    internal fun isTimeToHop(walk: Walk, run: Walk.Input, isWater: (Int, Int) -> Boolean, isLava: (Int, Int) -> Boolean): Boolean {
        if (!walk.isOnGround) return false
        val jump = Walk.Input(run.forward, run.left, true)
        val later = walk.copy().apply { step(run) }
        if (!touches(later, isWater) && !touches(later.copy().apply { step(jump) }, isWater)) return false
        val flight = walk.copy().apply { step(jump) }
        repeat(MAX_FLIGHT_TICKS) {
            if (touches(flight, isLava)) return false
            if (flight.isOnGround) return true
            flight.step(run)
        }
        return true
    }

    private fun touches(walk: Walk, isLiquid: (Int, Int) -> Boolean): Boolean {
        if (walk.y - walk.ground >= LIQUID_TOP) return false
        for (x in floor(walk.x - HALF_BODY).toInt()..floor(walk.x + HALF_BODY).toInt()) {
            for (z in floor(walk.z - HALF_BODY).toInt()..floor(walk.z + HALF_BODY).toInt()) if (isLiquid(x, z)) return true
        }
        return false
    }

    private val WATERS by lazy { setOf<Block>(Blocks.water, Blocks.flowing_water) }
    private val LAVAS by lazy { setOf<Block>(Blocks.lava, Blocks.flowing_lava) }

    /** Le jeu ne compte un joueur dans un liquide que si ses pieds y sont enfoncés de 0,4 bloc. */
    private const val LIQUID_TOP = 0.6
    private const val HALF_BODY = 0.3
    private const val MAX_FLIGHT_TICKS = 20
}
