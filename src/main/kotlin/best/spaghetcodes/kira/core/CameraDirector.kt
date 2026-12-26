package best.spaghetcodes.kira.core

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Un endroit du monde, ou une direction, en blocs. */
data class Point(val x: Double, val y: Double, val z: Double) {
    val length: Double get() = sqrt(this dot this)

    operator fun plus(other: Point) = Point(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Point) = Point(x - other.x, y - other.y, z - other.z)
    operator fun times(factor: Double) = Point(x * factor, y * factor, z * factor)
    infix fun dot(other: Point) = x * other.x + y * other.y + z * other.z
    fun up(height: Double) = copy(y = y + height)
}

/** Où est la caméra, et où elle regarde. Les angles sont ceux du jeu : 0 vers les z croissants, positif vers le bas. */
class View(val position: Point, val yaw: Double, val pitch: Double) {
    private val sinYaw = sin(Math.toRadians(yaw))
    private val cosYaw = cos(Math.toRadians(yaw))
    private val sinPitch = sin(Math.toRadians(pitch))
    private val cosPitch = cos(Math.toRadians(pitch))

    private val right = Point(-cosYaw, 0.0, -sinYaw)
    private val top = Point(-sinYaw * sinPitch, cosPitch, cosYaw * sinPitch)
    private val look = Point(-sinYaw * cosPitch, -sinPitch, cosYaw * cosPitch)

    /** [point] vu d'ici : x vers la droite de l'image, y vers le haut, z en s'éloignant. */
    fun see(point: Point): Point = (point - position).let { Point(it dot right, it dot top, it dot look) }

    /** Glisse de [x] blocs vers la droite de l'image, de [y] vers le haut et de [z] vers l'avant, sans tourner. */
    fun moved(x: Double, y: Double, z: Double) = View(position + right * x + top * y + look * z, yaw, pitch)

    fun at(position: Point) = View(position, yaw, pitch)
}

/**
 * Le cadreur de la caméra cinématique : décide, image après image, d'où elle filme.
 *
 * Elle tourne lentement autour du combat, assez haut pour qu'un joueur ne cache pas l'autre, et recule autant qu'il
 * faut pour les garder tous les deux dans l'image. Un adversaire lointain est filmé par-dessus l'épaule du joueur.
 * Chaque mouvement est amorti.
 *
 * Il ne connaît pas Minecraft : on lui dit où sont les joueurs, et [isSolid] s'il y a un bloc à un endroit donné.
 */
class CameraDirector(private val isSolid: (Point) -> Boolean) {

    class Actor(val feet: Point, height: Double) {
        val middle = feet.up(height / 2)
        val head = feet.up(height)
    }

    /** Largeur de l'image divisée par sa hauteur. */
    var aspect = 16.0 / 9

    /** Plus grand que 1 pour filmer de plus loin. */
    var distanceScale = 1.0

    // Ce que la caméra regarde, et la vitesse à laquelle cela se déplace
    private val focusX = Glide()
    private val focusY = Glide()
    private val focusZ = Glide()
    private val speedX = Glide()
    private val speedZ = Glide()

    private val yaw = Glide()
    private val pitch = Glide()
    private val distance = Glide()

    /** Part du recul que les murs permettent, de 0 à 1. */
    private val room = Glide()

    /** L'angle que [yaw] et [pitch] rejoignent. */
    private var aimYaw = 0.0
    private var aimPitch = PITCH

    /** Sens dans lequel la caméra tourne : 1 ou -1. */
    private var turn = 1.0

    /** Monte quand le joueur approche du bord de l'image : la caméra le suit alors de plus près. */
    private var haste = 1.0

    private var lastFeet: Point? = null
    private var lastTarget = Point(0.0, 0.0, 0.0)
    private var untilChoice = 0.0
    private var hiddenFor = 0.0
    private var untilCut = 0.0

    /** Vrai si un mur plaque la caméra contre le joueur, ou le cache. */
    private var isCramped = false

    /** Dans les bords de cette part de l'image, mesurée à un bloc de la caméra, tout le monde est bien visible. */
    private val frameTop = tan(Math.toRadians(FIELD_OF_VIEW / 2)) * SAFE_PART
    private val frameSide get() = frameTop * aspect

    /** Hauteur du milieu de cette part, un peu au-dessus de celui de l'image : le bas est pris par la barre d'objets. */
    private val frameMiddle = tan(Math.toRadians(FIELD_OF_VIEW / 2)) * LIFT

    /** Oublie tout : la prochaine image commence dans le dos du joueur, puis la caméra recule. */
    fun restart() {
        lastFeet = null
    }

    /**
     * L'image suivante, [seconds] secondes après la précédente.
     *
     * @param lookYaw direction du regard du joueur, pour savoir où est son dos
     */
    fun film(player: Actor, opponent: Actor?, lookYaw: Double, seconds: Double): View {
        val dt = seconds.coerceIn(0.0, LONGEST_STEP)
        val target = focusOn(player, opponent)
        if (hasTeleported(player, seconds)) startBehind(target, if (opponent == null) lookYaw else overShoulder(lookYaw, player, opponent))
        lastFeet = player.feet

        follow(target, dt)
        aimYaw += turn * ORBIT_SPEED * dt
        untilCut -= dt
        untilChoice -= dt
        if (untilChoice <= 0) {
            untilChoice = CHOICE_EVERY
            chooseAngle(player, opponent, target)
        }
        yaw.follow(aimYaw, YAW_SECONDS, dt, YAW_SPEED)
        pitch.follow(aimPitch, YAW_SECONDS, dt, YAW_SPEED)

        val view = shoot(player, opponent, dt)
        return if (isCramped && untilCut <= 0 && cut(player, opponent, target)) shoot(player, opponent, 0.0) else view
    }

    private fun shoot(player: Actor, opponent: Actor?, dt: Double): View {
        val atFocus = View(Point(focusX.value, focusY.value, focusZ.value), yaw.value, pitch.value)
        val wanted = distanceFor(player, opponent, atFocus)
        distance.follow(wanted, if (wanted > distance.value) AWAY_SECONDS else CLOSER_SECONDS, dt)
        return outOfWalls(player, keepInFrame(player, opponent, atFocus.backed(distance.value)), dt)
    }

    /** Recule de [distance] blocs ce qui est au milieu de la part visible. */
    private fun View.backed(distance: Double) = moved(0.0, -frameMiddle * distance, -distance)

    /** Le jeu fait glisser un joueur téléporté jusqu'à sa nouvelle place, en un vingtième de seconde. */
    private fun hasTeleported(player: Actor, seconds: Double): Boolean {
        val move = (player.feet - (lastFeet ?: return true)).length
        return move > TELEPORT || move > 0.5 + TELEPORT_SPEED * seconds
    }

    private fun startBehind(target: Point, angle: Double) {
        jumpTo(target)
        speedX.set(0.0)
        speedZ.set(0.0)
        yaw.set(angle)
        pitch.set(PITCH)
        distance.set(START_DISTANCE)
        room.set(1.0)
        aimYaw = angle
        haste = 1.0
        lastTarget = target
        untilChoice = 0.0
        untilCut = 0.0
        hiddenFor = 0.0
        isCramped = false
    }

    private fun jumpTo(target: Point) {
        focusX.set(target.x)
        focusY.set(target.y)
        focusZ.set(target.z)
    }

    /** Entre les deux joueurs, sans trop s'éloigner du nôtre. */
    private fun focusOn(player: Actor, opponent: Actor?): Point {
        if (opponent == null) return player.middle
        val gap = opponent.middle - player.middle
        val part = minOf(0.5, REACH / maxOf(hypot(gap.x, gap.z), 0.01))
        val rise = (gap.y / 2).coerceIn(-HIGHEST_RISE, HIGHEST_RISE)
        return player.middle + Point(gap.x * part, rise, gap.z * part)
    }

    private fun follow(target: Point, dt: Double) {
        if (dt > 0) {
            speedX.follow(((target.x - lastTarget.x) / dt).coerceIn(-FASTEST, FASTEST), SPEED_SECONDS, dt)
            speedZ.follow(((target.z - lastTarget.z) / dt).coerceIn(-FASTEST, FASTEST), SPEED_SECONDS, dt)
        }
        lastTarget = target
        // Viser un peu devant compense une partie du retard pris sur un joueur qui court
        focusX.follow(target.x + speedX.value * LOOK_AHEAD, FOCUS_SECONDS / haste, dt)
        focusY.follow(target.y, HEIGHT_SECONDS / haste, dt)
        focusZ.follow(target.z + speedZ.value * LOOK_AHEAD, FOCUS_SECONDS / haste, dt)
    }

    /** Le recul qu'il faut pour que chacun tienne dans l'image, sans que personne ne soit trop près. */
    private fun distanceFor(player: Actor, opponent: Actor?, atFocus: View): Double {
        val nearest = (if (opponent == null) SOLO_DISTANCE else DUEL_DISTANCE) * distanceScale
        return listOfNotNull(player, opponent).flatMap { listOf(it.feet, it.head) }.maxOf {
            val seen = atFocus.see(it)
            maxOf(nearest, abs(seen.x) / frameSide, abs(seen.y) / frameTop) - seen.z
        }.coerceAtMost(FARTHEST * distanceScale)
    }

    /** Une façon de filmer : son angle, la place qu'elle laisse à la caméra, en blocs, et ce qu'on peut lui reprocher. */
    private class Shot(val yaw: Double, val pitch: Double, val room: Double, val flaws: Double)

    private fun shotFrom(yaw: Double, pitch: Double, player: Actor, opponent: Actor?, target: Point): Shot {
        // Là où ils seront dans un instant : la caméra met du temps à tourner
        val ahead = Point(speedX.value, 0.0, speedZ.value) * LOOK_AHEAD
        val away = maxOf(distance.value, SOLO_DISTANCE)
        val camera = View(target + ahead, yaw, pitch).backed(away).position
        val clear = clearShare(player.head + ahead, camera)
        var flaws = 3 * (1 - clear) + abs(pitch - PITCH) / 60
        if (opponent != null) {
            if (gapBetween(player, opponent) < NEAR_FIGHT) flaws += 1 - clearShare(opponent.head + ahead, camera)
            flaws += abs(overShoulder(yaw, player, opponent) - yaw) / 90
        }
        return Shot(yaw, pitch, clear * (camera - player.head - ahead).length, flaws)
    }

    /** Des façons de filmer, tout autour des joueurs. */
    private fun shots(player: Actor, opponent: Actor?, target: Point) =
        PITCHES.flatMap { pitch -> (-9..9).map { shotFrom(yaw.value + it * 20, pitch, player, opponent, target) } }

    /** Tourne vers l'angle d'où l'on voit bien les deux joueurs, en bougeant le moins possible. */
    private fun chooseAngle(player: Actor, opponent: Actor?, target: Point) {
        val aimed = aimYaw
        if (opponent != null) aimYaw = overShoulder(aimYaw, player, opponent)
        aimPitch = PITCH
        if (shotFrom(aimYaw, aimPitch, player, opponent, target).flaws > 0.05) {
            val best = shots(player, opponent, target).minByOrNull { it.flaws + abs(it.yaw - yaw.value) / 180 }!!
            aimYaw = best.yaw
            aimPitch = best.pitch
        }
        if (aimYaw != aimed) turn = sign(aimYaw - aimed)
    }

    /** Change de plan d'un coup, s'il y en a un bon : mieux vaut cela que filmer le joueur de trop près. */
    private fun cut(player: Actor, opponent: Actor?, target: Point): Boolean {
        val best = shots(player, opponent, target).filter { it.room > GOOD_ROOM }.minByOrNull { it.flaws + abs(it.yaw - yaw.value) / 360 }
        untilCut = if (best == null) CHOICE_EVERY else CUT_EVERY
        if (best == null) return false
        aimYaw = best.yaw
        aimPitch = best.pitch
        yaw.set(aimYaw)
        pitch.set(aimPitch)
        jumpTo(target)
        distance.set(distanceFor(player, opponent, View(target, aimYaw, aimPitch)))
        room.set(1.0)
        hiddenFor = 0.0
        return true
    }

    /**
     * L'angle le plus proche de [yaw] d'où l'on voit bien deux joueurs éloignés : dans le dos du nôtre, un peu décalé.
     * Plus ils sont loin l'un de l'autre, moins on peut les filmer de côté sans trop reculer.
     */
    private fun overShoulder(yaw: Double, player: Actor, opponent: Actor): Double {
        val gap = opponent.feet - player.feet
        val length = hypot(gap.x, gap.z)
        val beyond = maxOf(length - REACH, length / 2)
        val slack = FARTHEST * distanceScale / maxOf(beyond, 0.01) / sqrt(1 + 1 / (frameSide * frameSide))
        val widest = if (slack >= 1) 180.0 else Math.toDegrees(atan(frameSide) + asin(slack))
        val narrowest = minOf(NARROWEST * ((length - 5) / 4).coerceIn(0.0, 1.0), widest / 2)

        // 0 dans le dos du joueur, face à l'adversaire
        val side = Math.IEEEremainder(yaw - Math.toDegrees(atan2(-gap.x, gap.z)), 360.0)
        val good = abs(side).coerceIn(narrowest, widest)
        return yaw + (if (side < 0) -good else good) - side
    }

    /** Le joueur ne sort jamais de l'image, même projeté d'un coup : le jeu ne dessine que les alentours de ce qu'il voit. */
    private fun keepInFrame(player: Actor, opponent: Actor?, view: View): View {
        val place = placeOf(player, view)
        val others = opponent?.takeIf { gapBetween(player, it) < NEAR_FIGHT }?.let { placeOf(it, view).strain } ?: 0.0
        haste = maxOf(place.strain, others).coerceIn(1.0, EDGE).let { it * it }
        if (place.strain <= EDGE) return view
        val moved = view.moved(place.excessX * frameSide, place.excessY * frameTop, 0.0)
        val move = moved.position - view.position
        focusX.value += move.x
        focusY.value += move.y
        focusZ.value += move.z
        return moved
    }

    /** Où quelqu'un est dans l'image. De -1 à 1, il est dans la part où l'on voit bien. */
    private class Place(val x: Double, val bottom: Double, val top: Double, private val depth: Double) {
        val strain = maxOf(abs(x), -bottom, top)
        val excessX = (x - x.coerceIn(-EDGE, EDGE)) * depth
        val excessY = (minOf(bottom + EDGE, 0.0) + maxOf(top - EDGE, 0.0)) * depth
    }

    private fun placeOf(actor: Actor, view: View): Place {
        fun height(point: Point) = view.see(point).let { (it.y / maxOf(it.z, 1.0) - frameMiddle) / frameTop }
        val middle = view.see(actor.middle)
        val depth = maxOf(middle.z, 1.0)
        return Place(middle.x / depth / frameSide, height(actor.feet), height(actor.head), depth)
    }

    /**
     * Rapproche la caméra de la tête du joueur s'il y a un mur entre les deux, puis la laisse repartir doucement. Un
     * arbre qui ne fait que passer devant elle ne la dérange pas.
     */
    private fun outOfWalls(player: Actor, view: View, dt: Double): View {
        val way = view.position - player.head
        val clear = LENS.minOf { (x, y) -> clearShare(player.head, view.moved(x, y, 0.0).position) }
        val isTooClose = clear * way.length < TOO_CLOSE
        if (clear >= room.value) {
            hiddenFor = 0.0
            room.follow(clear, ROOM_SECONDS, dt)
        } else {
            hiddenFor += dt
            // Collée au joueur, elle ne montrerait plus rien : elle attend plus longtemps
            val isPassing = (room.value - clear) * way.length > 1 && hiddenFor < if (isTooClose) LONG_PATIENCE else PATIENCE
            if (!isPassing || isSolid(player.head + way * room.value)) room.set(clear)
        }
        isCramped = room.value * way.length < TOO_CLOSE || isTooClose && hiddenFor > PATIENCE
        return view.at(player.head + way * room.value)
    }

    /** Part du chemin libre de [head] à [camera], de 0 à 1, en gardant un peu de marge avant le mur. */
    private fun clearShare(head: Point, camera: Point): Double {
        val length = maxOf((camera - head).length, 0.01)
        val way = (camera - head) * ((length + WALL_MARGIN) / length)
        val steps = ceil((length + WALL_MARGIN) / STEP).toInt()
        val hit = (1..steps).firstOrNull { isSolid(head + way * (it.toDouble() / steps)) } ?: return 1.0
        // Cherche ensuite la face du bloc, pour que la caméra n'avance pas par à-coups
        var open = (hit - 1.0) / steps
        var shut = hit.toDouble() / steps
        repeat(6) {
            val middle = (open + shut) / 2
            if (isSolid(head + way * middle)) shut = middle else open = middle
        }
        return ((open * (length + WALL_MARGIN) - WALL_MARGIN) / length).coerceIn(0.0, 1.0)
    }

    companion object {
        /** Angle de vue de haut en bas, en degrés. Il ne change jamais : celui du jeu bouge à chaque course. */
        const val FIELD_OF_VIEW = 50.0

        private const val SAFE_PART = 0.62
        private const val EDGE = 1.4
        private const val LIFT = 0.12

        // Distances, en blocs
        private const val SOLO_DISTANCE = 5.2
        private const val DUEL_DISTANCE = 6.0
        private const val FARTHEST = 10.0
        private const val START_DISTANCE = 3.5
        private const val TOO_CLOSE = 2.0
        private const val GOOD_ROOM = 3.0
        private const val REACH = 3.5
        private const val HIGHEST_RISE = 1.5
        private const val NEAR_FIGHT = 12.0
        private const val TELEPORT = 8.0
        private const val TELEPORT_SPEED = 70.0
        private const val WALL_MARGIN = 0.3
        private const val STEP = 0.25
        private val LENS = listOf(0.0 to 0.0, 0.15 to 0.15, 0.15 to -0.15, -0.15 to 0.15, -0.15 to -0.15)

        // Angles, en degrés
        private const val PITCH = 17.0
        private val PITCHES = listOf(PITCH, 5.0, 34.0, 55.0)
        private const val NARROWEST = 35.0
        private const val ORBIT_SPEED = 7.0
        private const val YAW_SPEED = 45.0

        // Durées, en secondes : plus c'est long, plus le mouvement est doux
        private const val FOCUS_SECONDS = 0.7
        private const val HEIGHT_SECONDS = 0.8
        private const val SPEED_SECONDS = 0.3
        private const val YAW_SECONDS = 1.2
        private const val AWAY_SECONDS = 0.6
        private const val CLOSER_SECONDS = 1.4
        private const val ROOM_SECONDS = 0.9
        private const val LOOK_AHEAD = 0.3
        private const val PATIENCE = 0.3
        private const val LONG_PATIENCE = 1.5
        private const val CUT_EVERY = 1.0
        private const val CHOICE_EVERY = 0.05
        private const val LONGEST_STEP = 0.1

        /** Vitesse d'un joueur projeté, en blocs par seconde. Au-delà, la caméra a changé de sujet. */
        private const val FASTEST = 10.0

        private fun gapBetween(player: Actor, opponent: Actor) = (opponent.feet - player.feet).length
    }
}

/** Une valeur qui rejoint sa cible en douceur, sans la dépasser, à la même allure quel que soit le nombre d'images par seconde. */
private class Glide {
    var value = 0.0
    private var speed = 0.0

    fun set(value: Double) {
        this.value = value
        speed = 0.0
    }

    /** [seconds] est à peu près le retard pris sur une cible qui avance. */
    fun follow(target: Double, seconds: Double, dt: Double, fastest: Double = Double.MAX_VALUE) {
        val pull = 2 / seconds
        val gap = (value - target).coerceIn(-fastest * seconds, fastest * seconds)
        val goal = value - gap
        val push = (speed + pull * gap) * dt
        val fade = exp(-pull * dt)
        value = goal + (gap + push) * fade
        speed = (speed - pull * push) * fade
    }
}
