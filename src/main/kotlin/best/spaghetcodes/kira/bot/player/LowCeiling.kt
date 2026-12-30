package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.core.mc
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.AxisAlignedBB

/**
 * Saute sans arrêt en courant sous un plafond bas, comme le trou de deux blocs ouvert dans un mur de trois.
 *
 * Chaque saut donne un coup d'accélérateur. Sous un plafond, la tête le touche aussitôt et le joueur retombe en trois
 * ticks au lieu de douze : il va presque deux fois plus vite qu'en courant.
 */
object LowCeiling {

    /** À appeler à chaque demi-tick, une fois les touches choisies. */
    fun tick(player: EntityPlayer) {
        // Frapper un bloc sans toucher le sol prend cinq fois plus de temps
        if (Mouse.isDigging || Keys.hasReflex || !Keys.isHeld(Key.FORWARD) || !player.isSprinting) return
        if (player.isUsingItem || player.isInWater) return
        when {
            // Garder la touche enfoncée ne ferait sauter qu'une fois tous les dix ticks : il faut la relâcher en l'air
            isLow(player, player.entityBoundingBox) -> Keys.force(Key.JUMP, player.onGround)
            // En plein saut, il se cognerait au bord du plafond au lieu de passer dessous
            Keys.isHeld(Key.JUMP) && player.onGround && isEntranceAhead(player) -> Keys.force(Key.JUMP, false)
        }
    }

    private fun isEntranceAhead(player: EntityPlayer): Boolean {
        val direction = Movement.direction(player) ?: return false
        return (1..PROBES).asSequence()
            .map { player.entityBoundingBox.offset(direction.xCoord * it * PROBE, 0.0, direction.zCoord * it * PROBE) }
            .takeWhile { mc.theWorld.getCollidingBoundingBoxes(player, it).isEmpty() }
            .any { isLow(player, it) }
    }

    /** Vrai s'il y a un plafond juste au-dessus de cet endroit. */
    private fun isLow(player: EntityPlayer, body: AxisAlignedBB): Boolean {
        val above = AxisAlignedBB(body.minX, body.maxY, body.minZ, body.maxX, body.maxY + LOW, body.maxZ)
        return mc.theWorld.getCollidingBoundingBoxes(player, above).isNotEmpty()
    }

    /** Place au-dessus de la tête en deçà de laquelle un saut est coupé assez tôt pour faire gagner de la vitesse. */
    private const val LOW = 0.5

    /** Un saut en courant fait un peu plus de trois blocs. */
    private const val PROBE = 0.5
    private const val PROBES = 7
}
