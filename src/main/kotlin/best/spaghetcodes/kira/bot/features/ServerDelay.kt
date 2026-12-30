package best.spaghetcodes.kira.bot.features

import kotlin.math.roundToInt

/**
 * Le retard du serveur, en ticks : du moment où le bot lâche une flèche à celui où il voit disparaître le bloc qu'elle
 * touche, moins la durée du vol.
 */
class ServerDelay {

    private class Pending(val impact: SpleefShot.Impact, var age: Int = 0)

    private val pending = ArrayList<Pending>()
    private val samples = ArrayDeque<Double>()

    /** Une flèche déviée ne fait que retarder la mesure, quand une autre enlève son bloc : les plus courtes sont les bonnes. */
    val ticks: Int
        get() = if (samples.size < ENOUGH) DEFAULT_TICKS else samples.sorted()[samples.size * PART / 100].roundToInt()

    fun onShot(impact: SpleefShot.Impact) {
        pending += Pending(impact)
    }

    /** Les blocs que ses propres flèches vont enlever : ni y tirer encore, ni y courir. */
    fun doom(floor: SpleefFloor) {
        for (shot in pending) floor.doom(shot.impact.x, shot.impact.top, shot.impact.z, (shot.impact.ticks + ticks - shot.age).toInt().coerceAtLeast(0))
    }

    /** À appeler à la fin de chaque tick. */
    fun tick(floor: SpleefFloor) {
        pending.removeAll {
            it.age++
            val isGone = floor.hitBy(it.impact.x, it.impact.top, it.impact.z) == 0
            val delay = it.age - it.impact.ticks
            if (isGone && delay in 0.0..MAX_TICKS) {
                samples.addLast(delay)
                if (samples.size > MAX_SAMPLES) samples.removeFirst()
            }
            isGone || delay > MAX_TICKS
        }
    }

    private companion object {
        /** Environ 160 ms, le temps d'un aller-retour ordinaire. */
        const val DEFAULT_TICKS = 4
        const val MAX_TICKS = 15.0
        const val MAX_SAMPLES = 9
        const val ENOUGH = 3
        const val PART = 30
    }
}
