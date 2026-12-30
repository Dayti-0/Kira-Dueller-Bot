package best.spaghetcodes.kira.core

import best.spaghetcodes.kira.bot.Bot
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraftforge.client.event.EntityViewRenderEvent
import net.minecraftforge.fml.common.eventhandler.EventPriority
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent
import net.minecraftforge.fml.common.gameevent.TickEvent

/**
 * Rend fluides les mouvements de tête du bot, dans la vue normale. [CameraController] a sa propre caméra.
 *
 * Seule l'image change : [SmoothLook] ne remplace le regard du joueur que le temps de la dessiner. Le bot vise, frappe
 * et parle au serveur avec le vrai.
 */
object LookSmoother {

    /** Le vrai regard du joueur, mis de côté pendant le dessin d'une image. */
    private class OwnLook(val player: EntityPlayerSP) {
        private val yaw = player.rotationYaw
        private val pitch = player.rotationPitch
        private val prevYaw = player.prevRotationYaw
        private val prevPitch = player.prevRotationPitch

        fun restore() {
            player.rotationYaw = yaw
            player.rotationPitch = pitch
            player.prevRotationYaw = prevYaw
            player.prevRotationPitch = prevPitch
        }
    }

    private val look = SmoothLook()
    private var ownLook: OwnLook? = null

    private var player: EntityPlayerSP? = null
    private var lastPlace = Point(0.0, 0.0, 0.0)

    /** Le bot tourne encore la tête à la fin du tick : il faut passer après lui. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onClientTick(event: TickEvent.ClientTickEvent) {
        if (event.phase != TickEvent.Phase.END) return
        val player = mc.thePlayer
        if (player == null || !Bot.isRunning) {
            this.player = null
            return
        }
        val place = Point(player.posX, player.posY, player.posZ)
        // Dans un autre monde, ou téléporté, le joueur regarde ailleurs d'un coup : rien à lisser
        if (player !== this.player || (place - lastPlace).length > TELEPORT) look.restart()
        this.player = player
        lastPlace = place
        look.tick(player.rotationYaw.toDouble(), player.rotationPitch.toDouble())
    }

    /** Le premier évènement de chaque image du monde, une fois que le jeu sait ce qu'il y a sous le viseur. */
    @SubscribeEvent
    fun onFieldOfView(event: EntityViewRenderEvent.FOVModifier) {
        val player = player ?: return
        if (ownLook != null || event.entity !== player) return
        if (CameraController.isFilming) return look.restart()
        ownLook = OwnLook(player)
        val shown = look.show(player.rotationYaw.toDouble(), player.rotationPitch.toDouble(), event.renderPartialTicks)
        player.rotationYaw = shown.yaw.toFloat()
        player.rotationPitch = shown.pitch.toFloat()
        player.prevRotationYaw = player.rotationYaw
        player.prevRotationPitch = player.rotationPitch
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    fun onRenderTick(event: TickEvent.RenderTickEvent) {
        if (event.phase != TickEvent.Phase.END) return
        ownLook?.restore()
        ownLook = null
    }

    /** En blocs par tick. Aucun coup ne projette aussi vite. */
    private const val TELEPORT = 4.0
}
