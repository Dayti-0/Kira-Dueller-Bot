package best.spaghetcodes.kira.gametest

import java.util.Random
import kotlin.math.ceil

/**
 * La façon de presser à la canne : avancer, lancer presque sans arrêt, et frapper à l'épée dès que l'hameçon ouvre la voie.
 *
 * Réglé sur six duels perdus sur un vrai serveur : 58 lancers par minute, canne en main un quart de seconde, une demi-seconde
 * entre deux lancers enchaînés. [Fighter] s'occupe du reste. Rien ici ne dépend de Minecraft.
 */
class Rodder(private val random: Random) {

    /** Vrai pendant le tick où il lance sa canne. */
    var isCasting = false
        private set

    /** Il a sa canne en main, et pas son épée. */
    var hasRod = false
        private set

    /** « Avancer » à 1, « reculer » à -1. */
    var forward = 1f
        private set

    private var holdFor = 0
    private var castIn = 0
    private var driveFor = 0

    /** Il suit son hameçon pour frapper, jusqu'au lancer suivant. */
    private var isRushing = false

    fun tick(distance: Double) {
        isCasting = false
        if (holdFor > 0) holdFor--
        castIn--
        if (holdFor == 0 && castIn <= 0 && distance in CAST_DISTANCES) {
            isCasting = true
            holdFor = ceil(distance / HOOK_SPEED).toInt().coerceIn(MIN_HOLD, MAX_HOLD) + 1
            // De près, l'hameçon ouvre la porte à l'épée ; de plus loin, mieux vaut souvent relancer
            val chains = random.nextDouble() < if (distance < RUSH_DISTANCE) CHAIN / 2 else CHAIN
            isRushing = !chains && distance < RUSH_DISTANCE
            castIn = if (chains) CHAINED_TICKS else holdFor + 10 + random.nextInt(10)
        }
        hasRod = holdFor > 0
        walk(distance)
    }

    /** À portée de canne, il avance le plus souvent, mais pas toujours : foncer lui ferait perdre l'avantage. */
    private fun walk(distance: Double) {
        if (castIn <= 0) isRushing = false
        if (isRushing || distance !in CAST_DISTANCES) {
            forward = 1f
            driveFor = 0
        } else if (--driveFor <= 0) {
            val luck = random.nextDouble()
            forward = if (luck < ADVANCE) 1f else if (luck < ADVANCE + RETREAT) -1f else 0f
            driveFor = 8 + random.nextInt(13)
        }
    }

    companion object {
        /** Écart type de sa visée, en degrés, en plus du tremblement de [Fighter]. */
        const val AIM_ERROR = 2.5

        /** Vitesse moyenne d'un hameçon et chute à compenser, d'après les règles du jeu. */
        const val HOOK_SPEED = 1.35
        const val HOOK_DROP = 0.012

        private val CAST_DISTANCES = 3.4..9.5
        private const val RUSH_DISTANCE = 4.8
        private const val CHAIN = 0.55
        private const val CHAINED_TICKS = 10
        private const val MIN_HOLD = 3
        private const val MAX_HOLD = 8
        private const val ADVANCE = 0.55
        private const val RETREAT = 0.2
    }
}
