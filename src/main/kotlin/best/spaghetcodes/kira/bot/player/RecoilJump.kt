package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.utils.EntityUtils
import net.minecraft.entity.player.EntityPlayer

/**
 * Saute à l'instant où un coup d'épée arrive, pour moins reculer.
 *
 * Un saut en courant pousse vers l'avant et remplace la montée donnée par le coup : le bot recule moins, retombe
 * plus vite, et rend le coup plus tôt. Un seul tick plus tard, le coup l'a déjà soulevé et le saut n'a plus lieu.
 */
object RecoilJump {

    /** À appeler au début de chaque tick, une fois les touches choisies : le jeu les lit juste après. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer) {
        if (player.hurtTime != JUST_HURT || !player.onGround || player.isUsingItem) return
        // Sans avancer, le saut ne pousserait pas vers l'adversaire
        if (!Keys.isDown(Key.FORWARD)) return
        // De plus loin, c'est une flèche ou la canne
        if (EntityUtils.getDistanceNoY(player, opponent) < SWORD_REACH) Keys.force(Key.JUMP, true)
    }

    /** Valeur que le jeu donne à un joueur blessé, avant de la faire descendre à chaque tick. */
    private const val JUST_HURT = 10

    /** Le coup part à trois blocs, mais les deux joueurs bougent avant qu'il ne se voie. */
    private const val SWORD_REACH = 5f
}
