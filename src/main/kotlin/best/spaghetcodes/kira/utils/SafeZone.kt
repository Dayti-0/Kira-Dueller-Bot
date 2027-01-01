package best.spaghetcodes.kira.utils

import kotlin.math.hypot

/**
 * L'endroit où rester pour ne pas toucher la bordure du monde : un rectangle, un peu plus petit qu'elle.
 *
 * Ne dépend pas de Minecraft.
 */
class SafeZone(private val minX: Double, private val minZ: Double, private val maxX: Double, private val maxZ: Double) {

    /** Blocs à parcourir pour y rentrer. Nul à l'intérieur. */
    fun outside(x: Double, z: Double): Double = hypot(excess(x, minX, maxX), excess(z, minZ, maxZ))

    /** Blocs jusqu'à son bord le plus proche. Négatif à l'extérieur. */
    fun inside(x: Double, z: Double): Double = minOf(x - minX, maxX - x, minOf(z - minZ, maxZ - z))

    /** Blocs libres avant d'en sortir dans la direction ([dx], [dz]), de longueur 1. De dehors, zéro si elle en éloigne encore. */
    fun room(x: Double, z: Double, dx: Double, dz: Double): Double = minOf(along(x, dx, minX, maxX), along(z, dz, minZ, maxZ))

    private fun excess(at: Double, min: Double, max: Double): Double = maxOf(min - at, at - max, 0.0)

    private fun along(at: Double, step: Double, min: Double, max: Double): Double = when {
        step > FLAT -> (max - at).coerceAtLeast(0.0) / step
        step < -FLAT -> (at - min).coerceAtLeast(0.0) / -step
        else -> Double.MAX_VALUE
    }

    companion object {

        /**
         * @param size largeur de la bordure
         * @param shrinkPerMs ce qu'elle perd de largeur par milliseconde, zéro si elle ne bouge pas
         * @param margin blocs à garder avec elle. Moins si elle est devenue toute petite : il faut encore pouvoir bouger
         */
        fun inBorder(centerX: Double, centerZ: Double, size: Double, shrinkPerMs: Double, margin: Double): SafeZone {
            val half = ((size - shrinkPerMs * AHEAD_MS) / 2).coerceAtLeast(0.0)
            val kept = half - margin.coerceAtMost(half / 3)
            return SafeZone(centerX - kept, centerZ - kept, centerX + kept, centerZ + kept)
        }

        /** Elle avance pendant que le bot s'en écarte. */
        private const val AHEAD_MS = 2000.0

        /** Une direction presque parallèle à un bord n'en approche pas. */
        private const val FLAT = 1e-6
    }
}
