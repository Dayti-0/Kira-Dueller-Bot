package best.spaghetcodes.kira.bot.control

/**
 * Temps que met le serveur à répondre à un clic. Il se mesure tout seul, et suit la connexion quand elle change.
 *
 * Deux réponses servent : la blessure, sur le premier coup donné à un adversaire que rien ne protège, le seul qui
 * touche à coup sûr ; et l'hameçon, que le serveur crée quand la canne est lancée, même s'il manque sa cible.
 */
class HitDelay {

    private val samples = ArrayDeque<Long>()
    private var sureClickAt = 0L
    private var lastEventAt = 0L

    /** Null tant que rien n'est mesuré. La valeur du milieu écarte les mesures faussées par un coup manqué. */
    val measuredMs: Long?
        get() = if (samples.isEmpty()) null else samples.sorted()[samples.size / 2]

    val ms: Long
        get() = measuredMs ?: DEFAULT_MS

    fun onClick(now: Long) {
        if (now - lastEventAt > REST_MS) sureClickAt = now
        lastEventAt = now
    }

    fun onOpponentHurt(now: Long) {
        val delay = now - sureClickAt
        if (sureClickAt != 0L) add(delay)
        sureClickAt = 0L
        lastEventAt = now
    }

    /** L'hameçon est apparu [delay] millisecondes après le lancer. */
    fun onHookSeen(delay: Long) = add(delay)

    private fun add(delay: Long) {
        if (delay !in 0..MAX_MS) return
        samples.addLast(delay)
        if (samples.size > MAX_SAMPLES) samples.removeFirst()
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
