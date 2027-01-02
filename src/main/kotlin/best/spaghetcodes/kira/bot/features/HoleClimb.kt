package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.ScriptScope
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.Extensions.yaw
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.util.BlockPos
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Sort d'un trou du terrain trop profond pour un saut : le bot saute, pose une planche sous ses pieds, et recommence
 * jusqu'à ce que le bord ne soit plus qu'à un bloc.
 *
 * Seulement si tous les côtés sont en vrai terrain : des planches se cassent, la lave et l'eau ont leurs propres gestes.
 */
class HoleClimb {

    private val gesture = Script()
    private var searchedAt = 0L

    /** La stratégie ne doit toucher ni au regard, ni à la main, ni aux déplacements. */
    val isRunning: Boolean
        get() = gesture.isRunning

    /** À appeler quand le bot a les mains libres. Vrai s'il commence à sortir. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float, prepare: () -> Unit): Boolean {
        if (isRunning) return true
        val now = Clock.now()
        if (!player.onGround || now - searchedAt < SEARCH_MS) return false
        searchedAt = now
        // Il l'atteint déjà d'en bas
        if (distance < FIGHT_DISTANCE && player.canEntityBeSeen(opponent)) return false
        if (planks() < 0 || !isTrapped(player, opponent) || exit(player, opponent) == null) return false
        prepare()
        climb(player, opponent)
        return true
    }

    private fun planks(): Int = Inventory.find { Cover.isPlank(it) }

    // --- Le trou

    /** Vrai si tout ce qu'il peut rejoindre à pied tient dans quelques cases, fermées par des murs du terrain. */
    private fun isTrapped(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        val start = BlockPos(player.posX, 0.0, player.posZ)
        val target = BlockPos(opponent.posX, 0.0, opponent.posZ)
        val heights = hashMapOf(start to WorldUtils.groundBelow(player))
        val open = ArrayDeque(listOf(start))
        while (open.isNotEmpty()) {
            val cell = open.removeFirst()
            if (cell == target || heights.size > MAX_CELLS) return false
            val height = heights.getValue(cell)
            for ((dx, dz) in SIDES) {
                val next = cell.add(dx, 0, dz)
                if (next in heights) continue
                val floor = WorldUtils.floorAt(player, next.x, next.z, height, CLIMB, MAX_DROP)
                if (floor != null) {
                    heights[next] = floor
                    open += next
                } else if (!isTerrain(next.x, floor(height + 0.01).toInt() + 1, next.z)) return false
            }
        }
        return true
    }

    private fun isTerrain(x: Int, y: Int, z: Int): Boolean =
        WorldUtils.isFloor(x, y, z) && mc.theWorld.getBlockState(BlockPos(x, y, z)).block !== Blocks.planks

    /** Un côté par où sortir : hauteur du bord au-dessus des pieds, et direction. */
    private class Exit(val rise: Double, val direction: Vec3)

    /** Le bord le plus bas à côté du bot, du côté de l'adversaire à hauteur égale. Null s'il est trop haut, ou sous un plafond. */
    private fun exit(player: EntityPlayer, opponent: EntityPlayer): Exit? {
        val feet = WorldUtils.groundBelow(player)
        val cell = BlockPos(player.posX, feet, player.posZ)
        val towards = Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ)
        return SIDES.mapNotNull { (dx, dz) ->
            val top = WorldUtils.floorAt(player, cell.x + dx, cell.z + dz, feet, MAX_RISE, 0.0) ?: return@mapNotNull null
            val isOpen = WorldUtils.collisions(player, player.entityBoundingBox.addCoord(0.0, top - feet, 0.0)).isEmpty()
            if (isOpen && top > feet) Exit(top - feet, Vec3(dx.toDouble(), 0.0, dz.toDouble())) else null
        }.minWithOrNull(compareBy({ it.rise }, { -it.direction.dotProduct(towards) }))
    }

    // --- En sortir

    private fun climb(player: EntityPlayer, opponent: EntityPlayer) = gesture.run {
        Strafe.stop()
        Movement.stopForward()
        Movement.stopBackward()
        Movement.releaseJump()
        Mouse.stopClicking()
        Aim.projectile = null
        Aim.isHurried = true
        var tries = 0
        var exit = exit(player, opponent)
        while (exit != null && exit.rise > JUMP_HEIGHT && tries++ < MAX_TRIES && planks() >= 0) {
            Aim.heldYaw = exit.direction.yaw
            stack(player)
            exit = exit(player, opponent)
        }
        Aim.heldPitch = null
        if (exit != null && exit.rise <= JUMP_HEIGHT) {
            val top = WorldUtils.groundBelow(player) + exit.rise
            val from = player.positionVector
            Aim.heldYaw = exit.direction.yaw
            waitUntil(MAX_AIM_MS) { abs(MathHelper.wrapAngleTo180_float(player.rotationYaw - exit.direction.yaw)) < YAW_TOLERANCE }
            Movement.startForward()
            Movement.singleJump(JUMP_MS)
            // Arrêté au bord, un pas en arrière pour manger l'y ferait retomber
            val isOut = waitUntil(MAX_JUMP_MS) { player.onGround && player.posY > top - 0.1 }
            if (isOut) waitUntil(MAX_WALK_MS) { hypot(player.posX - from.xCoord, player.posZ - from.zCoord) > AWAY }
        }
        Aim.heldYaw = null
        Aim.isHurried = false
        Inventory.select("sword")
        Movement.startForward()
    }

    /** Saute, et pose une planche là où il avait les pieds. */
    private suspend fun ScriptScope.stack(player: EntityPlayer) {
        Inventory.selectSlot(planks())
        Aim.heldPitch = STRAIGHT_DOWN
        if (!waitUntil(MAX_AIM_MS) { player.onGround && player.rotationPitch > STRAIGHT_DOWN - PITCH_TOLERANCE }) return
        val cell = BlockPos(player.posX, player.posY + 0.01, player.posZ)
        Movement.singleJump(JUMP_MS)
        if (waitUntil(MAX_JUMP_MS) { player.posY > cell.y + 1.0 }) {
            Mouse.rightClick(MAX_CLICK_MS)
            waitUntil(MAX_CLICK_MS) { !mc.theWorld.isAirBlock(cell) || player.onGround }
            Mouse.releaseRight()
        }
        waitUntil(MAX_JUMP_MS) { player.onGround }
    }

    private companion object {
        val SIDES = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

        const val SEARCH_MS = 500L

        /** Un endroit plus grand n'est pas un trou : le bot y a la place de se battre. */
        const val MAX_CELLS = 20
        const val FIGHT_DISTANCE = 3.5f

        /** Ce qu'un saut fait monter, et ce qui se descend sans risque. */
        const val CLIMB = 1.0
        const val MAX_DROP = 3.0
        const val JUMP_HEIGHT = 1.2

        /** Plus haut, c'est le mur de l'arène, et pas le bord d'un trou. */
        const val MAX_RISE = 4.0

        const val STRAIGHT_DOWN = 90f
        const val PITCH_TOLERANCE = 8f
        const val YAW_TOLERANCE = 20f
        const val MAX_TRIES = 8
        const val MAX_AIM_MS = 600
        const val JUMP_MS = 120
        const val MAX_JUMP_MS = 800
        const val MAX_CLICK_MS = 300

        /** Ce qu'il s'éloigne du bord avant de reprendre le combat. */
        const val AWAY = 2.0
        const val MAX_WALK_MS = 600
    }
}
