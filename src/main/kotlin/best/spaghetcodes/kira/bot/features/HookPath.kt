package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Projectile
import best.spaghetcodes.kira.core.mc
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.Vec3
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Cherche comment lancer la canne sur un adversaire perché. Viser son corps enverrait souvent l'hameçon dans le bord de
 * sa tour : il faut passer juste au-dessus, et parfois le laisser retomber sur lui.
 */
object HookPath {

    /** Un lancer qui touche, et de combien de degrés le regard peut se tromper, d'un bout à l'autre. */
    class Way(val shot: Projectile.Shot, val width: Int)

    /** Une place autour de l'adversaire : son angle vu de lui, en radians, et sa distance. */
    class Spot(val heading: Double, val distance: Float)

    /**
     * La place la plus proche du côté où est déjà le bot d'où l'hameçon l'atteindrait, ou null. Du côté le plus large de sa
     * tour, le bord l'arrête souvent : il faut alors en faire le tour.
     */
    fun bestSpot(player: EntityPlayer, opponent: EntityPlayer): Spot? {
        val heading = headingOf(player, opponent)
        for (turn in TURNS) {
            val way = DISTANCES.map { Spot(heading + turn, it) }
                .map { it to (find(opponent, feetAt(it, opponent, player.posY))?.width ?: 0) }
                .filter { it.second > 0 }.maxByOrNull { minOf(it.second, WIDE_ENOUGH) }
            if (way != null) return way.first
        }
        return null
    }

    fun headingOf(player: EntityPlayer, opponent: EntityPlayer): Double = atan2(player.posZ - opponent.posZ, player.posX - opponent.posX)

    private fun feetAt(spot: Spot, opponent: EntityPlayer, y: Double) =
        Vec3(opponent.posX + cos(spot.heading) * spot.distance, y, opponent.posZ + sin(spot.heading) * spot.distance)

    /** Le lancer le plus sûr depuis [feet], ou null si des blocs protègent l'adversaire, ou s'il est trop haut. */
    fun find(opponent: EntityPlayer, feet: Vec3): Way? {
        var best: Way? = null
        var run = ArrayList<Pair<Int, Int>>()
        for (pitch in LOWEST..HIGHEST + STEP step STEP) {
            val ticks = if (pitch <= HIGHEST) hitAfter(opponent, feet, pitch) else null
            if (ticks != null) {
                run.add(pitch to ticks)
                continue
            }
            if (run.isNotEmpty()) {
                val width = run.last().first - run.first().first
                val (middle, flight) = run[run.size / 2]
                if (width >= MIN_WIDTH && width > (best?.width ?: 0)) best = Way(Projectile.Shot(-middle.toFloat(), flight.toDouble()), width)
                run = ArrayList()
            }
        }
        return best
    }

    /** Ticks de vol jusqu'à l'adversaire, en levant le regard de [pitch] degrés, ou null si un bloc arrête l'hameçon avant. */
    private fun hitAfter(opponent: EntityPlayer, feet: Vec3, pitch: Int): Int? {
        val dx = opponent.posX - feet.xCoord
        val dz = opponent.posZ - feet.zCoord
        val distance = hypot(dx, dz).coerceAtLeast(0.1)
        val start = feet.addVector(0.0, EYES - Aim.LAUNCH_DROP, 0.0)
        val body = opponent.entityBoundingBox.expand(REACH, REACH, REACH)
        var from = start
        for ((tick, place) in Projectile.FISHING_HOOK.path(-pitch.toDouble()).take(MAX_TICKS).withIndex()) {
            val (forward, up) = place
            val to = start.addVector(dx / distance * forward, up, dz / distance * forward)
            val wall = mc.theWorld.rayTraceBlocks(from, to, false, true, false)
            if (body.calculateIntercept(from, wall?.hitVec ?: to) != null) return tick + 1
            if (wall != null || forward > distance + 1) return null
            from = to
        }
        return null
    }

    /** Distances d'où lancer, en commençant par la meilleure : l'hameçon monte jusqu'à dix blocs. Puis côtés, du plus proche au plus loin. */
    private val DISTANCES = listOf(5f, 6f, 4f, 7f)
    private val TURNS = listOf(0, 1, -1, 2, -2, 3, -3, 4).map { it * Math.PI / 4 }

    /** En degrés : au-delà, la première place suffit. */
    private const val WIDE_ENOUGH = 8

    private const val EYES = 1.62

    /** Le jeu élargit le corps de ce que l'hameçon touche. */
    private const val REACH = 0.3

    /** Angles essayés, en degrés, et plus petite erreur permise. */
    private const val LOWEST = 10
    private const val HIGHEST = 82
    private const val STEP = 2
    private const val MIN_WIDTH = 4
    private const val MAX_TICKS = 25
}
