package best.spaghetcodes.kira.core

/**
 * Le regard du bot, tel que l'image le montre : sans à-coups, avec un léger retard.
 *
 * Le bot ne tourne la tête que deux fois par tick, soit quarante fois par seconde, et s'arrête net dès qu'il vise
 * juste. Montré tel quel, son regard avance par saccades. Celui-ci le suit image par image.
 */
class SmoothLook {

    /** Angles du jeu, en degrés. */
    class Look(val yaw: Double, val pitch: Double)

    private val yaw = Glide()
    private val pitch = Glide()

    /** Le regard du bot à la fin des deux derniers ticks. */
    private var before: Look? = null
    private var now: Look? = null

    private var ticks = 0

    /** L'heure de la dernière image, en ticks, ou null si la prochaine est la première. */
    private var shownAt: Double? = null

    /** Oublie tout : la prochaine image montre le regard là où il est. */
    fun restart() {
        before = null
        now = null
        shownAt = null
    }

    /** À appeler à la fin de chaque tick, quand le bot a fini de tourner la tête. */
    fun tick(yaw: Double, pitch: Double) {
        ticks++
        before = now
        now = Look(yaw, pitch)
    }

    /**
     * Le regard à montrer sur l'image suivante.
     *
     * @param yaw regard du joueur en ce moment, déjà tourné par la souris s'il s'en sert
     * @param moment part du tick en cours déjà passée, de 0 à 1
     */
    fun show(yaw: Double, pitch: Double, moment: Double): Look {
        // Ce que le bot a tourné pendant le dernier tick s'étale sur toute la durée du suivant
        val left = 1 - moment
        val wantedYaw = yaw - turn(before?.yaw, now?.yaw) * left
        val wantedPitch = pitch - turn(before?.pitch, now?.pitch) * left

        val time = ticks + moment
        val seconds = shownAt?.let { (time - it) / TICKS_PER_SECOND }
        shownAt = time
        if (seconds == null) {
            this.yaw.set(wantedYaw)
            this.pitch.set(wantedPitch)
        } else {
            // Le serveur peut compter le même angle avec un tour de plus ou de moins
            this.yaw.value = wantedYaw - turn(this.yaw.value, wantedYaw)
            val dt = seconds.coerceIn(0.0, LONGEST_STEP)
            this.yaw.follow(wantedYaw, FOLLOW_SECONDS, dt)
            this.pitch.follow(wantedPitch, FOLLOW_SECONDS, dt)
        }
        return Look(this.yaw.value, this.pitch.value)
    }

    private fun turn(from: Double?, to: Double?) = if (from == null || to == null) 0.0 else Math.IEEEremainder(to - from, 360.0)

    private companion object {
        const val TICKS_PER_SECOND = 20
        const val LONGEST_STEP = 0.1

        /** Plus long, le viseur s'écarterait trop de l'adversaire. Plus court, les saccades reviendraient. */
        const val FOLLOW_SECONDS = 0.1
    }
}
