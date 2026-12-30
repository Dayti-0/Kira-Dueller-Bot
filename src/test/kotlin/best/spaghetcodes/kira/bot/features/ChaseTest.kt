package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.utils.Extensions.scale
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChaseTest {

    private val center = Vec3(200.0, 0.0, -50.0)

    private fun at(x: Double, z: Double) = center.addVector(x, 0.0, z)

    @Test
    fun `the bot goes straight at an opponent who is on its line`() {
        val direction = Chase.cutOff(at(0.0, 5.0), at(0.0, 30.0), center)
        assertTrue(abs(direction.xCoord) < 1e-3 && direction.zCoord > 0.999, "$direction")
    }

    @Test
    fun `it first gets back between the opponent and the center`() {
        // L'adversaire est à l'est, le bot au nord : aller tout droit laisserait le milieu libre
        val direction = Chase.cutOff(at(0.0, -20.0), at(30.0, 0.0), center)
        assertTrue(direction.zCoord > 0.95, "$direction")
    }

    @Test
    fun `an opponent as fast as the bot ends up caught`() {
        for (start in 0 until 360 step 40) {
            val distance = chase(start)
            assertTrue(distance < 4, "encore à $distance blocs en partant de $start degrés")
        }
    }

    @Test
    fun `a close opponent who stands or comes is charged, not dodged`() {
        assertTrue(Chase.isWithinReach(distance = 5f, leaving = 0.0))
        assertTrue(Chase.isWithinReach(distance = 4.2f, leaving = -0.2))
        assertFalse(Chase.isWithinReach(distance = 5f, leaving = 0.2), "il recule : il faut encore éviter sa canne")
        assertFalse(Chase.isWithinReach(distance = 7f, leaving = 0.0), "il ne peut pas encore frapper")
    }

    @Test
    fun `facing the opponent, the bot steers with the keys and barely turns its head`() {
        for (angle in -180..180 step 5) {
            val path = Chase.Path.at(angle.toFloat())
            assertTrue(abs(path.look) <= 20f, "$angle : le regard s'écarte de ${path.look} degrés")
            val keys = when (path.side) {
                Side.LEFT -> 45f
                Side.RIGHT -> -45f
                null -> 0f
            }
            // Jusqu'à 65°, le regard et les touches suffisent à suivre exactement le chemin voulu
            if (abs(angle) <= 65) assertTrue(abs(keys + path.look - angle) <= 3f, "$angle : part à ${keys + path.look}")
        }
    }

    /** Poursuit pendant 40 s quelqu'un qui court à la même vitesse le long des murs. Rend la plus petite distance. */
    private fun chase(start: Int): Double {
        val angle = Math.toRadians(start.toDouble())
        var bot = at(0.0, 0.0)
        var runner = at(12 * cos(angle), 12 * sin(angle))
        var closest = Double.MAX_VALUE
        repeat(800) {
            runner = clamp(runner.add(escape(runner, bot).scale(SPEED)))
            bot = clamp(bot.add(Chase.cutOff(bot, runner, center).scale(SPEED)))
            closest = minOf(closest, bot.distanceTo(runner))
        }
        return closest
    }

    /** La direction qui l'éloigne le plus, sans finir dans un mur. */
    private fun escape(runner: Vec3, bot: Vec3): Vec3 {
        val away = atan2(runner.zCoord - bot.zCoord, runner.xCoord - bot.xCoord)
        return (0 until 32).map { away + it * Math.PI / 16 }.map { Vec3(cos(it), 0.0, sin(it)) }
            .maxByOrNull { clamp(runner.add(it.scale(3.0))).distanceTo(bot) }!!
    }

    private fun clamp(place: Vec3): Vec3 = at(
        (place.xCoord - center.xCoord).coerceIn(-HALF_SIZE, HALF_SIZE), (place.zCoord - center.zCoord).coerceIn(-HALF_SIZE, HALF_SIZE)
    )

    private companion object {
        const val SPEED = 0.35
        const val HALF_SIZE = 30.0
    }
}
