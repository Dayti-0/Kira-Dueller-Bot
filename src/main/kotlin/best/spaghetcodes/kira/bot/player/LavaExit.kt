package best.spaghetcodes.kira.bot.player

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Par où sortir de la lave. Elle freine tant qu'une demi-seconde de marche n'en fait presque jamais sortir : comparer les
 * chemins sur cette durée les donnerait tous égaux, et le joueur y avancerait vers l'adversaire au lieu d'aller au bord.
 */
object LavaExit {

    /** Une façon de marcher, et les ticks qu'il lui faut pour être dehors. */
    class Way(val input: Walk.Input, val ticks: Int)

    /**
     * La marche qui sort le plus vite, ou null si aucune n'y arrive.
     *
     * @param start crée la marche, depuis là où est le joueur
     * @param isInLava vrai si la lave freine le joueur à cette place
     * @param isOut vrai si rien ne le brûle à cette place
     * @param isOpen vrai si rien n'arrête cette marche sur tant de blocs
     */
    fun find(
        wanted: Walk.Input, start: () -> Walk, isInLava: (Walk) -> Boolean, isOut: (Walk) -> Boolean, isOpen: (Walk.Input, Double) -> Boolean
    ): Way? = WAYS.mapNotNull { way ->
        val walk = start()
        val (x, z) = walk.x to walk.z
        val ticks = (1..MAX_TICKS).firstOrNull {
            if (isInLava(walk)) walk.wade(way) else walk.step(way)
            isOut(walk)
        }
        val length = hypot(walk.x - x, walk.z - z)
        if (ticks != null && isOpen(way, length)) Way(way, ticks) else null
    }.minByOrNull {
        // À durée égale, ou presque, celle qui suit la stratégie
        it.ticks + CHANGE_TICKS * (abs(it.input.forward - wanted.forward) + abs(it.input.left - wanted.left))
    }

    private const val MAX_TICKS = 90
    private const val CHANGE_TICKS = 0.5

    private val WAYS = (-1..1).flatMap { forward -> (-1..1).map { left -> Walk.Input(forward, left, jumps = false) } }
        .filterNot { it.forward == 0 && it.left == 0 }
}
