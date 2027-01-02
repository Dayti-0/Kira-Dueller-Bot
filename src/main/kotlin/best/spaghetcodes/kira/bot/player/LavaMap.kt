package best.spaghetcodes.kira.bot.player

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/** Ce qu'il y a dans une colonne de blocs, à hauteur du sol. */
enum class Ground {
    FREE, LAVA, WALL,

    /** Se traverse, mais très lentement. */
    WATER;

    val isWalkable: Boolean get() = this == FREE || this == WATER
}

/**
 * Le terrain vu de dessus, pour trouver un chemin qui contourne la lave ou la franchit d'un saut là où elle est mince.
 *
 * Ne dépend pas de Minecraft.
 *
 * @param waterCost prix, en blocs, d'un bloc d'eau à traverser, en plus de sa longueur
 */
class LavaMap(private val waterCost: Double = WATER_COST, private val groundAt: (x: Int, z: Int) -> Ground) {

    data class Cell(val x: Int, val z: Int) {
        val centerX: Double get() = x + 0.5
        val centerZ: Double get() = z + 0.5
    }

    /** Un pas du chemin. [leap] : nombre de cases à franchir d'un saut entre [from] et [to], ou 0. */
    class Step(val from: Cell, val to: Cell, val leap: Int)

    private val seen = HashMap<Cell, Ground>()
    private val known = HashMap<Cell, Ground>()

    /** Un passage d'un seul bloc entre deux laves est trop étroit pour y marcher : autant le compter comme de la lave. */
    fun at(x: Int, z: Int): Ground = known.getOrPut(Cell(x, z)) {
        val isNarrow = see(x, z).isWalkable && SIDES.any { (dx, dz) -> isLava(x + dx, z + dz) && isLava(x - dx, z - dz) }
        if (isNarrow) Ground.LAVA else see(x, z)
    }

    private fun see(x: Int, z: Int): Ground = seen.getOrPut(Cell(x, z)) { groundAt(x, z) }

    /** Vrai s'il y a vraiment de la lave, et pas seulement un passage trop étroit. */
    fun isLava(x: Int, z: Int): Boolean = see(x, z) == Ground.LAVA

    /** Vrai si un joueur qui irait tout droit toucherait la lave, ou passerait à moins de [margin] blocs d'elle. */
    fun isLavaOnWay(fromX: Double, fromZ: Double, toX: Double, toZ: Double, margin: Double): Boolean =
        isOnWay(fromX, fromZ, toX, toZ, margin) { it == Ground.LAVA }

    /** Vrai si un mur barre la ligne droite, ou passe à moins de [margin] blocs d'elle. */
    fun isWallOnWay(fromX: Double, fromZ: Double, toX: Double, toZ: Double, margin: Double): Boolean =
        isOnWay(fromX, fromZ, toX, toZ, margin) { it == Ground.WALL }

    /** Vrai s'il faut marcher dans l'eau pour aller tout droit, ou passer à moins de [margin] blocs d'elle. */
    fun isWaterOnWay(fromX: Double, fromZ: Double, toX: Double, toZ: Double, margin: Double): Boolean =
        isOnWay(fromX, fromZ, toX, toZ, margin) { it == Ground.WATER }

    private inline fun isOnWay(
        fromX: Double, fromZ: Double, toX: Double, toZ: Double, margin: Double, matches: (Ground) -> Boolean
    ): Boolean {
        val steps = (hypot(toX - fromX, toZ - fromZ) / PROBE).toInt() + 1
        val reach = HALF_BODY + margin
        for (i in 0..steps) {
            val x = fromX + (toX - fromX) * i / steps
            val z = fromZ + (toZ - fromZ) * i / steps
            for (cellX in floor(x - reach).toInt()..floor(x + reach).toInt()) {
                for (cellZ in floor(z - reach).toInt()..floor(z + reach).toInt()) if (matches(at(cellX, cellZ))) return true
            }
        }
        return false
    }

    /**
     * Le chemin le moins cher jusqu'à [REACHED] blocs du but, ou null s'il n'y en a pas.
     *
     * @param isInSight vrai pour n'arriver que là où aucun mur ne sépare du but : à deux blocs de lui, derrière une planche,
     * rien ne le touche
     * @param leapCost prix, en blocs, d'un saut au-dessus de la lave qui retombe sur cette case
     */
    fun path(
        fromX: Double, fromZ: Double, toX: Double, toZ: Double, isInSight: Boolean = false, leapCost: (Cell) -> Double
    ): List<Step>? {
        val start = Cell(floor(fromX).toInt(), floor(fromZ).toInt())
        val columns = floor(minOf(fromX, toX)).toInt() - DETOUR..floor(maxOf(fromX, toX)).toInt() + DETOUR
        val rows = floor(minOf(fromZ, toZ)).toInt() - DETOUR..floor(maxOf(fromZ, toZ)).toInt() + DETOUR
        val costs = hashMapOf(start to 0.0)
        val steps = HashMap<Cell, Step>()
        val open = PriorityQueue<Pair<Cell, Double>>(compareBy { it.second })
        val closed = HashSet<Cell>()
        fun remaining(cell: Cell) = (hypot(cell.centerX - toX, cell.centerZ - toZ) - REACHED).coerceAtLeast(0.0)

        open += start to remaining(start)
        while (open.isNotEmpty()) {
            val cell = open.poll().first
            if (!closed.add(cell)) continue
            if (remaining(cell) == 0.0 && !(isInSight && isWallOnWay(cell.centerX, cell.centerZ, toX, toZ, -HALF_BODY))) return unwind(steps, cell)
            for (step in stepsFrom(cell)) {
                val next = step.to
                if (next in closed || next.x !in columns || next.z !in rows) continue
                val length = hypot((next.x - cell.x).toDouble(), (next.z - cell.z).toDouble())
                val cost = costs.getValue(cell) + length + slownessAt(next) + dangerAt(next) + if (step.leap > 0) leapCost(next) else 0.0
                if (cost >= costs[next] ?: Double.MAX_VALUE) continue
                costs[next] = cost
                steps[next] = step
                open += next to cost + remaining(next)
            }
        }
        return null
    }

    private fun unwind(steps: Map<Cell, Step>, end: Cell): List<Step> =
        generateSequence(steps[end]) { steps[it.from] }.toList().asReversed()

    private fun stepsFrom(cell: Cell): Sequence<Step> = sequence {
        for ((dx, dz) in SIDES + CORNERS) {
            val next = Cell(cell.x + dx, cell.z + dz)
            if (!at(next.x, next.z).isWalkable) continue
            // En coin, le corps déborde sur les deux cases voisines
            if (dx != 0 && dz != 0 && (!at(cell.x + dx, cell.z).isWalkable || !at(cell.x, cell.z + dz).isWalkable)) continue
            yield(Step(cell, next, 0))
        }
        // L'eau casse l'élan
        if (at(cell.x, cell.z) == Ground.WATER) return@sequence
        for ((dx, dz) in SIDES) {
            // Il faut un peu d'élan
            if (at(cell.x - dx, cell.z - dz) != Ground.FREE) continue
            val width = (0..MAX_GAP).firstOrNull { at(cell.x + dx * (it + 1), cell.z + dz * (it + 1)) != Ground.LAVA } ?: continue
            if (width == 0 || (1..width).count { isLava(cell.x + dx * it, cell.z + dz * it) } > MAX_LEAP) continue
            val landing = Cell(cell.x + dx * (width + 1), cell.z + dz * (width + 1))
            if (at(landing.x, landing.z) == Ground.FREE) yield(Step(cell, landing, width))
        }
    }

    /** En longeant l'eau, le corps y déborde : passer un bloc plus loin est presque toujours plus rapide. */
    private fun slownessAt(cell: Cell): Double {
        if (at(cell.x, cell.z) == Ground.WATER) return waterCost
        return if ((SIDES + CORNERS).any { (dx, dz) -> at(cell.x + dx, cell.z + dz) == Ground.WATER }) WATER_EDGE_COST else 0.0
    }

    /** Longer la lave coûte cher : un coup reçu y pousserait le joueur. */
    private fun dangerAt(cell: Cell): Double {
        var nearest = 3
        for (dx in -2..2) for (dz in -2..2) if (at(cell.x + dx, cell.z + dz) == Ground.LAVA) nearest = minOf(nearest, maxOf(abs(dx), abs(dz)))
        return if (nearest <= 1) EDGE_COST else if (nearest == 2) NEAR_COST else 0.0
    }

    companion object {
        /** À cette distance du but, le combat reprend. */
        const val REACHED = 2.5

        /** Un saut en courant passe au-dessus de deux blocs, avec un peu de marge. */
        const val MAX_LEAP = 2

        /** Le même saut, avec un passage étroit avant et après. */
        private const val MAX_GAP = 5

        private const val HALF_BODY = 0.3
        private const val PROBE = 0.4

        /** Largeur, en blocs, du terrain regardé autour des deux joueurs. */
        private const val DETOUR = 12
        /** Sprinter dans l'eau va trois fois moins vite, et bien moins encore contre le courant. */
        const val WATER_COST = 3.0

        /** Sous les hameçons, chacun renvoie le bot dans le courant, et il n'en sort plus : presque tout détour vaut mieux. */
        const val HOOKED_WATER_COST = 8.0
        private const val WATER_EDGE_COST = 1.5
        private const val EDGE_COST = 1.5
        private const val NEAR_COST = 0.4

        private val SIDES = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        private val CORNERS = listOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)
    }
}
