package best.spaghetcodes.kira.bot.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LavaMapTest {

    /** De la lave versée à ces places sur un terrain plat : elle s'étale de trois blocs. */
    private fun lava(vararg sources: Pair<Int, Int>, halfWidth: Int = 100) = LavaMap { x, z ->
        when {
            abs(x) > halfWidth -> Ground.WALL
            sources.any { (sourceX, sourceZ) -> abs(x - sourceX) + abs(z - sourceZ) <= 3 } -> Ground.LAVA
            else -> Ground.FREE
        }
    }

    private fun LavaMap.cross(leapCost: Double = 3.0) = path(0.5, -9.5, 0.5, 10.5) { leapCost }

    @Test
    fun `only lava on the way counts`() {
        assertFalse(lava(20 to 0).isLavaOnWay(0.5, -9.5, 0.5, 10.5, 0.0))
        assertTrue(lava(0 to 0).isLavaOnWay(0.5, -9.5, 0.5, 10.5, 0.0))
    }

    @Test
    fun `a margin also sees lava beside the way`() {
        val map = lava(5 to 0)
        assertFalse(map.isLavaOnWay(0.5, -9.5, 0.5, 10.5, 0.5))
        assertTrue(map.isLavaOnWay(0.5, -9.5, 0.5, 10.5, 1.5))
    }

    @Test
    fun `goes around two lava sources without ever stepping in lava`() {
        for (spacing in listOf(4, 5, 6, 7)) {
            val map = lava(-spacing / 2 to 0, spacing - spacing / 2 to 0)
            val path = map.cross(leapCost = 100.0)
            assertNotNull("espacement $spacing", path)
            assertTrue(path!!.all { it.leap == 0 && map.at(it.to.x, it.to.z) == Ground.FREE })
        }
    }

    @Test
    fun `goes around a small wall`() {
        val map = LavaMap { x, z -> if (z == 0 && abs(x) <= 3) Ground.WALL else Ground.FREE }
        assertTrue(map.isWallOnWay(0.5, -9.5, 0.5, 10.5, 0.0))
        assertFalse(map.isWallOnWay(6.5, -9.5, 6.5, 10.5, 0.0))
        val path = map.cross()
        assertNotNull(path)
        assertTrue(path!!.none { it.to.z == 0 && abs(it.to.x) <= 3 })
    }

    @Test
    fun `stops in sight of the goal instead of right behind the wall`() {
        val map = LavaMap { x, z -> if (z == 0 && abs(x) <= 3) Ground.WALL else Ground.FREE }
        assertTrue(map.path(0.5, -4.5, 0.5, 1.5) { 3.0 }!!.all { it.to.z < 0 })
        val path = map.path(0.5, -4.5, 0.5, 1.5, isInSight = true) { 3.0 }!!
        val end = path.last().to
        assertFalse(map.isWallOnWay(end.centerX, end.centerZ, 0.5, 1.5, -0.3))
    }

    @Test
    fun `finds no place in sight of a goal walled in`() {
        val map = LavaMap { x, z -> if (maxOf(abs(x), abs(z)) == 1) Ground.WALL else Ground.FREE }
        assertNull(map.path(0.5, -9.5, 0.5, 0.5, isInSight = true) { 3.0 })
        assertNotNull(map.path(0.5, -9.5, 0.5, 0.5) { 3.0 })
    }

    /** Une source d'eau sur du plat s'étale de sept blocs. */
    private fun water(halfWidth: Int) = LavaMap { x, z ->
        if (abs(x) > halfWidth) Ground.WALL else if (abs(x) + abs(z) <= 7) Ground.WATER else Ground.FREE
    }

    @Test
    fun `goes around water`() {
        val map = water(halfWidth = 100)
        assertTrue(map.isWaterOnWay(0.5, -9.5, 0.5, 10.5, 0.0))
        assertFalse(map.isWaterOnWay(9.5, -9.5, 9.5, 10.5, 0.0))
        assertTrue(map.isWaterOnWay(9.5, -9.5, 9.5, 10.5, 2.5))
        val path = map.cross()
        assertNotNull(path)
        // En la longeant, le corps déborderait dedans. Le départ et l'arrivée peuvent en être tout près
        assertTrue(path!!.none { step -> (-1..1).any { dx -> (-1..1).any { dz -> map.at(step.to.x + dx, step.to.z + dz) == Ground.WATER } } })
    }

    @Test
    fun `crosses water when nothing else is possible`() {
        assertNotNull(water(halfWidth = 3).cross())
    }

    @Test
    fun `under hooks, walks around a pond it would otherwise cut through`() {
        fun wet(waterCost: Double): Int {
            val pond = LavaMap(waterCost) { x, z -> if (abs(x) <= 9 && z in -1..1) Ground.WATER else Ground.FREE }
            return pond.path(0.5, -6.5, 0.5, 6.5) { 3.0 }!!.count { pond.at(it.to.x, it.to.z) == Ground.WATER }
        }
        assertTrue(wet(LavaMap.WATER_COST) > 0)
        assertEquals(0, wet(LavaMap.HOOKED_WATER_COST))
    }

    @Test
    fun `leaves water by the shortest way`() {
        val path = water(halfWidth = 100).path(4.5, 0.5, -15.5, 0.5) { 3.0 }
        assertNotNull(path)
        assertTrue(path!!.count { abs(it.to.x) + abs(it.to.z) <= 7 } <= 6)
    }

    @Test
    fun `between two walls, leaps where the two lavas barely touch`() {
        val path = lava(-3 to 0, 3 to 0, halfWidth = 5).cross()
        assertNotNull(path)
        val leap = path!!.single { it.leap > 0 }
        assertEquals(0, leap.from.x)
        assertEquals(0, leap.to.x)
        assertTrue(leap.from.z < 0 && leap.to.z > 0)
    }

    @Test
    fun `a one block gap between two lavas is too narrow to walk through`() {
        val map = lava(-4 to 0, 4 to 0)
        assertFalse(map.isLava(0, 0))
        assertEquals(Ground.LAVA, map.at(0, 0))
        assertEquals(Ground.FREE, map.at(0, 1))
    }

    @Test
    fun `finds nothing when the lava is too wide to leap`() {
        assertNull(lava(-2 to 0, 2 to 0, halfWidth = 4).cross())
    }

    @Test
    fun `steps follow one another`() {
        val path = lava(-3 to 0, 3 to 0).cross()!!
        assertEquals(LavaMap.Cell(0, -10), path.first().from)
        path.zipWithNext { a, b -> assertEquals(a.to, b.from) }
    }
}
