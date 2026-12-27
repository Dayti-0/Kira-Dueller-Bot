package best.spaghetcodes.kira.bot.features

import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArrowDefenceTest {

    @Test
    fun `the bot charges an archer it can reach before the shot`() {
        assertTrue(ArrowDefence.canReachBeforeShot(distance = 8f, drawnMs = 0))
        assertTrue(ArrowDefence.canReachBeforeShot(distance = 6f, drawnMs = 700))
    }

    @Test
    fun `the bot does not charge an archer who will shoot first`() {
        assertFalse(ArrowDefence.canReachBeforeShot(distance = 14f, drawnMs = 0), "trop loin")
        assertFalse(ArrowDefence.canReachBeforeShot(distance = 8f, drawnMs = 700), "l'arc est presque bandé")
    }

    @Test
    fun `a body seen at an angle is wider than seen from the front`() {
        val front = IncomingArrow.halfWidth(directionX = 0.0, directionZ = 1.0)
        val diagonal = IncomingArrow.halfWidth(directionX = -sqrt(0.5), directionZ = sqrt(0.5))
        assertEquals(0.6, front, 1e-9)
        assertEquals(0.6 * sqrt(2.0), diagonal, 1e-9)
    }
}
