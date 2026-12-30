package best.spaghetcodes.kira.core

import kotlin.math.exp

/** Une valeur qui rejoint sa cible en douceur, sans la dépasser, à la même allure quel que soit le nombre d'images par seconde. */
internal class Glide {
    var value = 0.0
    private var speed = 0.0

    fun set(value: Double) {
        this.value = value
        speed = 0.0
    }

    /** [seconds] est à peu près le retard pris sur une cible qui avance. */
    fun follow(target: Double, seconds: Double, dt: Double, fastest: Double = Double.MAX_VALUE) {
        val pull = 2 / seconds
        val gap = (value - target).coerceIn(-fastest * seconds, fastest * seconds)
        val goal = value - gap
        val push = (speed + pull * gap) * dt
        val fade = exp(-pull * dt)
        value = goal + (gap + push) * fade
        speed = (speed - pull * push) * fade
    }
}
