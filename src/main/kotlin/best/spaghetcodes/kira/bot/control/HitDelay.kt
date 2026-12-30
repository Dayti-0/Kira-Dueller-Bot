package best.spaghetcodes.kira.bot.control

/**
 * Temps que met un coup à revenir du serveur : du clic à l'annonce de la blessure.
 *
 * Il se mesure sur le premier clic donné à un adversaire que rien ne protège, le seul qui touche à coup sûr.
 */
class HitDelay {

    private val samples = ArrayDeque<Long>()
    private var sureClickAt = 0L
    private var lastEventAt = 0L

    /** La valeur du milieu écarte les mesures faussées par un coup manqué. */
    val ms: Long
        get() = if (samples.isEmpty()) DEFAULT_MS else samples.sorted()[samples.size / 2]

    fun onClick(now: Long) {
        if (now - lastEventAt > REST_MS) sureClickAt = now
        lastEventAt = now
    }

    fun onOpponentHurt(now: Long) {
        val delay = now - sureClickAt
        if (sureClickAt != 0L && delay <= MAX_MS) {
            samples.addLast(delay)
            if (samples.size > MAX_SAMPLES) samples.removeFirst()
        }
        sureClickAt = 0L
        lastEventAt = now
    }

    /** Sur un autre serveur, le délai n'est plus le même. */
    fun reset() {
        samples.clear()
        sureClickAt = 0L
        lastEventAt = 0L
    }

    private companion object {
        const val DEFAULT_MS = 100L
        const val MAX_MS = 500L
        const val MAX_SAMPLES = 7

        /** Sans clic ni blessure depuis ce temps, l'adversaire n'est plus protégé. */
        const val REST_MS = 700L
    }
}
