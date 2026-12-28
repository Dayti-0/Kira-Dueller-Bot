package best.spaghetcodes.kira.bot.features

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RetreatTest {

    private val arenas = listOf(Arena(18.0, 30.0), Arena(12.0, 25.0), Arena(20.0, 20.0))

    @Test
    fun `the bot never settles in a corner`() {
        for (arena in arenas) for (degrees in 0 until 360 step 30) {
            val held = hold(arena, 0.0, 0.0, Math.toRadians(degrees.toDouble()), ticks = 1200)
            // Longer un coin en passant n'est pas s'y laisser enfermer
            assertTrue(held.cornered <= 24, "$arena, adversaire à $degrees degrés : ${held.cornered} ticks dans un coin sur 1200")
        }
    }

    @Test
    fun `it keeps the opponent out of reach`() {
        for (arena in arenas) for (degrees in 0 until 360 step 30) {
            val held = hold(arena, 0.0, 0.0, Math.toRadians(degrees.toDouble()), ticks = 1200)
            assertTrue(held.closest > 3, "$arena, adversaire à $degrees degrés : approché à ${held.closest} blocs")
        }
    }

    @Test
    fun `caught in a corner, it gets out`() {
        for (arena in arenas) {
            val held = hold(arena, arena.halfX - 1, arena.halfZ - 1, Math.toRadians(225.0), ticks = 1200)
            assertTrue(held.cornered in 1..60, "$arena : ${held.cornered} ticks dans le coin")
        }
    }

    @Test
    fun `with nothing behind, it simply backs away from a close opponent`() {
        val way = Retreat().choose(0.0, 0.0, 0.0, 1.0, 0.0, 3.5, Arena(100.0, 100.0).spaceFrom(0.0, 0.0), Side.LEFT)
        assertEquals(-1, way.forward)
    }

    @Test
    fun `with a wall right behind, it leaves sideways`() {
        val arena = Arena(18.0, 30.0)
        val way = Retreat().choose(0.0, -29.0, 0.0, 1.0, 0.0, -24.0, arena.spaceFrom(0.0, -29.0), Side.LEFT)
        assertTrue(way.left != 0, "touches ${way.forward}, ${way.left}")
    }

    @Test
    fun `speed potions shorten the time available to turn before the wall`() {
        for (arena in arenas) for (degrees in 0 until 360 step 45) {
            val held = hold(arena, 0.0, 0.0, Math.toRadians(degrees.toDouble()), 600, speedFactor = 1.4)
            assertTrue(held.closest > 3, "$arena : approché à ${held.closest} blocs")
            assertTrue(held.cornered <= 24, "$arena : ${held.cornered} ticks dans un coin")
        }
    }

    private class Held(val cornered: Int, val closest: Double)

    /** Se tient à l'écart d'un adversaire qui commence à six blocs, dans la direction [heading], et avance sans cesse. */
    private fun hold(arena: Arena, startX: Double, startZ: Double, heading: Double, ticks: Int, speedFactor: Double = 1.0): Held {
        val retreat = Retreat()
        var x = startX
        var z = startZ
        var hisX = x + 6 * cos(heading)
        var hisZ = z + 6 * sin(heading)
        var side = Side.LEFT
        var cornered = 0
        var closest = Double.MAX_VALUE
        for (tick in 1..ticks) {
            if (tick % 30 == 0) side = side.opposite
            val gap = hypot(hisX - x, hisZ - z)
            val lookX = (hisX - x) / gap
            val lookZ = (hisZ - z) / gap
            val way = retreat.choose(x, z, lookX, lookZ, hisX, hisZ, arena.spaceFrom(x, z), side, speedFactor, speedFactor)
            val speed = speedFactor * (if (way.forward > 0) 0.28 else 0.216) / hypot(way.forward.toDouble(), way.left.toDouble())
            x = (x + (lookX * way.forward + lookZ * way.left) * speed).coerceIn(0.3 - arena.halfX, arena.halfX - 0.3)
            z = (z + (lookZ * way.forward - lookX * way.left) * speed).coerceIn(0.3 - arena.halfZ, arena.halfZ - 0.3)
            // Sa vitesse moyenne, coups de canne compris
            hisX -= lookX * 0.15 * speedFactor
            hisZ -= lookZ * 0.15 * speedFactor
            if (arena.isCorner(x, z)) cornered++
            closest = minOf(closest, hypot(hisX - x, hisZ - z))
        }
        return Held(cornered, closest)
    }
}

/** Une arène rectangulaire vide, centrée sur l'origine. */
class Arena(val halfX: Double, val halfZ: Double) {

    fun room(x: Double, z: Double, dx: Double, dz: Double, max: Double): Double {
        fun toWall(from: Double, step: Double, half: Double) = if (abs(step) < 1e-9) max else (if (step > 0) half - from else half + from) / abs(step)
        return minOf(max, toWall(x, dx, halfX), toWall(z, dz, halfZ))
    }

    fun spaceFrom(x: Double, z: Double) = OpenSpace(x, z) { dx, dz -> room(x, z, dx, dz, 60.0) }

    fun isCorner(x: Double, z: Double) = halfX - abs(x) < 4 && halfZ - abs(z) < 4

    override fun toString() = "arène ${2 * halfX} x ${2 * halfZ}"
}
