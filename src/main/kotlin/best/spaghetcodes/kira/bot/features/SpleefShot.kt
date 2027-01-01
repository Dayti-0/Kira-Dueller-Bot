package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.ArrowFlight
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Où tirer pour faire tomber l'adversaire : sous ses pieds, là où il sera quand la flèche arrivera.
 *
 * Une flèche enlève tous les blocs qu'elle touche. Plantée au coin de quatre blocs, elle les enlève tous les quatre :
 * c'est là que Kira vise. Ne dépend pas de Minecraft.
 */
object SpleefShot {

    /** Un joueur tel qu'on le voit : place, déplacement pendant le dernier tick, et s'il touche le sol. */
    class Seen(
        val x: Double, val y: Double, val z: Double, val speedX: Double, val speedY: Double, val speedZ: Double, val isOnGround: Boolean
    )

    /** Là où il sera dans [ticks] ticks. [isLanding] : il retombe là, et ne peut presque plus rien y changer. */
    class Place(val x: Double, val z: Double, val top: Double, val ticks: Int, val isLanding: Boolean)

    /** Un tir : l'arc bandé pendant [draw] ticks, et la flèche au sol [flight] ticks après être partie. */
    class Shot(
        val x: Double, val top: Double, val z: Double, val draw: Int, val flight: Double, val yaw: Float, val pitch: Float, val value: Double
    )

    /** L'endroit où une flèche se plante, et dans combien de ticks. */
    class Impact(val x: Double, val top: Double, val z: Double, val ticks: Double)

    /** Vitesse d'une flèche, en blocs par tick, pour un arc bandé pendant [draw] ticks. Nulle s'il l'est trop peu. */
    fun speedOf(draw: Int): Double {
        val charge = draw / 20.0
        val power = (charge * charge + charge * 2) / 3
        return if (power < 0.1) 0.0 else 3.0 * power.coerceAtMost(1.0)
    }

    /** Où sera [seen] dans [ticks] ticks s'il garde son élan. Null s'il tombe dans le vide avant. */
    fun foresee(seen: Seen, floor: SpleefFloor, ticks: Int): Place? {
        var x = seen.x
        var y = seen.y
        var z = seen.z
        var speedY = seen.speedY
        var isFlying = !seen.isOnGround
        var top = floor.under(x, y, z)
        for (tick in 1..MAX_TICKS) {
            // Il change de direction de temps en temps : plus on regarde loin, moins son élan compte
            val pace = if (isFlying || tick < STEADY_TICKS) 1.0 else LATER_PACE
            x += seen.speedX * pace
            z += seen.speedZ * pace
            if (isFlying) {
                speedY = (speedY - GRAVITY) * FALL_DRAG
                val ground = floor.under(x, y, z)
                y += speedY
                if (ground == SpleefFloor.NOTHING && top != SpleefFloor.NOTHING && y < top - GONE) return null
                if (ground != SpleefFloor.NOTHING) top = ground
                if (ground != SpleefFloor.NOTHING && y <= ground) {
                    y = ground
                    isFlying = false
                    if (tick >= ticks) return Place(x, z, ground, tick, isLanding = true)
                }
            } else {
                val ground = floor.under(x, y, z)
                if (ground != SpleefFloor.NOTHING) top = ground
            }
            if (tick >= ticks && !isFlying) return Place(x, z, top, tick, isLanding = false)
        }
        return null
    }

    /**
     * Le meilleur tir depuis les yeux ([eyeX], [eyeY], [eyeZ]), ou null s'il n'y en a pas.
     *
     * @param drawn ticks depuis lesquels l'arc est déjà bandé
     * @param delay retard entre ce qu'on voit et ce que fait le serveur, en ticks
     */
    fun best(
        eyeX: Double, eyeY: Double, eyeZ: Double, seen: Seen, floor: SpleefFloor, drawn: Int, delay: Int, minDraw: Int = MIN_DRAW
    ): Shot? {
        val distance = hypot(seen.x - eyeX, seen.z - eyeZ)
        val height = (floor.under(seen.x, seen.y, seen.z).takeIf { it != SpleefFloor.NOTHING } ?: (eyeY - EYES)) - eyeY
        val draw = drawFor(distance, height, maxOf(minDraw, drawn).coerceAtMost(MAX_DRAW)) ?: return null
        val flight = aimAt(distance, height, speedOf(draw))?.ticks ?: return null
        val place = foresee(seen, floor, (draw - drawn) + ceil(flight).toInt() + delay) ?: return null
        val corner = corner(place, floor) ?: return null
        return towards(eyeX, eyeY, eyeZ, corner.first, place.top, corner.second, draw)?.let {
            Shot(corner.first, place.top, corner.second, draw, it.ticks, it.yaw, it.pitch, corner.third)
        }
    }

    /** La durée de tir qui fait arriver la flèche au plus tôt. */
    fun drawFor(distance: Double, height: Double, atLeast: Int): Int? = (atLeast.coerceAtLeast(MIN_DRAW)..MAX_DRAW)
        .mapNotNull { draw -> aimAt(distance, height, speedOf(draw))?.let { draw to draw * DRAW_WEIGHT + it.ticks } }
        .minByOrNull { it.second }?.first

    class Angles(val yaw: Float, val pitch: Float, val ticks: Double)

    /** Le regard qui envoie la flèche là. */
    fun towards(eyeX: Double, eyeY: Double, eyeZ: Double, x: Double, top: Double, z: Double, draw: Int): Angles? {
        val dx = x - eyeX
        val dz = z - eyeZ
        val distance = hypot(dx, dz)
        val aim = aimAt(distance, top - eyeY, speedOf(draw)) ?: return null
        val offset = asin((LAUNCH_SIDE / distance.coerceAtLeast(LAUNCH_SIDE)).coerceAtMost(1.0))
        return Angles(Math.toDegrees(atan2(dz, dx) - offset).toFloat() - 90f, aim.pitch, aim.ticks)
    }

    /** Le coin de quatre blocs, ou le milieu d'un seul, qui a le plus de chances de faire tomber le joueur en [place]. */
    private fun corner(place: Place, floor: SpleefFloor): Triple<Double, Double, Double>? {
        val spread = if (place.isLanding) LANDING_SPREAD else SPREAD
        var best: Triple<Double, Double, Double>? = null
        val centerX = floor(place.x * 2).toInt()
        val centerZ = floor(place.z * 2).toInt()
        for (i in centerX - REACH..centerX + REACH) for (j in centerZ - REACH..centerZ + REACH) {
            val x = i / 2.0
            val z = j / 2.0
            val blocks = floor.hitBy(x, place.top, z, place.ticks)
            if (blocks == 0) continue
            val gap = hypot(x - place.x, z - place.z)
            val value = blocks * exp(-gap * gap / (2 * spread * spread))
            if (value > (best?.third ?: 0.0)) best = Triple(x, z, value)
        }
        return best
    }

    private class Aimed(val pitch: Float, val ticks: Double)

    /** Le tir tendu qui retombe à [distance] blocs, [height] blocs plus haut que les yeux. Null s'il est hors de portée. */
    private fun aimAt(distance: Double, height: Double, speed: Double): Aimed? {
        if (speed <= 0) return null
        var low = -89.0
        var high = 45.0
        // Plus l'angle monte, plus la flèche va loin, jusqu'à 45° environ
        if ((rangeAt(high, height, speed)?.first ?: return null) < distance) return null
        repeat(BISECTIONS) {
            val middle = (low + high) / 2
            val range = rangeAt(middle, height, speed)
            if (range != null && range.first >= distance) high = middle else low = middle
        }
        return Aimed(-high.toFloat(), rangeAt(high, height, speed)!!.second)
    }

    /** Distance et durée du vol jusqu'à redescendre à cette hauteur. Null si la flèche n'y monte pas. */
    private fun rangeAt(angle: Double, height: Double, speed: Double): Pair<Double, Double>? {
        val radians = Math.toRadians(angle)
        var ahead = speed * cos(radians)
        var up = speed * sin(radians)
        var distance = 0.0
        var y = -LAUNCH_DROP
        for (tick in 0 until LONGEST_FLIGHT_TICKS) {
            val nextY = y + up
            if (nextY <= height && up < 0) {
                if (y < height) return null
                val part = (y - height) / (y - nextY)
                return distance + ahead * part to tick + part
            }
            distance += ahead
            y = nextY
            ahead *= ArrowFlight.DRAG
            up = up * ArrowFlight.DRAG - ArrowFlight.GRAVITY
        }
        return null
    }

    /** Où se plante une flèche partie de là, d'après le sol. Null si elle finit dans le vide. */
    fun impact(
        x: Double, y: Double, z: Double, speedX: Double, speedY: Double, speedZ: Double, floor: SpleefFloor
    ): Impact? {
        var fromX = x
        var fromY = y
        var fromZ = z
        var motionX = speedX
        var motionY = speedY
        var motionZ = speedZ
        for (tick in 0 until MAX_FLIGHT_TICKS) {
            val steps = ceil(maxOf(hypot(motionX, motionZ), kotlin.math.abs(motionY)) / PROBE).toInt().coerceAtLeast(1)
            for (step in 1..steps) {
                val part = step.toDouble() / steps
                val atX = fromX + motionX * part
                val atY = fromY + motionY * part
                val atZ = fromZ + motionZ * part
                val block = floor(atY).toInt()
                if (floor.isSolid(floor(atX).toInt(), block, floor(atZ).toInt())) return Impact(atX, block + 1.0, atZ, tick + part)
            }
            fromX += motionX
            fromY += motionY
            fromZ += motionZ
            motionX *= ArrowFlight.DRAG
            motionY = motionY * ArrowFlight.DRAG - ArrowFlight.GRAVITY
            motionZ *= ArrowFlight.DRAG
        }
        return null
    }

    /** La même chose pour une flèche que le joueur lâcherait maintenant, avec ce regard. */
    fun impactOf(eyeX: Double, eyeY: Double, eyeZ: Double, yaw: Float, pitch: Float, draw: Int, floor: SpleefFloor): Impact? {
        val speed = speedOf(draw)
        if (speed == 0.0) return null
        val yawRadians = Math.toRadians(yaw.toDouble())
        val pitchRadians = Math.toRadians(pitch.toDouble())
        return impact(
            eyeX - cos(yawRadians) * LAUNCH_SIDE, eyeY - LAUNCH_DROP, eyeZ - sin(yawRadians) * LAUNCH_SIDE,
            -sin(yawRadians) * cos(pitchRadians) * speed, -sin(pitchRadians) * speed, cos(yawRadians) * cos(pitchRadians) * speed, floor
        )
    }

    /** Un clic gauche pourrait toucher [seen] : il est à portée de bras des yeux du joueur, où que celui-ci regarde. */
    fun couldPunch(eyeX: Double, eyeY: Double, eyeZ: Double, seen: Seen): Boolean {
        val dx = (abs(eyeX - seen.x) - HALF_WIDTH).coerceAtLeast(0.0)
        val dz = (abs(eyeZ - seen.z) - HALF_WIDTH).coerceAtLeast(0.0)
        val dy = maxOf(seen.y - BORDER - eyeY, eyeY - seen.y - HEIGHT, 0.0)
        return dx * dx + dy * dy + dz * dz <= ARM * ARM
    }

    /** Un arc bandé moins longtemps ne tire pas. */
    const val MIN_DRAW = 3
    private const val MAX_DRAW = 20

    /** Au-dessus de 1 : tirer plus souvent vaut mieux que tirer plus fort. */
    private const val DRAW_WEIGHT = 1.3

    private const val MAX_TICKS = 60
    private const val MAX_FLIGHT_TICKS = 60

    /** Un tir à pleine puissance vers le haut met plus de quatre secondes à retomber. */
    private const val LONGEST_FLIGHT_TICKS = 140
    private const val BISECTIONS = 14
    private const val PROBE = 0.1

    private const val STEADY_TICKS = 10
    private const val LATER_PACE = 0.6
    private const val GONE = 1.0

    /** À quel point il peut être ailleurs que prévu, en blocs. */
    private const val LANDING_SPREAD = 0.55
    private const val SPREAD = 0.9

    /** En demi-blocs. */
    private const val REACH = 5

    private const val GRAVITY = 0.08
    private const val FALL_DRAG = 0.98
    private const val EYES = 1.62

    /** Ce que le jeu accepte comme touché : le corps d'un joueur et [BORDER] bloc autour, à trois blocs au plus, et un peu de marge. */
    private const val BORDER = 0.1
    private const val HALF_WIDTH = 0.3 + BORDER
    private const val HEIGHT = 1.8 + BORDER
    private const val ARM = 3.2

    private const val LAUNCH_DROP = 0.1
    private const val LAUNCH_SIDE = 0.16
}
