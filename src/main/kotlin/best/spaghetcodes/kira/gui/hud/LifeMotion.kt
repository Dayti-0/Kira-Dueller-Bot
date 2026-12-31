package best.spaghetcodes.kira.gui.hud

import best.spaghetcodes.kira.core.Glide
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.sin

/** La vie du joueur à un instant. [gold] est l'absorption : les cœurs jaunes que donne une pomme en or. */
data class Life(
    val health: Double, val max: Double = 20.0, val gold: Double = 0.0,
    val isPoisoned: Boolean = false, val isWithered: Boolean = false, val isRegenerating: Boolean = false
)

/**
 * Anime la vie, image après image : elle glisse d'une valeur à l'autre, la part perdue reste claire un instant, les cœurs
 * touchés rebondissent, et tous battent quand il en reste peu.
 *
 * Tout est compté en points de vie. Un cœur en vaut deux, sauf avec un maximum énorme, pour qu'ils tiennent à l'écran.
 */
class LifeMotion {

    private val healthGlide = Glide()
    private val trailGlide = Glide()
    private val goldGlide = Glide()
    private val poisonGlide = Glide()
    private val witherGlide = Glide()

    private var life: Life? = null
    private var time = 0.0
    private var beatTime = 0.0
    private var untilTrailMoves = 0.0
    private var shock = 0.0
    private val pops = DoubleArray(MOST_HEARTS)
    private val gains = BooleanArray(MOST_HEARTS)

    val health: Double get() = healthGlide.value
    val gold: Double get() = goldGlide.value

    /** La vie d'avant les derniers coups : ce qui dépasse de [health] vient d'être perdu. */
    val trail: Double get() = maxOf(trailGlide.value, health)

    val poison: Double get() = poisonGlide.value
    val wither: Double get() = witherGlide.value

    val max: Double get() = life?.max ?: 20.0
    val perHeart: Double get() = maxOf(2.0, max / MOST_HEARTS)
    val hearts: Int get() = ceil(max / perHeart - 0.001).toInt().coerceIn(1, MOST_HEARTS)

    /** De 0 à 1 : à quel point il est près de mourir. */
    val danger: Double
        get() = life?.let { (1 - (it.health + it.gold) / LOW_HEALTH).coerceIn(0.0, 1.0) }?.takeIf { it > 0 }?.let { 0.4 + 0.6 * it } ?: 0.0

    /** Un battement de cœur, de 0 à 1 : deux coups rapprochés, puis un silence. */
    val beat: Double
        get() = if (danger == 0.0) 0.0 else beatTime.let { maxOf(bump(it, 0.0), 0.6 * bump(it, 0.24)) }

    /** Décalage de la rangée après un coup reçu, de -1 à 1. */
    val shake: Double get() = shock * sin(time * SHAKE_SPEED)

    /** De 0 à 1 : ce cœur vient de changer. */
    fun pop(heart: Int): Double = pops.getOrElse(heart) { 0.0 }

    /** Ce cœur vient de se remplir, et non de se vider. */
    fun isGain(heart: Int): Boolean = gains.getOrElse(heart) { false }

    /** De 0 à 1 : la vague qui parcourt les cœurs pendant une régénération. */
    fun wave(heart: Int): Double =
        if (life?.isRegenerating == true) bump(time * WAVE_SPEED % (hearts + WAVE_REST), heart.toDouble(), 2.5) else 0.0

    /** La prochaine vie sera affichée d'un coup, sans animation. */
    fun restart() {
        life = null
    }

    fun advance(now: Life, seconds: Double) {
        val dt = seconds.coerceIn(0.0, LONGEST_STEP)
        val before = life
        life = now
        if (before == null || before.max != now.max) return jumpTo(now)

        time += dt
        beatTime = (beatTime + dt * (BEATS + danger * BEATS)) % 1
        shock *= exp(-dt / SHOCK_SECONDS)
        for (i in pops.indices) pops[i] = maxOf(0.0, pops[i] - dt / POP_SECONDS)
        if (now.health != before.health) onChange(before.health, now.health)

        val isLoss = now.health < health
        healthGlide.follow(now.health, if (isLoss) LOSS_SECONDS else GAIN_SECONDS, dt)
        untilTrailMoves -= dt
        // La fin d'un mouvement amorti traîne : mieux vaut effacer d'un coup le dernier filet clair
        if (health >= trailGlide.value - THINNEST_TRAIL) trailGlide.set(health) else if (untilTrailMoves <= 0) trailGlide.follow(now.health, TRAIL_SECONDS, dt)
        goldGlide.follow(now.gold, GAIN_SECONDS, dt)
        poisonGlide.follow(if (now.isPoisoned) 1.0 else 0.0, TINT_SECONDS, dt)
        witherGlide.follow(if (now.isWithered) 1.0 else 0.0, TINT_SECONDS, dt)
    }

    private fun onChange(from: Double, to: Double) {
        val isGain = to > from
        if (!isGain) {
            untilTrailMoves = TRAIL_WAIT
            shock = 1.0
        }
        val first = (minOf(from, to) / perHeart).toInt()
        val last = ceil(maxOf(from, to) / perHeart).toInt()
        for (i in maxOf(0, first) until minOf(last, MOST_HEARTS)) {
            pops[i] = 1.0
            gains[i] = isGain
        }
    }

    private fun jumpTo(now: Life) {
        healthGlide.set(now.health)
        trailGlide.set(now.health)
        goldGlide.set(now.gold)
        poisonGlide.set(if (now.isPoisoned) 1.0 else 0.0)
        witherGlide.set(if (now.isWithered) 1.0 else 0.0)
        pops.fill(0.0)
        shock = 0.0
        untilTrailMoves = 0.0
    }

    /** Une bosse qui commence à [start] et dure [length], de 0 à 1 puis de nouveau à 0. */
    private fun bump(at: Double, start: Double, length: Double = 0.24): Double {
        val part = (at - start) / length
        return if (part in 0.0..1.0) sin(part * PI) else 0.0
    }

    companion object {
        const val MOST_HEARTS = 20

        /** Trois cœurs. */
        private const val LOW_HEALTH = 6.0

        // Durées, en secondes
        private const val LOSS_SECONDS = 0.08
        private const val GAIN_SECONDS = 0.2
        private const val TRAIL_WAIT = 0.35
        private const val TRAIL_SECONDS = 0.2
        private const val TINT_SECONDS = 0.2
        private const val POP_SECONDS = 0.3
        private const val SHOCK_SECONDS = 0.1
        private const val LONGEST_STEP = 0.1

        private const val THINNEST_TRAIL = 0.15

        /** Battements par seconde quand le danger commence ; deux fois plus tout près de mourir. */
        private const val BEATS = 0.9
        private const val SHAKE_SPEED = 55.0

        /** Cœurs parcourus par seconde, et silence entre deux vagues. */
        private const val WAVE_SPEED = 14.0
        private const val WAVE_REST = 8.0
    }
}
