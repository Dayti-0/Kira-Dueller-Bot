package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.utils.RandomUtils

/** L'envie de faire un geste inutile : de temps en temps seulement, sinon il lasse. */
object Whim {

    /** Pour l'essai en jeu, qui n'a pas le temps d'attendre le hasard. */
    var isConstant = false

    /** Vrai [percent] fois sur cent. */
    fun strikes(percent: Int): Boolean = isConstant || RandomUtils.randomIntInRange(1, 100) <= percent
}
