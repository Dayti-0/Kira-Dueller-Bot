package best.spaghetcodes.kira.utils

import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SafeZoneTest {

    /** Une bordure de quarante blocs centrée en (100, 0). */
    private fun zone(margin: Double = 2.5, size: Double = 40.0, shrinkPerMs: Double = 0.0) = SafeZone.inBorder(100.0, 0.0, size, shrinkPerMs, margin)

    @Test
    fun `it keeps the margin on every side`() {
        assertEquals(17.5, zone().inside(100.0, 0.0), 1e-9)
        assertEquals(0.0, zone().outside(117.5, -17.5), 1e-9)
        assertEquals(1.0, zone().outside(118.5, 0.0), 1e-9)
        assertEquals(sqrt(2.0), zone().outside(81.5, 18.5), 1e-9)
    }

    @Test
    fun `it is negative outside`() = assertEquals(-2.5, zone().inside(100.0, 20.0), 1e-9)

    @Test
    fun `the room stops at the edge ahead`() {
        assertEquals(7.5, zone().room(110.0, 0.0, 1.0, 0.0), 1e-9)
        assertEquals(27.5, zone().room(110.0, 0.0, -1.0, 0.0), 1e-9)
        val diagonal = 1 / sqrt(2.0)
        assertEquals(7.5 * sqrt(2.0), zone().room(110.0, 0.0, diagonal, diagonal), 1e-9)
    }

    @Test
    fun `from outside, only the ways that go further are closed`() {
        assertEquals(0.0, zone().room(119.0, 0.0, 1.0, 0.0), 1e-9)
        assertEquals(36.5, zone().room(119.0, 0.0, -1.0, 0.0), 1e-9)
        assertEquals(17.5, zone().room(119.0, 0.0, 0.0, 1.0), 1e-9)
    }

    @Test
    fun `a shrinking border is seen where it will be`() {
        // Deux blocs de large perdus par seconde : un de chaque côté, et deux secondes d'avance
        assertEquals(15.5, zone(shrinkPerMs = 0.002).inside(100.0, 0.0), 1e-9)
    }

    @Test
    fun `a tiny border still leaves room to move`() {
        assertEquals(2.0, zone(size = 6.0).inside(100.0, 0.0), 1e-9)
        assertEquals(0.0, zone(size = 1.0, shrinkPerMs = 0.01).inside(100.0, 0.0), 1e-9)
    }

    @Test
    fun `the usual border is never near`() = assertTrue(SafeZone.inBorder(0.0, 0.0, 6.0E7, 0.0, 2.5).inside(5000.0, -5000.0) > 1e6)
}
