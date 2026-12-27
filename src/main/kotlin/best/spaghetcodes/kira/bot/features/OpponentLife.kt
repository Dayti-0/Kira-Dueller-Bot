package best.spaghetcodes.kira.bot.features

/**
 * Vie de l'adversaire, telle que le serveur l'annonce.
 *
 * Certains serveurs la cachent, et elle ne bouge alors jamais. Elle se devine dans ce cas d'après les coups
 * échangés : les deux joueurs ont le même équipement, donc un coup coûte autant à l'un qu'à l'autre.
 */
class OpponentLife {

    private var told = Float.NaN
    private var isTold = false
    private var hitsLanded = 0

    private var mine = Float.NaN
    private var lost = 0f
    private var losses = 0

    val value: Float
        get() = if (isTold || losses == 0) told else (FULL - hitsLanded * lost / losses).coerceIn(1f, FULL)

    /**
     * À appeler à chaque passage.
     *
     * @param mine vie du joueur
     * @param told vie de l'adversaire d'après le serveur
     * @param hitsLanded coups d'épée donnés depuis le début du duel
     */
    fun update(mine: Float, told: Float, hitsLanded: Int) {
        if (!this.told.isNaN() && told != this.told) isTold = true
        this.told = told
        this.hitsLanded = hitsLanded
        if (mine < this.mine) {
            lost += this.mine - mine
            losses++
        }
        this.mine = mine
    }

    private companion object {
        const val FULL = 20f
    }
}
