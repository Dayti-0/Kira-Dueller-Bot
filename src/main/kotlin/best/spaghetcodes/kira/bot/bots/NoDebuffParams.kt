package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.bot.tuning.paramSpace

/** Réglages du mode NoDebuff. Vie en points, distances en blocs. */
class NoDebuffParams(v: ParamValues) {
    val healHealth by v.float
    val doubleHealHealth by v.float
    val refillDistance by v.float
    val chasePearlDistance by v.float

    companion object {

        val NODEBUFF = paramSpace("nodebuff_tuner.json") {
            param("healHealth", 7, 13, 1, 10)
            param("doubleHealHealth", 3, 7, 1, 5)
            param("refillDistance", 6, 12, 1, 9)
            param("chasePearlDistance", 14, 24, 1, 20)
        }
    }
}
