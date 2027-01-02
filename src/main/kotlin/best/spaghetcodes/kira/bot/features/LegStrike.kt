package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.HitPoint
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
        val aim = aimAtLegs(eyesOf(player), opponent)
        if (aim != null) reachedAt = now
        if (now - reachedAt > PATIENCE_MS) {
            // Il ne trouve pas sa place : ouvrir aussi le bloc du dessus
            pausedUntil = now + PAUSE_MS
            stop()
            return false
        }
        // La bonne place ne fait que deux dixièmes de bloc : juger de là où l'élan le mène, sinon il la traverse sans fin
        val eyes = eyesOf(player).addVector(player.motionX * SLIDE, 0.0, player.motionZ * SLIDE)
        when {
            aimAtLegs(eyes, opponent) != null -> { Movement.stopForward(); Movement.stopBackward() }
            // De trop loin, l'épée n'y arrive pas ; collé au mur, le bloc du dessus cache les jambes
            eyes.distanceTo(lowest(eyes, opponent)) > REACH || !isAccepted(eyes, opponent) -> { Movement.stopBackward(); Movement.startForward() }
            else -> { Movement.stopForward(); Movement.startBackward() }
        }
        Aim.heldYaw = aim?.yaw
        Aim.heldPitch = aim?.pitch
        if (!Inventory.isHolding("sword")) Inventory.select("sword")
        return true
    }

    /** Le sol de sa case vu par le trou, où verser la lave, ou null s'il n'est pas en vue. */
    fun floorBehind(player: EntityPlayer, opponent: EntityPlayer): Vec3? {
        if (!isActive) return null
        val eyes = eyesOf(player)
        val x = floor(opponent.posX)
        val z = floor(opponent.posZ)
        // Le bord le plus proche de sa case : c'est lui que le bloc du dessus cache le moins
        val spot = Vec3(player.posX.coerceIn(x + CELL_EDGE, x + 1 - CELL_EDGE), opponent.posY + ABOVE_FLOOR, player.posZ.coerceIn(z + CELL_EDGE, z + 1 - CELL_EDGE))
        return spot.takeIf { isClear(eyes, it) }
    }

    fun stop() {
        if (!isActive) return
        isActive = false
        Aim.heldYaw = null
        Aim.heldPitch = null
        Movement.stopBackward()
        Movement.startForward()
    }

    /** Au ras du sol, rien entre les deux joueurs. */
    private fun isOpenBelow(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        val y = floor(player.posY + 0.01) + LOW
        return isClear(Vec3(player.posX, y, player.posZ), Vec3(opponent.posX, y, opponent.posZ))
    }

    /**
     * Le regard qui, depuis [eyes], mène à ses jambes, ou null si rien n'en est à portée. Le milieu de son corps d'abord,
     * le plus haut possible, puis son bord.
     *
     * Le cap compte autant que la hauteur : de biais, un regard vers le milieu peut buter sur la planche d'à côté, et les
     * coups finiraient par la casser.
     */
    private fun aimAtLegs(eyes: Vec3, opponent: EntityPlayer): Look? {
        if (!isAccepted(eyes, opponent)) return null
        val body = opponent.entityBoundingBox
        return listOf(HitPoint.nearest(eyes, body), lowest(eyes, opponent)).firstNotNullOfOrNull { near ->
            HEIGHTS.map { Vec3(near.xCoord, opponent.posY + it, near.zCoord) }.firstOrNull { spot ->
                val skin = body.expand(EDGE, EDGE, EDGE).calculateIntercept(eyes, spot)?.hitVec ?: spot
                eyes.distanceTo(skin) <= REACH && isClear(eyes, skin)
            }
        }?.let {
            val x = it.xCoord - eyes.xCoord
            val z = it.zCoord - eyes.zCoord
            Look((Math.toDegrees(atan2(z, x)) - 90.0).toFloat(), -Math.toDegrees(atan2(it.yCoord - eyes.yCoord, hypot(x, z))).toFloat())
        }
    }

    private class Look(val yaw: Float, val pitch: Float)

    /** Le serveur refuse un coup donné à un joueur caché à plus de trois blocs, mesurés de pieds à pieds, même si l'épée l'atteint. */
    private fun isAccepted(eyes: Vec3, opponent: EntityPlayer): Boolean =
        hypot(eyes.xCoord - opponent.posX, eyes.zCoord - opponent.posZ) <= HIDDEN_REACH

    /** Le point le plus proche au bas de ses jambes. Le jeu touche un joueur jusqu'à un dixième de bloc autour de lui. */
    private fun lowest(eyes: Vec3, opponent: EntityPlayer): Vec3 {
        val body = opponent.entityBoundingBox.expand(EDGE, 0.0, EDGE)
        return Vec3(eyes.xCoord.coerceIn(body.minX, body.maxX), opponent.posY + HEIGHTS.last(), eyes.zCoord.coerceIn(body.minZ, body.maxZ))
    }

    private fun eyesOf(player: EntityPlayer) = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)

    private fun isClear(from: Vec3, to: Vec3): Boolean = mc.theWorld.rayTraceBlocks(from, to, false, true, false) == null

    private companion object {
        /** De plus loin, l'épée n'atteint pas le sol de l'autre côté du mur. */
        const val MAX_DISTANCE = 3.6f

        const val REACH = 2.95

        /** Trois blocs, moins ce que l'adversaire peut bouger dans son abri le temps que le coup arrive. */
        const val HIDDEN_REACH = 2.95

        /** Le temps de faire un pas en arrière. */
        const val PATIENCE_MS = 1200L
        const val PAUSE_MS = 3000L
        const val EDGE = 0.07

        /** Ce qu'un joueur au sol parcourt encore en lâchant les touches, en ticks de sa vitesse. */
        const val SLIDE = 2.2

        const val LOW = 0.3

        /** Marge avec les bords de sa case, et hauteur du point visé, pour verser dedans et pas à côté. */
        const val CELL_EDGE = 0.2
        const val ABOVE_FLOOR = 0.02

        /** Hauteurs à essayer, en blocs au-dessus de ses pieds. */
        val HEIGHTS = listOf(0.9, 0.75, 0.6, 0.45, 0.3, 0.15, 0.05)
    }
}
