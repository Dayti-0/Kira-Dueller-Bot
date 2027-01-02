package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.utils.Clock
import net.minecraft.entity.player.EntityPlayer

/** Reconnaît un adversaire monté sur ses blocs, hors de portée de l'épée. */
class Perch {

    private var since = 0L

    /** Vrai s'il est là-haut depuis un moment : celui qu'un coup a projeté en l'air retombe tout de suite. */
    val isOccupied: Boolean
        get() = since != 0L && Clock.now() - since >= SETTLED_MS

    /** À appeler à chaque passage. */
    fun update(player: EntityPlayer, opponent: EntityPlayer) {
        // Plus haut sur le terrain lui-même, il y a un chemin pour le rejoindre
        val isUp = opponent.posY - player.posY >= HEIGHT && (!opponent.onGround || Cover.isUnder(opponent))
        if (!isUp) since = 0L else if (since == 0L) since = Clock.now()
    }

    private companion object {
        const val HEIGHT = 2.4
        const val SETTLED_MS = 600L
    }
}
