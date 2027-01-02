package best.spaghetcodes.kira.bot.features

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Par où sortir d'un trou d'un double saut : le serveur lance le joueur là où il regarde.
 *
 * Ne dépend pas de Minecraft.
 *
 * @property floor le sol de ce tick
 * @property level hauteur du sol à retrouver
 */
class SpleefLeap(private val floor: SpleefFloor, private val level: Double) {

    /** Un joueur qui tombe, et son regard. */
    class Fall(
        val x: Double, val y: Double, val z: Double, val speedX: Double, val speedY: Double, val speedZ: Double, val yaw: Float, val pitch: Float
    ) {
        /** Là où il sera dans [ticks] ticks s'il ne touche à rien. */
        fun after(ticks: Int): Triple<Double, Double, Double> {
            val drift = (1 - AIR_DRAG.pow(ticks)) / (1 - AIR_DRAG)
            var fallen = y
            var speed = speedY
            repeat(ticks) {
                fallen += speed
                speed = (speed - GRAVITY) * FALL_DRAG
            }
            return Triple(x + speedX * drift, fallen, z + speedZ * drift)
        }
    }

    /** Un cap à prendre. Le saut part au plus tôt dans [ticks] ticks, le temps de s'y tourner et de lever les yeux. */
    class Way(val yaw: Float, val ticks: Int, val cost: Double)

    /**
     * Le meilleur cap : celui qui retombe là où il reste du sol, sans se tourner plus qu'il ne faut.
     *
     * @param turnSpeed degrés par tick
     * @param pressTicks ticks que prend le geste, même les yeux déjà en l'air
     * @param delay ticks avant que la réponse du serveur n'arrive
     */
    fun best(fall: Fall, turnSpeed: Float, pressTicks: Int, delay: Int): Way = (0 until HEADINGS).map { i ->
        val turn = SpleefWalk.wrap(360f * i / HEADINGS)
        val look = maxOf(abs(turn), fall.pitch - PITCHES.first()) / turnSpeed
        val ticks = maxOf(pressTicks, ceil(look).toInt() + CLICK_TICKS)
        val (x, y, z) = fall.after(ticks + delay)
        val yaw = fall.yaw + turn
        val room = PITCHES.maxOf { roomAfter(x, y, z, yaw, it) }
        Way(yaw, ticks, (FULL_ROOM - room) / FULL_ROOM * ROOM_COST + abs(turn) / 180 * TURN_COST)
    }.minByOrNull { it.cost }!!

    /**
     * Le regard qui fait ressortir, à ce cap. Le plus penché va le plus loin, mais, parti d'en dessous, il cognerait le
     * bord du sol : il faut alors sauter plus droit. Un peu de retard de plus ne doit pas suffire à l'y cogner.
     */
    fun pitch(fall: Fall, yaw: Float, delay: Int): Float {
        val starts = (delay + CLICK_TICKS).let { listOf(it, it + LATE_TICKS) }.map(fall::after)
        val rooms = PITCHES.associateWith { pitch -> starts.minOf { (x, y, z) -> roomAfter(x, y, z, yaw, pitch) } }
        if (rooms.values.all { it < 0 }) return PITCHES.last()
        return PITCHES.firstOrNull { rooms.getValue(it) >= ENOUGH_ROOM } ?: PITCHES.maxByOrNull { rooms.getValue(it) }!!
    }

    /** Ce qui reste de sol là où il retombera, ou -1 s'il se cogne avant d'être remonté. */
    private fun roomAfter(fromX: Double, fromY: Double, fromZ: Double, yaw: Float, pitch: Float): Int {
        val heading = Math.toRadians(yaw.toDouble())
        var pace = cos(Math.toRadians(pitch.toDouble())) * LAUNCH
        var up = -sin(Math.toRadians(pitch.toDouble())) * LAUNCH
        var x = fromX
        var y = fromY
        var z = fromZ
        repeat(MAX_FLIGHT_TICKS) {
            val wasAbove = y >= level
            val stepX = -sin(heading) * pace
            val stepZ = cos(heading) * pace
            y += up
            // Au-dessus du sol, un mur l'arrête sans le faire tomber : il glisse le long
            if (y < level || floor.isClear(x + stepX, y, z)) x += stepX
            if (y < level || floor.isClear(x, y, z + stepZ)) z += stepZ
            if (up < 0 && y < level) return if (wasAbove) floor.roomAround(x, level, z) else -1
            if (y < level && !floor.isClear(x, y, z)) return -1
            pace *= AIR_DRAG
            up = (up - GRAVITY) * FALL_DRAG
        }
        return -1
    }

    private companion object {
        /** De préférence loin, sinon de plus en plus droit. */
        val PITCHES = listOf(-60f, -75f, -89f)
        const val HEADINGS = 8

        /** L'élan supposé, en blocs par tick : il n'est publié nulle part. */
        const val LAUNCH = 1.6
        const val MAX_FLIGHT_TICKS = 70
        const val GRAVITY = 0.08
        const val FALL_DRAG = 0.98
        const val AIR_DRAG = 0.91

        /** Le serveur doit voir le regard en place avant le clic. */
        const val CLICK_TICKS = 2
        const val LATE_TICKS = 1

        const val FULL_ROOM = 25.0
        const val ENOUGH_ROOM = 9
        const val ROOM_COST = 10.0

        /** Se retourner fait tomber plus bas avant de sauter. */
        const val TURN_COST = 4.0
    }
}
