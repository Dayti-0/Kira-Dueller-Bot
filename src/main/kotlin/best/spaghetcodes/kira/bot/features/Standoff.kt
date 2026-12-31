package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.Vec3

/**
 * Tient tête à un adversaire perché sur ses blocs, hors de portée de l'épée.
 *
 * Il finit toujours par redescendre. D'ici là, le bot reste au loin et lui tire dessus, mais seulement quand il voit son
 * corps : de trop près, toutes les flèches se plantent sous ses blocs. Sans flèche, ou sans rien à viser, il attend.
 * Il ne s'arrête jamais de bouger : le serveur le croirait parti.
 */
class Standoff(private val bow: BowShooter) {

    private var since = 0L

    /** À appeler à chaque passage tant que l'adversaire est perché, une fois les flèches esquivées. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        val now = Clock.now()
        if (since == 0L) {
            since = now
            Movement.stopJumping()
            Aim.heldYaw = null
        }
        Mouse.stopClicking()
        val hasArrows = Inventory.has("bow") && Inventory.count("arrow") > 0
        // L'adversaire attend peut-être lui aussi : se montrer de temps en temps lui donne envie de descendre
        val isLuring = (now - since) % (WAIT_MS + LURE_MS) >= WAIT_MS
        keepAt(distance, if (isLuring) LURE_DISTANCE else if (hasArrows) VIEW_DISTANCE else WAIT_DISTANCE)
        Strafe.wander()
        if (bow.isBusy || Mouse.isRightDown) return
        if (hasArrows && distance in SHOT_DISTANCE && isInView(player, opponent)) bow.shoot()
        else if (!Inventory.isHolding("sword")) Inventory.select("sword")
    }

    fun stop() {
        if (since == 0L) return
        since = 0L
        Strafe.stop()
        Movement.stopBackward()
        Movement.startForward()
    }

    /** Rien entre les yeux du bot et le milieu de son corps, là où vont les flèches. */
    fun isInView(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        val body = Vec3(opponent.posX, opponent.posY + BODY_CENTER, opponent.posZ)
        return mc.theWorld.rayTraceBlocks(eyes, body, false, true, false) == null
    }

    private fun keepAt(distance: Float, wanted: Float) {
        if (distance < wanted) Movement.startBackward() else Movement.stopBackward()
        if (distance > wanted + SLACK) Movement.startForward() else Movement.stopForward()
    }

    private companion object {
        const val BODY_CENTER = 0.9

        /** D'où l'on voit par-dessus le bord de ses blocs, et portée où une flèche touche encore souvent. */
        const val VIEW_DISTANCE = 20f
        val SHOT_DISTANCE = 6f..30f

        /** Assez loin pour voir venir ses flèches. */
        const val WAIT_DISTANCE = 26f
        const val SLACK = 4f

        const val LURE_DISTANCE = 10f
        const val WAIT_MS = 40_000L
        const val LURE_MS = 10_000L
    }
}
