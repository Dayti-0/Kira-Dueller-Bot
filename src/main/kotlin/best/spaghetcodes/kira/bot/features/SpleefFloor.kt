package best.spaghetcodes.kira.bot.features

import kotlin.math.floor
import kotlin.math.hypot

/**
 * Le sol du Bow Spleef pendant un tick : des blocs qui disparaissent, et du vide dessous.
 *
 * Ne dépend pas de Minecraft. Chaque bloc n'est lu qu'une fois. Une nouvelle carte est faite à chaque tick.
 *
 * @param level hauteur du dernier sol où le joueur s'est posé : d'un double saut, il monte si haut que ce sol semblerait trop loin
 * @param read vrai si ce bloc porte un joueur
 */
class SpleefFloor(private val level: Double = Double.MAX_VALUE, private val read: (x: Int, y: Int, z: Int) -> Boolean) {

    private val blocks = HashMap<Long, Boolean>()

    /** Les blocs qu'une flèche en vol va enlever, et dans combien de ticks. */
    private val doomed = HashMap<Long, Int>()

    /** Vrai si ce bloc est là, et le sera encore dans [ticks] ticks. */
    fun isSolid(x: Int, y: Int, z: Int, ticks: Int = 0): Boolean {
        val key = key(x, y, z)
        if (!blocks.getOrPut(key) { read(x, y, z) }) return false
        return doomed.isEmpty() || (doomed[key] ?: return true) > ticks
    }

    /** Une flèche va se planter là : elle enlèvera tous les blocs qu'elle touche. */
    fun doom(x: Double, top: Double, z: Double, ticks: Int) {
        val y = below(top)
        for (blockX in cells(x, ARROW_HALF)) for (blockZ in cells(z, ARROW_HALF)) {
            doomed.merge(key(blockX, y, blockZ), ticks) { a, b -> minOf(a, b) }
        }
    }

    /** Hauteur du sol sous un joueur dont les pieds sont à [feet], ou [NOTHING] s'il n'y a que du vide. */
    fun under(x: Double, feet: Double, z: Double, ticks: Int = 0): Double {
        // Un bloc à moitié dépassé ne porte plus : on ne remonte pas dessus
        val first = floor(feet + EDGE).toInt() - 1
        for (y in first downTo minOf(first, below(level)) - DEPTH) {
            for (blockX in cells(x, BODY_HALF)) for (blockZ in cells(z, BODY_HALF)) {
                if (isSolid(blockX, y, blockZ, ticks)) return y + 1.0
            }
        }
        return NOTHING
    }

    /** Vrai si un joueur tient là, les pieds à [feet], sans rentrer dans un bloc. */
    fun isClear(x: Double, feet: Double, z: Double): Boolean {
        for (blockX in cells(x, BODY_HALF)) for (blockZ in cells(z, BODY_HALF)) for (y in below(feet + EDGE * 2)..below(feet + BODY_HEIGHT)) {
            if (isSolid(blockX, y, blockZ)) return false
        }
        return true
    }

    /** Vrai si un joueur peut se poser sur ce bloc : sous un mur, il y a du sol, mais pas de place. */
    private fun isLanding(x: Int, y: Int, z: Int, ticks: Int): Boolean = isSolid(x, y, z, ticks) && !isSolid(x, y + 1, z) && !isSolid(x, y + 2, z)

    /** Nombre de blocs où se poser, sur le sol de hauteur [top], à moins de deux blocs et demi de cet endroit : 25 au plus. */
    fun roomAround(x: Double, top: Double, z: Double, ticks: Int = 0): Int {
        val y = below(top)
        val centerX = floor(x).toInt()
        val centerZ = floor(z).toInt()
        var count = 0
        for (blockX in centerX - VIEW..centerX + VIEW) for (blockZ in centerZ - VIEW..centerZ + VIEW) {
            if (isLanding(blockX, y, blockZ, ticks)) count++
        }
        return count
    }

    /** Distance jusqu'au bloc le plus proche du sol de hauteur [top], ou [FAR] s'il n'y en a pas à moins de [FAR] blocs. */
    fun gapTo(x: Double, top: Double, z: Double, ticks: Int = 0): Double {
        val y = below(top)
        val centerX = floor(x).toInt()
        val centerZ = floor(z).toInt()
        var nearest = FAR
        for (blockX in centerX - REACH..centerX + REACH) for (blockZ in centerZ - REACH..centerZ + REACH) {
            val gap = hypot(blockX + 0.5 - x, blockZ + 0.5 - z)
            if (gap < nearest && isLanding(blockX, y, blockZ, ticks)) nearest = gap
        }
        return nearest
    }

    /** Blocs qu'une flèche enlèverait en se plantant là. */
    fun hitBy(x: Double, top: Double, z: Double, ticks: Int = 0): Int {
        val y = below(top)
        var count = 0
        for (blockX in cells(x, ARROW_HALF)) for (blockZ in cells(z, ARROW_HALF)) if (isSolid(blockX, y, blockZ, ticks)) count++
        return count
    }

    private fun below(top: Double): Int = floor(top - EDGE).toInt()

    private fun cells(center: Double, half: Double): IntRange = floor(center - half + EDGE).toInt()..floor(center + half - EDGE).toInt()

    private fun key(x: Int, y: Int, z: Int): Long = (x.toLong() and MASK shl 42) or (y.toLong() and MASK shl 21) or (z.toLong() and MASK)

    companion object {
        const val NOTHING = -1000.0

        /** Plus bas, une chute mène trop loin des autres : c'est le vide. */
        private const val DEPTH = 12
        private const val VIEW = 2
        private const val REACH = 9
        const val FAR = 10.0
        private const val EDGE = 1e-3
        private const val MASK = 0x1FFFFFL

        const val BODY_HALF = 0.3
        private const val BODY_HEIGHT = 1.8

        /** Une flèche est large d'un demi-bloc. Une fois son bloc parti, elle tombe et enlève aussi ceux qu'elle frôle. */
        const val ARROW_HALF = 0.25
    }
}
