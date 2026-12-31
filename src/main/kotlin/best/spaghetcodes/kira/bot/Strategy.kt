package best.spaghetcodes.kira.bot

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.player.FireAvoidance
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.Settings
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Task
import best.spaghetcodes.kira.utils.Tasks
import net.minecraft.entity.player.EntityPlayer

/**
 * Façon de jouer un mode.
 *
 * Une nouvelle instance est créée à chaque partie : aucun compteur ni verrou ne peut déborder
 * d'un combat sur le suivant. Tout est appelé sur le thread du jeu.
 */
abstract class Strategy(protected val match: Match) {

    protected val settings: Settings
        get() = Kira.settings

    /** Le duel commence. L'adversaire n'est pas forcément déjà visible. */
    open fun onStart() {}

    open fun onOpponentFound() {}

    /** Remplace [onTick] tant que l'adversaire n'est pas visible. */
    open fun onSearch(player: EntityPlayer) {}

    /** Appelé deux fois par tick (début et fin) tant que l'adversaire est visible. */
    abstract fun onTick(player: EntityPlayer, opponent: EntityPlayer, distance: Float)

    /** Appelé après [onTick] : corrige les touches pour ne pas marcher dans le feu ni la lave. */
    open fun avoidFire(player: EntityPlayer, opponent: EntityPlayer?) = FireAvoidance.tick(player, opponent)

    /** Faux pour rester au pied d'une marche, dont le haut est à la hauteur [top], au lieu de sauter dessus. */
    open fun mayClimb(player: EntityPlayer, opponent: EntityPlayer, top: Double): Boolean = true

    /** Un coup a touché. Sert surtout à relancer le sprint : pas appelé si bloquer à l'épée vient de le faire. */
    open fun onHitLanded() = zTap()

    /** Un coup a blessé sans repousser, et le serveur a coupé la course : il faut la relancer avant le prochain. */
    open fun onSprintLost() = Movement.wTap()

    /** Faux tant que la stratégie se sert de la canne, de l'arc ou d'un autre objet : bloquer à l'épée la gênerait. */
    open val areHandsFree: Boolean
        get() = true

    /** Faux si s'accroupir sert à autre chose qu'à provoquer un adversaire qui s'enfuit. */
    open val maySneak: Boolean
        get() = true

    /** Ce que le bot est en train de faire, en quelques mots : pour relire le duel, sans effet sur lui. */
    open fun gestures(): List<String> = emptyList()

    /** Garde le nom des gestes en cours. */
    protected fun ongoing(vararg gestures: Pair<String, Boolean>): List<String> = gestures.filter { it.second }.map { it.first }

    /** Le duel est terminé. [won] vaut null si le résultat est inconnu, par exemple après un départ. */
    open fun onEnd(won: Boolean?) {}

    protected fun now(): Long = Clock.now()

    /** Distance à l'adversaire en ce moment, sans la hauteur. Très grande s'il n'est pas visible. */
    protected fun distanceToOpponent(): Float {
        val player = mc.thePlayer ?: return Float.MAX_VALUE
        return match.opponent?.let { EntityUtils.getDistanceNoY(player, it) } ?: Float.MAX_VALUE
    }

    /** Un court instant après le coup, lâche « avancer » : c'est ce réglage qui gagne le plus de duels simulés. */
    protected fun zTap() = Movement.wTap(Z_TAP_MS, Z_TAP_DELAY_MS)

    /** Prévoit un geste, abandonné d'office si le combat se termine avant. */
    protected fun after(delayMs: Int, action: () -> Unit): Task = Tasks.match.after(delayMs, action)

    private companion object {
        const val Z_TAP_DELAY_MS = 100
        const val Z_TAP_MS = 50
    }
}
