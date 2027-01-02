package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.utils.Clock

/**
 * Décide de laisser un archer vider son carquois de loin, plutôt que de courir vers lui sous ses flèches.
 *
 * Il recule en tirant : traverser les derniers mètres prend cinq secondes, soit quatre flèches, et de près une sur deux
 * touche. Au-delà de seize blocs, presque toutes s'évitent. Le bot reste donc au loin tant que l'arc sert, et attaque dès
 * qu'il ne sert plus. Celui qui vient au contact trouve l'épée.
 */
class OutOfRange(private val watch: OpponentWatch) {

    private var since = 0L
    private var metAt = -CONTACT_MS

    var isWanted = false
        private set

    /** À appeler à chaque passage, après [OpponentWatch.update]. */
    fun update(distance: Float) {
        val now = Clock.now()
        if (distance < CONTACT) metAt = now
        val isShooting = watch.usedBowWithin(BOW_AWAY_MS)
        if (isShooting && since == 0L) since = now
        isWanted = isShooting && distance > FIGHT_DISTANCE && now - metAt >= CONTACT_MS && now - since < MAX_MS
    }

    private companion object {
        /** Sans arc en main depuis ce temps, il n'a plus de flèches, ou préfère l'épée. */
        const val BOW_AWAY_MS = 3000L

        /** Plus près, lui tourner le dos coûterait plus que de finir la course. */
        const val FIGHT_DISTANCE = 10f

        /** Le combat à l'épée engagé, le bot ne le lâche pas parce qu'un coup les a séparés. */
        const val CONTACT = 4f
        const val CONTACT_MS = 5000L

        /** Un carquois qui dure plus que cela ne se videra pas. */
        const val MAX_MS = 60_000L
    }
}
