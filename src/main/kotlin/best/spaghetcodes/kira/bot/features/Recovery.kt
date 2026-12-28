package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.utils.Clock

/**
 * Dit quand il vaut mieux se tenir à l'écart que se battre, pour laisser la vie remonter.
 *
 * Elle remonte aussi vite pour les deux joueurs : attendre ne sert qu'à celui qui en a le moins, et seulement là
 * où elle remonte vraiment. Ne dépend pas de Minecraft.
 */
class Recovery(private val now: () -> Long = Clock::now) {

    var isUnderway = false
        private set

    private var mine = Float.NaN

    /** Début de l'attente, ou dernière fois où la vie a remonté depuis. */
    private var waitingSince = 0L
    private var isUseless = false

    /**
     * À appeler à chaque passage. Vrai s'il faut se tenir à l'écart.
     *
     * @param mine vie du joueur, [his] celle de l'adversaire
     * @param timeLeftMs temps qui reste avant l'égalité
     */
    fun update(mine: Float, his: Float, timeLeftMs: Long, targetHearts: Int): Boolean {
        if (!isUnderway || mine > this.mine) waitingSince = now()
        if (now() - waitingSince > PROOF_MS) isUseless = true
        this.mine = mine
        val target = targetHearts.coerceIn(5, 10) * 2f
        val isBehind = his - mine >= LEAD && mine < (if (isUnderway) target else LOW)
        isUnderway = isBehind && !isUseless && timeLeftMs > CLOSING_MS
        return isUnderway
    }

    private companion object {
        /** Un peu plus de quatre cœurs : deux ou trois coups d'épée avant de perdre. */
        const val LOW = 8.5f

        /** Un cœur d'avance à l'adversaire ne justifie plus d'attendre. */
        const val LEAD = 2f

        /** Un demi-cœur revient toutes les quatre à huit secondes. Au double, c'est que rien ne revient. */
        const val PROOF_MS = 16_000L

        /** Une égalité n'est pas une victoire : la dernière minute sert à conclure. */
        const val CLOSING_MS = 60_000L
    }
}
