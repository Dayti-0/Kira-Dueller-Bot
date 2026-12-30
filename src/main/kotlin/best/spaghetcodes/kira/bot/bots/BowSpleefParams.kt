package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.bot.tuning.paramSpace

/** Réglages du mode Bow Spleef. */
class BowSpleefParams(v: ParamValues) {
    /** Distance gardée avec l'adversaire, en blocs. */
    val spleefDistance by v.float

    companion object {

        val BOW_SPLEEF = paramSpace("bowspleef_tuner.json") {
            param("spleefDistance", 6, 14, 1, 9)
        }
    }
}
