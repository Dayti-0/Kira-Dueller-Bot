package best.spaghetcodes.kira.bot.features

import kotlin.math.cos
import kotlin.math.sin

/**
 * La place libre autour d'un joueur : le contour des murs, relevé une fois dans [RAYS] directions.
 *
 * Dit ensuite combien il en reste depuis un autre endroit, sans relire le terrain. Ne dépend pas de Minecraft.
 *
 * @param room blocs libres depuis ([x], [z]) dans la direction donnée par ses deux composantes
 */
class OpenSpace(x: Double, z: Double, room: (dx: Double, dz: Double) -> Double) {

    private val edgeX = DoubleArray(RAYS + 1)
    private val edgeZ = DoubleArray(RAYS + 1)

    init {
        for (i in 0 until RAYS) {
            val angle = 2 * Math.PI * i / RAYS
            val distance = room(cos(angle), sin(angle))
            edgeX[i] = x + cos(angle) * distance
            edgeZ[i] = z + sin(angle) * distance
        }
        edgeX[RAYS] = edgeX[0]
        edgeZ[RAYS] = edgeZ[0]
    }

    /** Blocs libres depuis cet endroit dans la direction ([dx], [dz]), de longueur 1. [max] au plus. */
    fun room(x: Double, z: Double, dx: Double, dz: Double, max: Double): Double {
        var nearest = max
        for (i in 0 until RAYS) {
            val alongX = edgeX[i + 1] - edgeX[i]
            val alongZ = edgeZ[i + 1] - edgeZ[i]
            val cross = dx * alongZ - dz * alongX
            if (cross == 0.0) continue
            val toX = edgeX[i] - x
            val toZ = edgeZ[i] - z
            val distance = (toX * alongZ - toZ * alongX) / cross
            val place = (toX * dz - toZ * dx) / cross
            if (distance >= 0 && distance < nearest && place in 0.0..1.0) nearest = distance
        }
        return nearest
    }

    companion object {
        private const val RAYS = 24
    }
}
