package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Walk
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class SpleefTest {

    /** Un étage de TNT de hauteur 66, avec les seuls blocs voulus. */
    private fun floor(isSolid: (x: Int, z: Int) -> Boolean = { _, _ -> true }) = SpleefFloor { x, y, z -> y == 65 && abs(x) < 20 && abs(z) < 20 && isSolid(x, z) }

    private fun standing(x: Double, z: Double) = SpleefShot.Seen(x, TOP, z, 0.0, 0.0, 0.0, isOnGround = true)

    // --- Le sol

    @Test
    fun `a block holds a player until the arrow takes it`() {
        val floor = floor()
        floor.doom(3.0, TOP, 3.0, ticks = 5)

        assertEquals(TOP, floor.under(3.0, TOP, 3.0, ticks = 4))
        assertEquals(SpleefFloor.NOTHING, floor.under(3.0, TOP, 3.0, ticks = 5))
    }

    @Test
    fun `a player already below the top of a block does not climb back on it`() {
        assertEquals(TOP, floor().under(0.5, TOP + 1.2, 0.5))
        assertEquals(SpleefFloor.NOTHING, floor().under(0.5, TOP - 0.1, 0.5))
    }

    @Test
    fun `from the top of a double jump, the floor left behind still counts`() {
        val read = { _: Int, y: Int, _: Int -> y == 65 }

        assertEquals(SpleefFloor.NOTHING, SpleefFloor(read = read).under(0.5, TOP + 18, 0.5))
        assertEquals(TOP, SpleefFloor(level = TOP, read = read).under(0.5, TOP + 18, 0.5))
    }

    @Test
    fun `an arrow in a corner takes four blocks`() {
        assertEquals(4, floor().hitBy(2.0, TOP, 2.0))
        assertEquals(1, floor().hitBy(2.5, TOP, 2.5))
    }

    @Test
    fun `there is no room for a player right under a block`() {
        assertTrue(floor().isClear(0.5, TOP, 0.5))
        assertFalse(floor().isClear(0.5, TOP - 2.5, 0.5))
        assertTrue(floor { x, _ -> x != 0 }.isClear(0.5, TOP - 2.5, 0.5))
    }

    // --- Viser

    @Test
    fun `the arrow lands where it is aimed`() {
        for (draw in listOf(5, 8, 12, 20)) for (distance in listOf(3.0, 6.0, 9.0)) {
            val angles = SpleefShot.towards(0.5, TOP + EYES, 0.5, 2.0, TOP, distance, draw) ?: continue
            val impact = assertNotNull(SpleefShot.impactOf(0.5, TOP + EYES, 0.5, angles.yaw, angles.pitch, draw, floor()))

            assertTrue(hypot(impact.x - 2.0, impact.z - distance) < 0.35, "bandé $draw ticks, à $distance blocs : ${impact.x} ${impact.z}")
        }
    }

    @Test
    fun `it aims at the four blocks under a still opponent`() {
        val shot = assertNotNull(SpleefShot.best(0.5, TOP + EYES, 0.5, standing(2.1, 9.9), floor(), drawn = 0, delay = 4))

        assertEquals(2.0 to 10.0, shot.x to shot.z)
    }

    @Test
    fun `it aims ahead of a runner`() {
        val runner = SpleefShot.Seen(0.5, TOP, 10.5, 0.28, 0.0, 0.0, isOnGround = true)

        val shot = assertNotNull(SpleefShot.best(0.5, TOP + EYES, 0.5, runner, floor(), drawn = 0, delay = 4))

        assertTrue(shot.x > 2.5, "${shot.x}")
    }

    @Test
    fun `there is nothing to aim at under someone who falls into the void`() {
        val falling = SpleefShot.Seen(0.5, TOP - 1, 10.5, 0.0, -0.6, 0.0, isOnGround = false)

        assertNull(SpleefShot.best(0.5, TOP + EYES, 0.5, falling, floor { _, z -> z < 5 }, drawn = 0, delay = 4))
    }

    @Test
    fun `a bow held too long still shoots`() {
        assertNotNull(SpleefShot.best(0.5, TOP + EYES, 0.5, standing(0.5, 15.5), floor(), drawn = 60, delay = 4))
    }

    // --- Courir

    private fun walk(x: Double, y: Double, z: Double, motionY: Double = 0.0) = Walk(x, y, z, TOP, motionY = motionY)

    private fun best(start: Walk, floor: SpleefFloor, bowTicks: Int = 0) =
        SpleefWalk(fightDistance = 9.0).best(start, floor, 0.5, 12.5, whim = 0.0, mayTurn = true, bowTicks = bowTicks, level = TOP)

    @Test
    fun `it never walks into a hole when there is floor elsewhere`() {
        val floor = floor { x, z -> z < 1 && x > -6 }

        assertNull(best(walk(0.5, TOP, 0.0), floor).fallsIn)
    }

    @Test
    fun `it knows when nothing can stop the fall`() {
        assertNotNull(best(walk(0.5, TOP + 0.5, 0.5, motionY = -0.3), floor { x, z -> hypot(x.toDouble(), z.toDouble()) > 8 }).fallsIn)
    }

    @Test
    fun `falling anyway, it goes towards the nearest floor`() {
        // Le sol est derrière, à cinq blocs : trop loin pour y arriver
        val way = best(walk(0.5, TOP + 0.5, 0.5, motionY = -0.3), floor { _, z -> z < -5 })

        assertTrue(way.z < 0.5, "${way.z}")
    }

    @Test
    fun `a drawn bow costs more when the landing is far`() {
        val floor = floor { _, z -> z < -3 }
        val start = walk(0.5, TOP + 6, 0.5)

        assertTrue(best(start, floor, bowTicks = 40).cost > best(start, floor).cost)
    }

    // --- Les murs

    /** Le coin d'un vrai duel, vu de dessus, où Kira est resté onze secondes : du sol, des murs (`H`) et des trous. Il est au milieu. */
    private val corner = listOf(
        "....HHHHHHHH   ", ".....HHHHHHHH  ", ".....HHHHHHHH  ", "..... HHHHHHH  ", "..    .HHHHHHH ",
        "      .HHHHHHH ", "  ..  .HHHHHHH ", "........HHHHHHH", ". .    .HHHHHHH", "  .    .HHHHHHH",
        "  .    . HHHHHH", ".....  . HHHHHH", "..... ...HH....", "...  ....HH....", "...   ...HH...."
    )

    private val cornerFloor = SpleefFloor { x, y, z ->
        when (corner.getOrNull(z + 7)?.getOrNull(x + 7)) {
            '.' -> y == 65
            'H' -> y in 65..69
            else -> false
        }
    }

    @Test
    fun `there is no floor to use under a wall`() {
        // Deux rangées de sol, et trois sous un mur
        val floor = SpleefFloor { x, y, _ -> y == 65 || y in 66..68 && x > 0 }

        assertEquals(15, floor.roomAround(0.5, TOP, 0.5))
        assertEquals(2.5, floor.gapTo(3.0, TOP, 0.5), 1e-6)
    }

    @Test
    fun `it gets out of a corner instead of pushing on the walls`() {
        val walk = Walk(0.7, TOP, 0.3, TOP, yaw = 24f)
        val steps = SpleefWalk(fightDistance = 9.0)
        var last = -99
        for (tick in 1..60) {
            val way = steps.best(walk.copy(), cornerFloor, -6.0, 13.8, whim = 0.0, mayTurn = true, mayJump = tick - last >= 9, level = TOP)
            assertNull(way.fallsIn, "tick $tick, en ${walk.x} ${walk.z}")
            if (way.input.jumps && walk.isOnGround) last = tick
            val turn = way.yaw?.let { SpleefWalk.wrap(it - walk.yaw) } ?: 0f
            walk.yaw += turn.coerceIn(-28f, 28f)
            walk.fits = cornerFloor::isClear
            walk.ground = cornerFloor.under(walk.x, walk.y, walk.z)
            walk.step(if (abs(turn) > 28f) Walk.Input(0, 0, false) else way.input)
            if (hypot(walk.x - 0.7, walk.z - 0.3) > 3.5) return
        }
        fail("encore dans le coin au bout de trois secondes : ${walk.x} ${walk.z}")
    }

    @Test
    fun `a leap into a wall does not count as a way out`() {
        // Le seul sol libre est au nord ; au sud, il n'y en a que sous un mur
        val floor = SpleefFloor { _, y, z -> z !in -4..3 && y == 65 || z > 3 && y in 66..90 }

        assertTrue(abs(SpleefWalk.wrap(leap(floor, yaw = 0f).yaw - 180f)) <= 45f)
    }

    // --- Sortir d'un trou d'un double saut

    private fun leap(floor: SpleefFloor, yaw: Float, pitch: Float = 0f) =
        SpleefLeap(floor, TOP).best(SpleefLeap.Fall(0.5, TOP - 1, 0.5, 0.0, -0.5, 0.0, yaw, pitch), turnSpeed = 28f, pressTicks = 5, delay = 2)

    private val hole = floor { x, z -> hypot(x.toDouble(), z.toDouble()) > 6 }

    @Test
    fun `it keeps its course when there is floor ahead`() {
        val way = leap(hole, yaw = 30f)

        assertEquals(30f, way.yaw)
        assertEquals(5, way.ticks)
    }

    @Test
    fun `it turns rather than leap into the void`() {
        // Il regarde vers le sud, et il ne reste de sol qu'au nord
        val way = leap(floor { _, z -> z < -5 }, yaw = 0f)

        assertTrue(abs(SpleefWalk.wrap(way.yaw - 180f)) <= 45f, "${way.yaw}")
        assertTrue(way.ticks > 5)
    }

    @Test
    fun `it allows itself the time to look up again`() {
        // De 82 degrés vers le bas à 60 vers le haut, à 28 degrés par tick, plus le clic
        assertEquals(8, leap(hole, yaw = 30f, pitch = 82f).ticks)
    }

    @Test
    fun `from deep below, it leaps straighter to clear the edge`() {
        fun pitch(depth: Double) = SpleefLeap(hole, TOP).pitch(SpleefLeap.Fall(0.5, TOP - depth, 4.5, 0.0, -0.5, 0.0, 0f, 0f), yaw = 0f, delay = 1)

        assertEquals(-60f, pitch(-2.0))
        assertTrue(pitch(4.0) < -60f)
    }

    // --- Les coups, qui n'existent pas dans ce mode

    @Test
    fun `a left click never goes off within arm's reach of the opponent`() {
        fun couldPunch(x: Double, y: Double, z: Double) = SpleefShot.couldPunch(0.0, TOP + EYES, 0.0, SpleefShot.Seen(x, y, z, 0.0, 0.0, 0.0, isOnGround = false))

        assertTrue(couldPunch(0.0, TOP, 0.0))
        assertTrue(couldPunch(0.0, TOP, 3.4))
        assertTrue(couldPunch(-2.0, TOP + 1, 2.0))
        assertTrue(couldPunch(0.0, TOP + 4.5, 0.0), "juste au-dessus")
        assertFalse(couldPunch(0.0, TOP, 3.8))
        assertFalse(couldPunch(0.0, TOP + 6, 0.0))
        assertFalse(couldPunch(3.0, TOP, 3.0))
    }

    // --- Le retard du serveur

    @Test
    fun `it measures the delay of the server`() {
        val delay = ServerDelay()
        repeat(3) { shot ->
            val impact = SpleefShot.Impact(shot * 3 + 0.5, TOP, 0.5, ticks = 5.0)
            delay.onShot(impact)
            // La flèche met cinq ticks, et la nouvelle en met six de plus
            for (tick in 1..11) delay.tick(floor { x, _ -> tick < 11 || x != shot * 3 })
        }

        assertEquals(6, delay.ticks)
    }

    private companion object {
        const val TOP = 66.0
        const val EYES = 1.62
    }
}
