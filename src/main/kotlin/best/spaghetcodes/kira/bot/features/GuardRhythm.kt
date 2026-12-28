package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.utils.RandomUtils

/** Alterne parade et relance du sprint tant que la corde reste tendue. Une flèche en vol a priorité. */
internal class GuardRhythm(private val strideMs: () -> Int = { RandomUtils.randomIntInRange(150, 250) }) {
    private var releaseAt = 0L
    private var nextAt = 0L

    fun reset() {
        nextAt = 0L
        releaseAt = 0L
    }

    /** Millisecondes de garde restantes. Zéro pendant le pas de côté. */
    fun remaining(now: Long): Long {
        if (now >= nextAt) {
            releaseAt = now + 125
            nextAt = releaseAt + strideMs()
        }
        return (releaseAt - now).coerceAtLeast(0)
    }
}
