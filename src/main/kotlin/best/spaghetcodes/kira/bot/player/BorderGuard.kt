package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.utils.SafeZone
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Tient le bot à l'écart de la bordure du monde : elle se resserre en fin de partie, et le serveur blesse celui qui la
 * touche.
 *
 * Comme [FireAvoidance], essaie d'avance chaque façon de marcher, et garde celle qui mène le plus près de là où la
 * stratégie voulait aller sans approcher du bord. Le regard ne change pas.
 */
object BorderGuard {

    /** À appeler à chaque demi-tick, une fois les touches choisies. Le feu passe avant. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer?) {
        val edge = WorldUtils.safeZone(0.0)
        val room = edge.inside(player.posX, player.posZ)
        // Presque toujours loin d'elle : rien à essayer
        if (room > SIGHT || Keys.hasReflex) return
        // Un coup éloigne de l'adversaire. S'il est du côté du bord, il en écarte le bot
        val isSheltered = opponent != null && edge.inside(opponent.posX, opponent.posZ) < room
        val zone = WorldUtils.safeZone(if (isSheltered || Movement.isDashing) CLOSE_MARGIN else MARGIN)
        val wanted = Walk.Input(axis(Key.FORWARD, Key.BACK), axis(Key.LEFT, Key.RIGHT), Keys.isHeld(Key.JUMP))
        val best = best(Walk(player, WorldUtils.groundBelow(player)), wanted, zone) { way ->
            Movement.direction(player, way.forward, way.left)?.let { WorldUtils.hasRoom(player, it, 1) } ?: true
        }
        if (best === wanted) return
        Keys.force(Key.FORWARD, best.forward > 0)
        Keys.force(Key.BACK, best.forward < 0)
        Keys.force(Key.LEFT, best.left > 0)
        Keys.force(Key.RIGHT, best.left < 0)
    }

    /**
     * La façon de marcher à garder : [wanted] elle-même si elle ne mène pas hors de [zone].
     *
     * @param isOpen faux si un mur barre le chemin de cette façon de marcher
     */
    internal fun best(from: Walk, wanted: Walk.Input, zone: SafeZone, isOpen: (Walk.Input) -> Boolean): Walk.Input {
        val goal = walk(from, wanted)
        if (zone.outside(goal.x, goal.z) == 0.0) return wanted
        fun cost(way: Walk.Input): Double {
            val end = walk(from, way)
            val changes = abs(way.forward - wanted.forward) + abs(way.left - wanted.left)
            return zone.outside(end.x, end.z) * OUTSIDE_COST + hypot(end.x - goal.x, end.z - goal.z) + changes * CHANGE_COST
        }
        val ways = WAYS.map { (forward, left) -> Walk.Input(forward, left, wanted.jumps) }.filter(isOpen)
        return ways.minByOrNull(::cost)?.takeIf { it.forward != wanted.forward || it.left != wanted.left } ?: wanted
    }

    private fun walk(from: Walk, way: Walk.Input): Walk = from.copy().apply { repeat(TICKS) { step(way) } }

    private fun axis(positive: Key, negative: Key): Int = (if (Keys.isHeld(positive)) 1 else 0) - (if (Keys.isHeld(negative)) 1 else 0)

    private val WAYS = (-1..1).flatMap { forward -> (-1..1).map { left -> forward to left } }

    /** De plus loin, ni sa marche ni un coup ne l'amènent au bord. */
    private const val SIGHT = 8.0

    /** Blocs à garder avec elle : un coup en fait reculer de trois. Moins quand rien ne pousse vers elle. */
    private const val MARGIN = 2.5
    private const val CLOSE_MARGIN = 1.0

    /** Le temps de s'arrêter, avec de la marge. */
    private const val TICKS = 6

    /** Prix de chaque bloc hors de la zone, en blocs d'écart avec ce que voulait la stratégie. */
    private const val OUTSIDE_COST = 3.0
    private const val CHANGE_COST = 0.05
}
