package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.RandomUtils
import net.minecraft.entity.player.EntityPlayer
import kotlin.math.abs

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

/** Repère un face-à-face figé : l'écart ne change plus de [step] blocs pendant [delayMs]. */
class StallDetector(private val step: Float, private val delayMs: Int) {
    private var reference = 0f
    private var since = 0L

    /** À appeler à chaque passage. Ne répond oui qu'une fois par période. */
    fun isStalled(distance: Float): Boolean {
        val now = Clock.now()
        if (since == 0L || abs(distance - reference) >= step) {
            reference = distance
            since = now
        }
        if (now - since < delayMs) return false
        since = now
        return true
    }
}

object Strafe {

    /** À l'épée seule, le bot court tout droit plus près : se décaler ralentit l'approche. */
    const val MIN_DISTANCE = 6.5f

    /** Se décale vers [side], sans pas de côté aléatoires. */
    fun towards(side: Side) {
        Movement.stopRandomStrafe()
        when (side) {
            Side.LEFT -> { Movement.stopRight(); Movement.startLeft() }
            Side.RIGHT -> { Movement.stopLeft(); Movement.startRight() }
        }
    }

    /** Change de côté tout seul de temps en temps. */
    fun wander() = Movement.startRandomStrafe(1000, 2000)

    /**
     * En plein duel, à toute distance, quand le bot a une canne. Juste après avoir touché, courir droit suit l'adversaire projeté et garde
     * l'élan du coup suivant. Changer de côté plus vite fait perdre : 50 % de duels simulés gagnés au lieu de 61 %.
     */
    fun around(opponent: EntityPlayer, distance: Float) {
        if (distance < MIN_DISTANCE && opponent.hurtTime > 0) stop() else wander()
    }

    /**
     * À l'épée seule : de près, seulement tant que le bot est rouge d'un coup reçu, pour que le suivant le manque plus
     * souvent. En simulation, le faire tout le temps ferait perdre en Combo, et même cela coûterait des duels en Boxing.
     */
    fun whenHit(player: EntityPlayer, distance: Float) {
        if (distance < MIN_DISTANCE && player.hurtTime == 0) stop() else wander()
    }

    fun stop() {
        Movement.stopRandomStrafe()
        Movement.clearLeftRight()
    }
}
