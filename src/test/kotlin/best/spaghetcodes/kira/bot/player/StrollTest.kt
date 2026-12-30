package best.spaghetcodes.kira.bot.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/** Des promenades d'une minute, sur une plateforme de Sumo et dans une arène. */
class StrollTest {

    /** Un disque de 17 blocs de large au-dessus du vide, comme sur le serveur. */
    private val platform = Floor { x, z, _ -> GROUND.takeIf { x * x + z * z <= 72 } }
    private val holedPlatform = Floor { x, z, from -> if (x == 0 && z == 0) null else platform.heightAt(x, z, from) }

    /** 37 blocs sur 61 entre quatre murs, avec un pilier de temps en temps. */
    private val arena = Floor { x, z, _ -> GROUND.takeIf { abs(x) <= 18 && abs(z) <= 30 && (x.mod(12) != 6 || z.mod(12) != 6) } }

    private val openArena = Floor { x, z, _ -> GROUND.takeIf { abs(x) <= 18 && abs(z) <= 30 } }

    @Test
    fun `it stays away from the void and from walls`() {
        for ((kind, floor) in listOf(LobbyWalk.PLATFORM to platform, LobbyWalk.PLATFORM to holedPlatform, LobbyWalk.ARENA to arena)) {
            for (seed in SEEDS) {
                val closest = walk(kind, floor, seed).minOf { distanceToDanger(floor, it) }
                assertTrue("$kind $seed : $closest", closest > kind.margin - 0.05)
            }
        }
    }

    @Test
    fun `it never stops`() {
        for (seed in SEEDS) {
            assertTrue(walk(LobbyWalk.PLATFORM, holedPlatform, seed).all { it.isRunning })
            assertTrue(walk(LobbyWalk.ARENA, arena, seed).all { it.isRunning })
        }
    }

    @Test
    fun `the look turns smoothly`() {
        for ((kind, floor) in listOf(LobbyWalk.PLATFORM to platform, LobbyWalk.ARENA to arena)) {
            for (seed in SEEDS) {
                val turns = walk(kind, floor, seed).map { it.turn }
                assertTrue(turns.all { abs(it) <= kind.sharpestTurn })
                assertTrue(turns.zipWithNext().all { (before, after) -> abs(after - before) <= kind.easing + 0.001f })
            }
        }
    }

    @Test
    fun `it turns both ways, by all kinds of angles`() {
        for ((kind, floor) in listOf(LobbyWalk.PLATFORM to platform, LobbyWalk.ARENA to arena)) {
            for (seed in SEEDS) {
                val bends = anglesOfBends(walk(kind, floor, seed))
                assertTrue("$kind $seed : $bends", bends.count { it > 0 } >= 4 && bends.count { it < 0 } >= 4)
                assertTrue("$kind $seed : $bends", bends.maxOf { abs(it) } > 120 && bends.minOf { abs(it) } < 60)
            }
        }
    }

    @Test
    fun `on a platform, it jumps now and then`() {
        for (seed in SEEDS) {
            val runs = ticksBetweenJumps(walk(LobbyWalk.PLATFORM, platform, seed))
            assertTrue("$seed : $runs", runs.size in 15..50)
            assertTrue("$seed : $runs", runs.minOf { it } <= 5 && runs.maxOf { it } >= 40)
        }
    }

    @Test
    fun `in an arena, it jumps all the time`() {
        for (seed in SEEDS) {
            val runs = ticksBetweenJumps(walk(LobbyWalk.ARENA, arena, seed))
            assertTrue("$seed : $runs", runs.size > 90 && runs.count { it > 1 } < 5)
        }
    }

    @Test
    fun `no two walks are the same`() {
        val ends = SEEDS.map { seed -> walk(LobbyWalk.PLATFORM, platform, seed).last().let { it.x to it.z } }
        assertEquals(SEEDS.count(), ends.toSet().size)
        assertNotEquals(ends[0], ends[1])
    }

    @Test
    fun `it comes back from the edge at once`() {
        for (seed in SEEDS) {
            // À un dixième de bloc du vide, tourné vers lui
            val gaps = walk(LobbyWalk.PLATFORM, platform, seed, Walk(0.5, GROUND, -7.9, GROUND, yaw = 180f)).map { distanceToDanger(platform, it) }
            assertTrue("$seed : ${gaps.minOf { it }}", gaps.minOf { it } > 0.09)
            assertTrue("$seed", gaps.drop(40).all { it > LobbyWalk.PLATFORM.margin - 0.05 })
        }
    }

    @Test
    fun `it steps back when half over the edge`() {
        for (seed in SEEDS) for (yaw in listOf(0f, 90f, 135f, 180f)) {
            val overhangs = walk(LobbyWalk.PLATFORM, platform, seed, Walk(0.5, GROUND, -8.2, GROUND, yaw = yaw)).map { distanceToGround(platform, it) }
            assertTrue("$seed $yaw : ${overhangs.maxOf { it }}", overhangs.maxOf { it } < 0.3)
            assertTrue("$seed $yaw", overhangs.drop(40).all { it == 0.0 })
        }
    }

    @Test
    fun `without any ground, it waits`() {
        // Le monde n'est pas encore chargé
        assertTrue(walk(LobbyWalk.ARENA, { _, _, _ -> null }, seed = 1).none { it.isRunning })
    }

    @Test
    fun `without enough room to run, it looks around`() {
        val cage = Floor { x, z, _ -> GROUND.takeIf { x in -1..1 && z in -1..1 } }
        for (kind in LobbyWalk.values()) {
            val ticks = walk(kind, cage, seed = 1, start = Walk(0.5, GROUND, 0.5, GROUND))
            assertTrue(ticks.none { distanceToDanger(cage, it) == 0.0 })
            assertTrue(ticks.sumOf { abs(it.turn).toDouble() } > 360)
        }
    }

    @Test
    fun `it sets off straight ahead, not towards the wall behind`() {
        for (seed in 1..40) {
            val ticks = walk(LobbyWalk.ARENA, openArena, seed, Walk(0.5, GROUND, -19.5, GROUND)).take(120)
            assertTrue("$seed : ${ticks.minOf { it.z }}", ticks.minOf { it.z } > -20.5)
        }
    }

    @Test
    fun `placed elsewhere by the server, it sets off the new way`() {
        for (seed in 1..40) {
            val stroll = Stroll(LobbyWalk.ARENA, Random(seed.toLong()))
            repeat(10) { stroll.next(Walk(0.5, GROUND, 19.5, GROUND, yaw = 180f), 0f, openArena) }
            val walk = Walk(0.5, GROUND, -19.5, GROUND)
            repeat(100) {
                val step = stroll.next(walk, 0f, openArena)
                walk.yaw += step.turn
                walk.step(step.input)
                assertTrue("$seed : ${walk.z}", walk.z > -20.5)
            }
        }
    }

    @Test
    fun `it stays in the open rather than along walls`() {
        val ticks = (1..40).flatMap { walk(LobbyWalk.ARENA, openArena, it, Walk(0.5, GROUND, -19.5, GROUND)) }
        val nearWalls = ticks.count { minOf(18.5 - abs(it.x - 0.5), 30.5 - abs(it.z - 0.5)) < 3 }
        assertTrue("$nearWalls sur ${ticks.size}", nearWalls * 25 < ticks.size)
    }

    private class Tick(val x: Double, val z: Double, val turn: Float, val isRunning: Boolean, val isOnGround: Boolean)

    private fun walk(kind: LobbyWalk, floor: Floor, seed: Int, start: Walk = Walk(0.5, GROUND, -5.5, GROUND)): List<Tick> {
        val stroll = Stroll(kind, Random(seed.toLong()))
        val walk = start.copy()
        var pitch = 0f
        return List(1200) {
            val step = stroll.next(walk, pitch, floor)
            walk.yaw += step.turn
            pitch += step.nod
            walk.step(step.input)
            Tick(walk.x, walk.z, step.turn, step.input.forward > 0, walk.isOnGround)
        }
    }

    /** Distance entre le joueur et la colonne interdite la plus proche. */
    private fun distanceToDanger(floor: Floor, tick: Tick): Double = distanceTo(tick) { x, z -> floor.heightAt(x, z, GROUND) == null }

    /** 0 tant que le milieu du joueur est au-dessus du terrain. */
    private fun distanceToGround(floor: Floor, tick: Tick): Double = distanceTo(tick) { x, z -> floor.heightAt(x, z, GROUND) != null }

    /** Distance entre le joueur et la plus proche des colonnes voulues, à deux blocs près. */
    private fun distanceTo(tick: Tick, isWanted: (Int, Int) -> Boolean): Double {
        val (x, z) = floor(tick.x).toInt() to floor(tick.z).toInt()
        val columns = (x - 2..x + 2).flatMap { a -> (z - 2..z + 2).map { b -> a to b } }
        return columns.filter { (a, b) -> isWanted(a, b) }
            .minOfOrNull { (a, b) -> hypot(distance(tick.x, a), distance(tick.z, b)) } ?: Double.MAX_VALUE
    }

    private fun distance(position: Double, block: Int): Double = maxOf(block - position, position - block - 1, 0.0)

    /** Degrés tournés d'affilée du même côté, virage après virage. */
    private fun anglesOfBends(ticks: List<Tick>): List<Float> {
        val angles = mutableListOf(0f)
        for (tick in ticks) if (angles.last() * tick.turn < 0) angles += tick.turn else angles[angles.lastIndex] += tick.turn
        return angles.filter { abs(it) > 5 }
    }

    /** Ticks passés au sol avant chaque saut. */
    private fun ticksBetweenJumps(ticks: List<Tick>): List<Int> {
        val runs = mutableListOf<Int>()
        var run = 0
        for ((before, after) in ticks.zipWithNext()) {
            if (before.isOnGround) run++
            if (before.isOnGround && !after.isOnGround) { runs += run; run = 0 }
        }
        return runs
    }

    private companion object {
        const val GROUND = 64.0
        val SEEDS = 1..10
    }
}
