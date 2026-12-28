package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.utils.RandomUtils

/** Côté vers lequel se décaler. */
enum class Side {
    LEFT, RIGHT;

    val opposite: Side
        get() = if (this == LEFT) RIGHT else LEFT

    companion object {
        fun left(isLeft: Boolean): Side = if (isLeft) LEFT else RIGHT

        fun random(): Side = if (RandomUtils.randomIntInRange(0, 1) == 1) RIGHT else LEFT
    }
}
