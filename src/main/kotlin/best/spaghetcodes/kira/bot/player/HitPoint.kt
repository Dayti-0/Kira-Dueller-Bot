package best.spaghetcodes.kira.bot.player

import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.Vec3
import kotlin.math.abs

/** L'endroit du corps de l'adversaire à viser avec l'épée. */
object HitPoint {

    /** Le moindre écart ferait sortir le viseur d'un point pris tout au bord. */
    private const val EDGE = 0.15

    /** Le point de [body] le plus proche des yeux, ou presque : c'est là que l'épée porte le plus loin. */
    fun nearest(eyes: Vec3, body: AxisAlignedBB): Vec3 {
        val inside = body.contract(EDGE, EDGE, EDGE)
        val (x, z) = nearestOnOutline(inside, eyes.xCoord, eyes.zCoord)
        return Vec3(x, eyes.yCoord.coerceIn(inside.minY, inside.maxY), z)
    }

    private fun nearestOnOutline(box: AxisAlignedBB, x: Double, z: Double): Pair<Double, Double> {
        val nearX = x.coerceIn(box.minX, box.maxX)
        val nearZ = z.coerceIn(box.minZ, box.maxZ)
        if (nearX != x || nearZ != z) return nearX to nearZ

        // Les deux joueurs se chevauchent : on vise le côté le plus proche
        val sideX = if (x - box.minX < box.maxX - x) box.minX else box.maxX
        val sideZ = if (z - box.minZ < box.maxZ - z) box.minZ else box.maxZ
        return if (abs(x - sideX) < abs(z - sideZ)) sideX to z else x to sideZ
    }
}
