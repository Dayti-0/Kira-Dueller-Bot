package best.spaghetcodes.kira.bot.player

import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sign
import kotlin.math.sin

/**
 * Façon de patienter, selon la place qu'il y a. Les rotations sont en degrés par tick.
 *
 * @property sharpestTurn rotation la plus rapide
 * @property easing plus grand changement de rotation d'un tick à l'autre : plus il est petit, plus le regard est doux
 * @property straightTicks durée d'une course presque droite, entre deux virages
 * @property runTicks ticks de course avant le saut suivant, ou null pour sauter sans arrêt
 * @property margin distance à garder avec le vide et les murs, en blocs
 * @property maxClimb hauteur qu'il accepte de monter, en blocs : 0,6 se monte sans sauter, et un saut atteint 1,25
 * @property maxDrop hauteur dont il accepte de descendre, en blocs
 * @property view distance à laquelle il regarde pour aller vers l'espace libre, en blocs. 0 : tous les virages se valent
 */
enum class LobbyWalk(
    val sharpestTurn: Float, val easing: Float, val straightTicks: IntRange, val runTicks: IntRange?,
    val margin: Double, val maxClimb: Double, val maxDrop: Double, val view: Int
) {
    /** Un grand terrain : de larges virages, en sautant sans arrêt. */
    ARENA(
        sharpestTurn = 4.5f, easing = 0.4f, straightTicks = 20..60, runTicks = null,
        margin = 0.7, maxClimb = 1.2, maxDrop = 3.0, view = 16
    ),

    /** Une petite plateforme au-dessus du vide : des virages plus serrés, et un saut de temps en temps. */
    PLATFORM(
        sharpestTurn = 7.5f, easing = 0.9f, straightTicks = 8..20, runTicks = 10..60,
        margin = 1.0, maxClimb = 0.6, maxDrop = 0.6, view = 0
    )
}

/** Le sol vu de dessus, une colonne de blocs à la fois. */
fun interface Floor {

    /**
     * Hauteur du sol dans cette colonne, pour qui arrive de la hauteur [from]. Null s'il ne faut pas y aller : c'est
     * du vide, un mur, de l'eau…
     */
    fun heightAt(x: Int, z: Int, from: Double): Double?
}

/**
 * Une promenade au hasard : des virages de toutes les tailles, qui s'enchaînent sans à-coup, et des sauts.
 *
 * Ne dépend pas de Minecraft. Chaque virage et chaque saut est d'abord essayé avec [Walk], et n'est gardé que s'il
 * reste ensuite la place de tourner en rond. Il y a donc toujours une issue : le joueur ne tombe pas de la
 * plateforme, et ne se retrouve pas face à un mur.
 *
 * Sur un grand terrain, il prend parmi plusieurs virages celui qui mène vers l'espace libre : tout droit au départ,
 * puis loin des murs et des coins.
 */
class Stroll(private val kind: LobbyWalk, private val random: Random = Random()) {

    /** Le tick suivant : de combien tourner le regard, sur le côté ([turn]) et en hauteur ([nod]), et les touches. */
    class Step(val turn: Float, val nod: Float, val input: Walk.Input)

    /** [turn] degrés par tick pendant encore [ticks] ticks. [left] : pas de côté en même temps, comme dans [Walk.Input]. */
    private class Bend(val turn: Float, var ticks: Int, val left: Int = 0)

    private var bend = Bend(0f, 0)
    private var turn = 0f

    /** Degrés tournés d'affilée du même côté. */
    private var spin = 0f
    private var ticksToHop = kind.runTicks?.let(::pick) ?: 0

    private var wantedPitch = 0f
    private var pitchTicks = 0
    private var nod = 0f

    /** Direction du regard au départ, et temps passé depuis. */
    private var startYaw = 0f
    private var age = 0
    private var expectedYaw = Float.NaN

    /** À appeler une fois par tick. [walk] : le joueur tel qu'il est maintenant. */
    fun next(walk: Walk, pitch: Float, floor: Floor): Step {
        // Le serveur vient de le placer ailleurs, tourné comme il le veut : c'est un nouveau départ
        if (!(abs(walk.yaw - expectedYaw) < 1)) {
            startYaw = walk.yaw
            age = 0
        }
        age++
        val path = Path(walk, floor)
        val canRun = chooseBend(path)
        val input = if (canRun) Walk.Input(1, bend.left, hops(walk, path)) else Walk.Input(0, 0, false)
        bend.ticks--
        turn += (bend.turn - turn).coerceIn(-kind.easing, kind.easing)
        if (abs(turn) > kind.sharpestTurn * STRAIGHT) spin = if (spin * turn < 0) turn else spin + turn
        expectedYaw = walk.yaw + turn
        return Step(turn, nod(pitch), input)
    }

    // --- Virages

    /** Garde le virage en cours tant qu'il mène quelque part, sinon en prend un autre. Faux s'il n'y a pas la place de courir. */
    private fun chooseBend(path: Path): Boolean {
        for (isHopping in if (kind.runTicks == null) listOf(true, false) else listOf(false)) {
            fun isOpen(bend: Bend) = path.isOpen(bend, if (isHopping) bend.ticks else 0)
            if (bend.ticks > 0 && isOpen(bend)) return true
            val open = newBends().filter(::isOpen)
            bend = (if (kind.view == 0) open.firstOrNull() else open.take(CHOICES).maxByOrNull(path::appeal)) ?: continue
            return true
        }
        // Trop à l'étroit pour tourner en rond : il va le plus loin possible, puis s'arrête et se retourne
        val (longest, ticks) = (sequenceOf(bend).filter { it.ticks > 0 } + newBends()).map { it to path.length(it, 0) }.maxByOrNull { it.second }!!
        val canRun = ticks >= STOP_TICKS
        bend = if (canRun) longest else Bend(kind.sharpestTurn * sideToLookAt(), 1)
        return canRun
    }

    /** Toujours du même côté pour vite trouver une issue, sauf s'il a déjà fait un tour complet. */
    private fun sideToLookAt(): Int = when {
        abs(spin) > FULL_TURN -> -sign(spin).toInt()
        turn == 0f -> randomSide()
        else -> sign(turn).toInt()
    }

    /** Des virages au hasard, puis les deux plus serrés : l'un d'eux au moins est toujours possible. */
    private fun newBends(): Sequence<Bend> = sequence {
        for (attempt in 1..ATTEMPTS) yield(randomBend(isFree = attempt > ATTEMPTS / 2))
        for (side in listOf(1, -1)) yield(Bend(kind.sharpestTurn * side, SHORT_TICKS))
    }

    private fun randomBend(isFree: Boolean): Bend {
        val left = if (chance(STRAFE_CHANCE)) randomSide() else 0
        if (chance(STRAIGHT_CHANCE)) return Bend(kind.sharpestTurn * between(-STRAIGHT, STRAIGHT), pick(kind.straightTicks), left)
        // Changer souvent de côté, et toujours après un trop grand virage : sinon, il tournerait en rond
        val side = when {
            isFree || spin == 0f -> randomSide()
            abs(spin) > MAX_SPIN || chance(OTHER_SIDE_CHANCE) -> -sign(spin).toInt()
            else -> sign(spin).toInt()
        }
        val turn = kind.sharpestTurn * between(0.25f, 1f)
        return Bend(turn * side, (between(MIN_ANGLE, MAX_ANGLE) / turn).toInt(), left)
    }

    // --- Sauts

    private fun hops(walk: Walk, path: Path): Boolean {
        val runTicks = kind.runTicks ?: return !walk.isOnGround || path.isOpen(bend, bend.ticks)
        if (!walk.isOnGround || --ticksToHop > 0 || !path.isOpen(bend, 1)) return false
        ticksToHop = if (chance(REBOUND_CHANCE)) 1 else pick(runTicks)
        return true
    }

    // --- Regard

    /** Le regard monte et descend lentement, sans jamais se figer. */
    private fun nod(pitch: Float): Float {
        if (--pitchTicks <= 0) {
            pitchTicks = pick(PITCH_TICKS)
            wantedPitch = between(HIGHEST_PITCH, LOWEST_PITCH)
        }
        val wanted = ((wantedPitch - pitch) * NOD_PACE).coerceIn(-MAX_NOD, MAX_NOD)
        nod += (wanted - nod).coerceIn(-NOD_EASING, NOD_EASING)
        return nod
    }

    /** Les chemins possibles à partir de [start]. */
    private inner class Path(private val start: Walk, private val floor: Floor) {

        /** Au départ il peut être tout au bord : la distance à garder grandit alors peu à peu. Négative s'il en dépasse déjà. */
        private val startMargin = generateSequence(kind.margin) { it - 0.2 }.takeWhile { it >= 0 }
            .firstOrNull { levelAt(start, start.ground, it) != null } ?: -OVERHANG

        fun isOpen(bend: Bend, hopTicks: Int): Boolean = length(bend, hopTicks) == ENDLESS

        /**
         * Ticks avant de sortir du terrain en suivant [bend], puis en tournant en rond d'un côté ou de l'autre.
         * [ENDLESS] s'il n'en sort pas. [hopTicks] : durée pendant laquelle il saute dès qu'il touche le sol.
         */
        fun length(bend: Bend, hopTicks: Int): Int {
            val first = length(bend, hopTicks, kind.sharpestTurn)
            return if (first == ENDLESS) first else maxOf(first, length(bend, hopTicks, -kind.sharpestTurn))
        }

        /** Attrait de l'endroit où mène [bend] : la place devant et autour, sans se retourner juste après le départ. */
        fun appeal(bend: Bend): Double {
            val walk = start.copy()
            var turn = turn
            var around = kind.view
            for (tick in 1..bend.ticks) {
                turn += (bend.turn - turn).coerceIn(-kind.easing, kind.easing)
                walk.yaw += turn
                walk.step(Walk.Input(1, bend.left, true))
                if (tick % LOOK_PERIOD == 0 || tick == bend.ticks) around = minOf(around, (0 until 8).minOf { room(walk, it * 45f, kind.view / 2) })
            }
            val ahead = room(walk, walk.yaw, kind.view)
            val away = if (age < START_TICKS) abs(walk.yaw - startYaw) - WIDEST_START else 0f
            return ahead + around * AROUND_WEIGHT - maxOf(away, 0f) * TURN_BACK_COST
        }

        /** Blocs praticables dans la direction [yaw], [max] au plus. */
        private fun room(walk: Walk, yaw: Float, max: Int): Int {
            val angle = Math.toRadians(yaw.toDouble())
            var level = start.ground
            for (distance in 1..max) level = heightAt(walk.x - sin(angle) * distance, walk.z + cos(angle) * distance, level) ?: return distance - 1
            return max
        }

        private fun length(bend: Bend, hopTicks: Int, circle: Float): Int {
            val walk = start.copy()
            var turn = turn
            var level = walk.ground
            for (tick in 0 until bend.ticks + (FULL_TURN / kind.sharpestTurn).toInt() + SETTLE_TICKS) {
                val isBending = tick < bend.ticks
                turn += ((if (isBending) bend.turn else circle) - turn).coerceIn(-kind.easing, kind.easing)
                walk.yaw += turn
                walk.step(Walk.Input(1, if (isBending) bend.left else 0, tick < hopTicks))
                level = levelAt(walk, level, (startMargin + tick * MARGIN_GROWTH).coerceAtMost(kind.margin)) ?: return tick
            }
            return ENDLESS
        }

        /** Hauteur du sol sous le joueur, ou null si l'un des blocs à moins de [margin] de lui n'est pas praticable. */
        private fun levelAt(walk: Walk, level: Double, margin: Double): Double? {
            if (margin < 0) return footing(walk, level)
            for (dx in -1..1) for (dz in -1..1) heightAt(walk.x + dx * margin, walk.z + dz * margin, level) ?: return null
            return heightAt(walk.x, walk.z, level)
        }

        /** Hauteur du sol sous l'un de ses pieds, ou null si plus rien ne le retient. */
        private fun footing(walk: Walk, level: Double): Double? {
            for (dx in -1..1) for (dz in -1..1) heightAt(walk.x + dx * HALF_WIDTH, walk.z + dz * HALF_WIDTH, level)?.let { return it }
            return null
        }

        private fun heightAt(x: Double, z: Double, level: Double) = floor.heightAt(floor(x).toInt(), floor(z).toInt(), level)
    }

    private fun chance(probability: Float) = random.nextFloat() < probability
    private fun between(min: Float, max: Float) = min + (max - min) * random.nextFloat()
    private fun pick(range: IntRange) = range.first + random.nextInt(range.last - range.first + 1)
    private fun randomSide() = if (random.nextBoolean()) 1 else -1

    private companion object {
        const val ENDLESS = Int.MAX_VALUE
        const val ATTEMPTS = 30
        const val SHORT_TICKS = 10

        /** Virages comparés avant d'en prendre un. */
        const val CHOICES = 10
        const val LOOK_PERIOD = 15
        const val AROUND_WEIGHT = 2

        /** Juste après le départ, il s'écarte peu de la direction où il regardait : chaque degré de plus coûte. */
        const val START_TICKS = 100
        const val WIDEST_START = 60f
        const val TURN_BACK_COST = 0.15

        /** De quoi s'arrêter en pleine course avant le danger. */
        const val STOP_TICKS = 6

        /** Le temps de retomber d'un saut et de prendre le virage, avant de vraiment tourner en rond. */
        const val SETTLE_TICKS = 25
        const val MARGIN_GROWTH = 0.15

        /** Un joueur tient encore au bord d'un bloc quand son milieu en dépasse de presque la moitié de sa largeur. */
        const val HALF_WIDTH = 0.29

        /** Divisé par [MARGIN_GROWTH] : les ticks qu'il a alors pour revenir. */
        const val OVERHANG = 0.6

        const val FULL_TURN = 360f
        const val MIN_ANGLE = 40f
        const val MAX_ANGLE = 200f
        const val MAX_SPIN = 270f
        const val OTHER_SIDE_CHANCE = 0.7f
        const val STRAIGHT_CHANCE = 0.2f

        /** Part de la rotation la plus rapide sous laquelle la course paraît droite. */
        const val STRAIGHT = 0.12f
        const val STRAFE_CHANCE = 0.15f

        /** Chance de repartir dès l'atterrissage. */
        const val REBOUND_CHANCE = 0.3f

        /** Comme dans Minecraft : négatif vers le ciel. */
        const val HIGHEST_PITCH = -6f
        const val LOWEST_PITCH = 16f
        val PITCH_TICKS = 25..90
        const val NOD_PACE = 0.06f
        const val MAX_NOD = 1.5f
        const val NOD_EASING = 0.1f
    }
}
