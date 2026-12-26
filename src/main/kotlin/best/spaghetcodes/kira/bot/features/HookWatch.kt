package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.utils.Clock

/**
 * Suit les lancers de canne de l'adversaire, et retient ce qui permet de les éviter.
 *
 * Certains visent là où le bot va arriver, d'autres là où ils le voient. Contre les premiers, il faut changer de
 * côté juste avant chaque lancer ; contre les seconds, mieux vaut garder le même.
 */
class HookWatch(private val now: () -> Long = Clock::now) {

    private var hook: Any? = null
    private var castAt = 0L
    private var isFlying = false
    private var rhythmMs = 575.0

    /** Façon d'avancer au moment du lancer en cours. */
    private var wasTurning = true
    private var turningRisk = 0.35
    private var steadyRisk = 0.45

    /** Il se sert de sa canne en ce moment. */
    val isActive: Boolean
        get() = castAt != 0L && now() - castAt < ACTIVE_MS

    /** Vrai s'il vaut mieux changer de côté à chaque lancer que garder le même. */
    val shouldTurn: Boolean
        get() = turningRisk <= steadyRisk

    /** Heure de son prochain lancer, s'il garde le même rythme. */
    val nextCastAt: Long
        get() = castAt + rhythmMs.toLong()

    /**
     * À appeler à chaque passage. Vrai quand il vient de lancer.
     *
     * @param current l'hameçon de l'adversaire, ou null
     * @param isHurt le bot vient d'être touché
     * @param isDodging le bot avance en zigzag : ce lancer dira ce que cela vaut
     */
    fun update(current: Any?, isHurt: Boolean, isDodging: Boolean): Boolean {
        val now = now()
        val isNew = current != null && current !== hook
        if (isNew) {
            if (isFlying) land(isHit = false, isDodging)
            if (now - castAt < ACTIVE_MS) rhythmMs += (now - castAt - rhythmMs) * RHYTHM_RATE
            hook = current
            castAt = now
            isFlying = true
            wasTurning = shouldTurn
        } else if (isFlying) {
            val flight = now - castAt
            if (isHurt && flight >= MIN_FLIGHT_MS) land(isHit = true, isDodging)
            else if (flight > MAX_FLIGHT_MS) land(isHit = false, isDodging)
        }
        return isNew
    }

    private fun land(isHit: Boolean, isDodging: Boolean) {
        isFlying = false
        if (!isDodging) return
        val result = if (isHit) 1.0 else 0.0
        if (wasTurning) turningRisk += (result - turningRisk) * RISK_RATE else steadyRisk += (result - steadyRisk) * RISK_RATE
    }

    private companion object {
        const val ACTIVE_MS = 1500L

        /** Durées de vol possibles : un hameçon met environ 250 ms à faire sept blocs. */
        const val MIN_FLIGHT_MS = 50L
        const val MAX_FLIGHT_MS = 600L

        /** Poids du dernier lancer dans chaque moyenne. */
        const val RHYTHM_RATE = 0.35
        const val RISK_RATE = 0.25
    }
}
