package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.gametest.Fighter.Point
import java.util.Random
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * La façon de refuser le contact : courir à l'opposé puis le long des murs, ou reculer en lançant sa canne.
 *
 * Comme [Fighter], il voit l'autre avec du retard, et rien ici ne dépend de Minecraft.
 *
 * @param room blocs libres depuis un endroit, dans une direction en radians
 */
class Evader(private val random: Random, private val room: (from: Point, heading: Double) -> Double) {

    var yaw = 180f
        private set
    var pitch = 0f
        private set

    /** Touches enfoncées, comptées depuis son regard. */
    var forward = 0f
        private set
    var strafe = 0f
        private set

    /** Vrai pendant le tick où il lance sa canne. */
    var isCasting = false
        private set

    private val places = ArrayDeque<Point>()
    private var heading = 0.0
    private var castIn = 0

    /** Court droit devant lui, là où il restera le plus loin de [chaser]. */
    fun run(me: Point, chaser: Point) {
        see(chaser)
        heading = escape(me)
        yaw = toYaw(heading)
        forward = 1f
        strafe = 0f
    }

    /** Recule face à [chaser] pour le garder à bonne distance, et lance sa canne dès que possible. */
    fun kite(me: Point, chaser: Point) {
        see(chaser)
        val distance = hypot(chaser.x - me.x, chaser.z - me.z)
        aimHook(me, distance)
        heading = escape(me)
        val turn = heading - Math.toRadians(yaw + 90.0)
        when {
            distance < NEAR -> {
                forward = cos(turn).roundToInt().toFloat()
                strafe = -sin(turn).roundToInt().toFloat()
            }
            distance < FAR -> { forward = 0f; strafe = 0f }
            else -> { forward = 1f; strafe = 0f }
        }
        isCasting = distance < FAR && --castIn <= 0
        if (isCasting) castIn = 10 + random.nextInt(4)
    }

    private fun see(chaser: Point) {
        places.addLast(chaser)
        if (places.size > DELAY_TICKS) places.removeFirst()
    }

    /** L'opposé de l'autre s'il y a de la place, sinon le côté le plus dégagé. Hésiter le ferait rattraper. */
    private fun escape(me: Point): Double {
        val shown = places.first()
        val away = atan2(me.z - shown.z, me.x - shown.x)
        return (0 until DIRECTIONS).map { away + it * 2 * PI / DIRECTIONS }.maxByOrNull {
            val space = room(me, it)
            if (space < 2) -99.0 else 6 * cos(it - away) + minOf(space, 8.0) + 2 * cos(it - heading)
        } ?: away
    }

    /** Vise là où l'autre sera quand l'hameçon arrivera, s'il ne change pas de direction. */
    private fun aimHook(me: Point, distance: Double) {
        val old = places.first()
        val next = places[minOf(2, places.size - 1)]
        val ticks = DELAY_TICKS / 2 + 3 + distance / HOOK_SPEED
        val x = old.x + (next.x - old.x) / 2 * ticks - me.x
        val z = old.z + (next.z - old.z) / 2 * ticks - me.z
        yaw = toYaw(atan2(z, x)) + random.nextGaussian().toFloat()
        val drop = HOOK_DROP * distance * distance
        pitch = -Math.toDegrees(atan2(old.y - me.y + CHEST_BELOW_EYES + drop, distance)).toFloat() + random.nextGaussian().toFloat()
    }

    private fun toYaw(angle: Double) = Math.toDegrees(angle).toFloat() - 90f

    private companion object {
        /** Retard entre ce que fait l'autre et ce à quoi il réagit. */
        const val DELAY_TICKS = 6
        const val DIRECTIONS = 16

        /** Distances entre lesquelles il veut garder l'autre. */
        const val NEAR = 7.5
        const val FAR = 9.5

        /** Vitesse moyenne d'un hameçon et chute à compenser, d'après les règles du jeu. */
        const val HOOK_SPEED = 1.35
        const val HOOK_DROP = 0.012
        const val CHEST_BELOW_EYES = -0.6
    }
}
