package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.Vec3
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Frappe les jambes de l'adversaire par un trou au ras du sol, sous un bloc qui le cache.
 *
 * À un pas du mur, le bot les atteint par en dessous. L'adversaire, serré dans son abri, ne peut pas baisser assez les
 * yeux pour lui rendre ses coups.
 */
class LegStrike {

    /** Il frappe par le trou : la stratégie ne doit toucher ni au regard ni aux déplacements. */
    var isActive = false
        private set

    /** La dernière fois que ses jambes étaient à portée. */
    private var reachedAt = 0L
    private var pausedUntil = 0L

    /** À appeler à chaque passage. Vrai si le bot s'en occupe. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        val distance = EntityUtils.getDistanceNoY(player, opponent)
        if (Clock.now() < pausedUntil || distance > MAX_DISTANCE || player.canEntityBeSeen(opponent) || !isOpenBelow(player, opponent)) {
            stop()
            return false
        }
        val now = Clock.now()
        if (!isActive) reachedAt = now
        isActive = true
        Strafe.stop()
        Movement.stopJumping()
        val pitch = pitchToLegs(player, opponent)
        if (pitch != null) reachedAt = now
        if (now - reachedAt > PATIENCE_MS) {
            // Il ne trouve pas sa place : ouvrir aussi le bloc du dessus
            pausedUntil = now + PAUSE_MS
            stop()
            return false
        }
        // Collé au mur, le bloc du dessus cache les jambes ; de trop loin, l'épée n'y arrive pas
        when {
            pitch == null && distance < BEST_DISTANCE -> { Movement.stopForward(); Movement.startBackward() }
            pitch == null -> { Movement.stopBackward(); Movement.startForward() }
            else -> { Movement.stopForward(); Movement.stopBackward() }
        }
        Aim.heldYaw = null
        Aim.heldPitch = pitch
        if (!Inventory.isHolding("sword")) Inventory.select("sword")
        return true
    }

    /** Le sol de sa case vu par le trou, où verser la lave, ou null s'il n'est pas en vue. */
    fun floorBehind(player: EntityPlayer, opponent: EntityPlayer): Vec3? {
        if (!isActive) return null
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        val x = floor(opponent.posX)
        val z = floor(opponent.posZ)
        // Le bord le plus proche de sa case : c'est lui que le bloc du dessus cache le moins
        val spot = Vec3(player.posX.coerceIn(x + CELL_EDGE, x + 1 - CELL_EDGE), opponent.posY + ABOVE_FLOOR, player.posZ.coerceIn(z + CELL_EDGE, z + 1 - CELL_EDGE))
        return spot.takeIf { isClear(eyes, it) }
    }

    fun stop() {
        if (!isActive) return
        isActive = false
        Aim.heldPitch = null
        Movement.stopBackward()
        Movement.startForward()
    }

    /** Au ras du sol, rien entre les deux joueurs. */
    private fun isOpenBelow(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        val y = floor(player.posY + 0.01) + LOW
        return isClear(Vec3(player.posX, y, player.posZ), Vec3(opponent.posX, y, opponent.posZ))
    }

    /** Hauteur du regard qui mène à ses jambes, le plus haut possible, ou null si rien n'en est à portée. */
    private fun pitchToLegs(player: EntityPlayer, opponent: EntityPlayer): Float? {
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        val body = opponent.entityBoundingBox.contract(EDGE, 0.0, EDGE)
        val x = player.posX.coerceIn(body.minX, body.maxX)
        val z = player.posZ.coerceIn(body.minZ, body.maxZ)
        return HEIGHTS.map { Vec3(x, opponent.posY + it, z) }.firstOrNull { eyes.distanceTo(it) <= REACH && isClear(eyes, it) }?.let {
            -Math.toDegrees(atan2(it.yCoord - eyes.yCoord, hypot(it.xCoord - eyes.xCoord, it.zCoord - eyes.zCoord))).toFloat()
        }
    }

    private fun isClear(from: Vec3, to: Vec3): Boolean = mc.theWorld.rayTraceBlocks(from, to, false, true, false) == null

    private companion object {
        /** De plus loin, l'épée n'atteint pas le sol de l'autre côté du mur. */
        const val MAX_DISTANCE = 3.6f

        /** Entre les deux joueurs, avec un mur d'un bloc : ni collé au mur, ni trop loin. */
        const val BEST_DISTANCE = 2.7f
        const val REACH = 2.95

        /** Le temps de faire un pas en arrière. */
        const val PATIENCE_MS = 1200L
        const val PAUSE_MS = 3000L
        const val EDGE = 0.1

        const val LOW = 0.3

        /** Marge avec les bords de sa case, et hauteur du point visé, pour verser dedans et pas à côté. */
        const val CELL_EDGE = 0.2
        const val ABOVE_FLOOR = 0.02

        /** Hauteurs à essayer, en blocs au-dessus de ses pieds. */
        val HEIGHTS = listOf(0.9, 0.75, 0.6, 0.45, 0.3, 0.15)
    }
}
