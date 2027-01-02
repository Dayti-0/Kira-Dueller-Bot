package best.spaghetcodes.kira.bot.player

/**
 * Clics que la cadence réglée permet de donner en avance.
 *
 * Elle se remplit à la cadence réglée, et chaque clic en prend un. Le bot peut donc cliquer plusieurs ticks de suite quand
 * un coup peut porter, puis moins ensuite : sa moyenne reste celle des réglages.
 */
class ClickReserve {

    private var clicks = MAX_CLICKS

    /** Vrai s'il reste un clic d'avance. */
    val isReady: Boolean
        get() = clicks >= 1

    /** À appeler une fois par tick. */
    fun refill(clicksPerSecond: IntRange) {
        clicks = (clicks + (clicksPerSecond.first + clicksPerSecond.last) / 2.0 / TICKS_PER_SECOND).coerceAtMost(MAX_CLICKS)
    }

    fun spend() {
        clicks--
    }

    private companion object {
        const val TICKS_PER_SECOND = 20
        const val MAX_CLICKS = 3.0
    }
}
