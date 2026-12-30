package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.utils.Clock

/**
 * Bloque à l'épée le temps qu'une flèche arrive : elle fait alors deux fois moins de dégâts.
 *
 * Un joueur qui bloque marche cinq fois moins vite et ne frappe plus : la parade ne dure que le nécessaire.
 */
class SwordParry {

    private var startedAt = 0L
    private var endsAt = 0L

    /** Vrai du début à la fin de la parade. */
    val isActive: Boolean
        get() = endsAt != 0L && Mouse.isRightDown && Inventory.isHolding("sword")

    val isPossible: Boolean
        get() = !Mouse.isRightDown && Inventory.isHolding("sword")

    /** Durée de la parade en cours, en millisecondes. */
    val lastsFor: Long
        get() = if (isActive) Clock.now() - startedAt else 0L

    /** À appeler à chaque passage : relâche quand la flèche est passée. */
    fun update() {
        if (endsAt != 0L && (!isActive || Clock.now() >= endsAt)) stop()
    }

    /** Bloque pendant encore [durationMs] millisecondes. */
    fun hold(durationMs: Long) {
        val now = Clock.now()
        if (!isActive) {
            if (!isPossible) return
            startedAt = now
            Mouse.rightClick(MAX_MS)
        }
        endsAt = now + durationMs
    }

    fun stop() {
        if (isActive) Mouse.releaseRight()
        endsAt = 0L
    }

    private companion object {
        /** Quoi qu'il arrive, le bouton est relâché au bout de ce temps. */
        const val MAX_MS = 1500
    }
}
