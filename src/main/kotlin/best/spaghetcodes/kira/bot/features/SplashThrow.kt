package best.spaghetcodes.kira.bot.features

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Vers où jeter une potion pour qu'elle éclate sur soi, en pleine course.
 *
 * Tombée au sol, une potion soigne d'autant mieux qu'elle éclate près des pieds, et plus du tout à quatre blocs. Mais
 * si elle touche le corps de celui qui l'a jetée, il la reçoit en entier : le mieux est de la jeter devant soi et de
 * courir, ou de sauter, dedans. Le jeu ne le permet qu'à partir du cinquième tick de vol.
 * Ne dépend pas de Minecraft.
 */
object SplashThrow {

    /**
     * [pitch] : hauteur du regard, en degrés. [isJumping] : sauter en la jetant. [share] : part de la potion reçue,
     * de 0 à 1. [ticks] : durée du vol.
     */
    class Throw(val pitch: Float, val isJumping: Boolean, val share: Double, val ticks: Int) {
        /** Ce que vaut ce lancer : la part reçue, moins le temps d'attente. */
        val worth: Double
            get() = share - ticks * WAIT
    }

    /**
     * La course d'un joueur qui regarde où il va.
     *
     * @property speed blocs parcourus par tick en ce moment
     * @property pace blocs parcourus par tick en pleine course : la vitesse y revient vite au sol, lentement en l'air
     * @property height hauteur des pieds au-dessus du sol
     * @property rise vitesse verticale, en blocs par tick
     * @property side vitesse de côté, vers la droite : après un demi-tour ou un coup, il glisse encore
     */
    class Run(val speed: Double, val pace: Double, val height: Double = 0.0, val rise: Double = 0.0, val side: Double = 0.0) {
        val isGrounded: Boolean
            get() = height < ON_GROUND && rise <= 0
    }

    /** Le meilleur lancer. [mayJump] : faux pour rester au sol. */
    fun best(run: Run, mayJump: Boolean = true): Throw = jumps(run).filter { mayJump || !it }.map { jump ->
        val throws = PITCHES.map { expected(it.toFloat(), jump, run) }
        // Le regard n'est jamais posé au degré près : un lancer ne vaut que ce que valent ses voisins
        (SPREAD until throws.size - SPREAD).map { blend(throws[it], throws[it - SPREAD], throws[it + SPREAD]) }.maxByOrNull { it.worth }!!
    }.maxByOrNull { it.worth }!!

    /** Le lancer que donnerait cette hauteur de regard, à quelques degrés près. */
    fun at(pitch: Float, run: Run): Throw = jumps(run).map { jump ->
        val (middle, down, up) = listOf(0, -SPREAD, SPREAD).map { expected(pitch + it * STEP, jump, run) }
        blend(middle, down, up)
    }.maxByOrNull { it.worth }!!

    /** Ce que donne le geste d'un joueur : jeter la potion devant lui, puis sauter dedans. */
    fun leap(pitch: Float, run: Run): Throw = expected(pitch, run.isGrounded, run)

    private fun jumps(run: Run) = if (run.isGrounded) listOf(false, true) else listOf(false)

    private fun blend(middle: Throw, down: Throw, up: Throw) =
        Throw(middle.pitch, middle.isJumping, (middle.share + down.share + up.share) / 3, middle.ticks)

    /** Ce que donne ce lancer en moyenne, car le serveur voit le joueur avec un tick d'avance ou de retard. */
    private fun expected(pitch: Float, jump: Boolean, run: Run): Throw {
        val (onTime, early, late) = LAGS.map { fly(pitch, jump, run, it) }
        return Throw(pitch, jump, onTime.share / 2 + early.share / 4 + late.share / 4, onTime.ticks)
    }

    /**
     * Refait le vol tick par tick, comme le serveur. [lag] : de combien de ticks il voit le joueur en avance ou en retard.
     */
    private fun fly(pitch: Float, jump: Boolean, run: Run, lag: Int): Throw {
        val ahead = cos(Math.toRadians(pitch.toDouble()))
        val up = -sin(Math.toRadians(pitch - RAISED))
        val length = hypot(ahead, up)
        var vx = ahead / length * SPEED
        var vy = up / length * SPEED
        var x = 0.0
        var y = run.height + HAND
        val me = Runner(run)
        repeat(lag) { me.step(jump && it == 0) }
        for (tick in 1..MAX_TICKS) {
            if (tick + lag >= 1) me.step(jump && tick + lag == 1)
            if (tick >= SELF_TICKS && me.isTouchedBy(x, y, vx, vy)) return Throw(pitch, jump, 1.0, tick)
            if (y + vy <= 0) {
                val distance = sqrt((me.x - x) * (me.x - x) + (me.y - y) * (me.y - y) + (me.z - SIDE) * (me.z - SIDE))
                return Throw(pitch, jump, (1 - distance / RANGE).coerceAtLeast(0.0), tick)
            }
            x += vx
            y += vy
            vx *= DRAG
            vy = vy * DRAG - GRAVITY
        }
        return Throw(pitch, jump, 0.0, MAX_TICKS)
    }

    /** Le joueur qui court, avec les règles de déplacement de Minecraft. */
    private class Runner(run: Run) {
        var x = 0.0
        var y = run.height
        var z = 0.0
        private var drift = run.side
        private var speed = run.speed
        private var climb = run.rise
        private val pace = run.pace
        private var isGrounded = run.isGrounded
        private var grip = if (isGrounded) GROUND_DRAG else AIR_DRAG

        fun step(jump: Boolean) {
            speed = speed * grip + if (isGrounded) (1 - GROUND_DRAG) * pace else AIR_PUSH
            drift *= grip
            z += drift
            grip = if (isGrounded) GROUND_DRAG else AIR_DRAG
            if (jump && isGrounded) {
                speed += JUMP_PUSH
                climb = JUMP
                isGrounded = false
            }
            x += speed
            if (isGrounded) return
            y += climb
            climb = (climb - FALL) * FALL_DRAG
            if (y <= 0) {
                y = 0.0
                climb = 0.0
                isGrounded = true
            }
        }

        /** Le jeu cherche si la potion entre dans le corps, ou en sort : pas si elle y reste tout le tick. */
        fun isTouchedBy(px: Double, py: Double, vx: Double, vy: Double): Boolean {
            if (abs(z - SIDE) > REACH) return false
            val left = (x - REACH - px) / vx
            val right = (x + REACH - px) / vx
            val low = (y - MARGIN - py) / vy
            val high = (y + BODY + MARGIN - py) / vy
            val enter = maxOf(minOf(left, right), minOf(low, high))
            val leave = minOf(maxOf(left, right), maxOf(low, high))
            return enter <= leave && (enter in 0.0..1.0 || leave in 0.0..1.0)
        }
    }

    /** Écart entre deux hauteurs essayées, en degrés, et nombre d'écarts que le regard peut rater. */
    private const val STEP = 3
    private const val SPREAD = 2
    private val PITCHES = -42..90 step STEP

    /** Le jeu lance les potions 20° plus haut que le regard. */
    private const val RAISED = 20.0
    private const val SPEED = 0.5
    private const val DRAG = 0.99
    private const val GRAVITY = 0.05

    /** Elle part 10 cm sous les yeux, et 16 cm à droite. */
    private const val HAND = 1.52
    private const val SIDE = 0.16

    /** Chute et course d'un joueur. */
    private const val FALL = 0.08
    private const val FALL_DRAG = 0.98
    private const val JUMP = 0.42
    private const val JUMP_PUSH = 0.2
    private const val GROUND_DRAG = 0.546
    private const val AIR_DRAG = 0.91
    private const val AIR_PUSH = 0.0255
    private const val ON_GROUND = 0.001

    /** La potion traverse celui qui l'a jetée pendant ses premiers ticks. Ensuite, passer à 30 cm suffit : 20 par prudence. */
    private const val SELF_TICKS = 5
    private const val MARGIN = 0.2
    private const val REACH = 0.5
    private const val BODY = 1.8

    /** De combien de ticks le serveur peut voir le joueur en avance ou en retard. */
    private val LAGS = listOf(0, 1, -1)

    private const val RANGE = 4.0

    /** Ce que coûte un tick d'attente, en part de potion : d'ici là, un coup peut tout changer. */
    private const val WAIT = 0.04
    
    /** Un vol plus long laisserait à l'adversaire le temps de frapper. */
    private const val MAX_TICKS = 10
}
