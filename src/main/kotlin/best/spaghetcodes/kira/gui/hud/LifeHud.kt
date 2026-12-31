package best.spaghetcodes.kira.gui.hud

import best.spaghetcodes.kira.core.CameraController
import best.spaghetcodes.kira.core.KiraLog
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.gui.Screens
import best.spaghetcodes.kira.gui.render.Canvas
import best.spaghetcodes.kira.gui.render.GlRenderer
import best.spaghetcodes.kira.utils.Clock
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.potion.Potion
import net.minecraftforge.client.event.RenderGameOverlayEvent
import net.minecraftforge.fml.common.eventhandler.EventPriority
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent

/** Remplace les cœurs du jeu par ceux de [LifeBar] pendant que [CameraController] filme. */
object LifeHud {

    /** Au-delà, la caméra s'est arrêtée entre-temps : ce qui a changé depuis n'est pas à animer. */
    private const val LONGEST_PAUSE_MS = 1000L

    private val canvas = Canvas(Screens.atlas)
    private val motion = LifeMotion()
    private var drawnAt = 0L
    private var hasFailed = false

    /** Le jeu ne dessine ses cœurs que s'il y a une vie à montrer : ceux-ci suivent la même règle. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    fun onHearts(event: RenderGameOverlayEvent.Pre) {
        if (event.type != RenderGameOverlayEvent.ElementType.HEALTH || hasFailed || !CameraController.isFilming) return
        try {
            draw(mc.thePlayer)
            event.isCanceled = true
        } catch (e: Exception) {
            // Le jeu reprend alors ses propres cœurs
            hasFailed = true
            KiraLog.error("Erreur d'affichage, cœurs du jeu remis jusqu'au prochain lancement", e)
        }
    }

    private fun draw(player: EntityPlayer) {
        val now = Clock.now()
        if (now - drawnAt > LONGEST_PAUSE_MS) motion.restart()
        motion.advance(player.life(), (now - drawnAt) / 1000.0)
        drawnAt = now
        canvas.begin(mc.displayWidth, mc.displayHeight, LifeBar.scale(mc.displayWidth, mc.displayHeight))
        LifeBar.draw(canvas, motion)
        GlRenderer.draw(canvas.list, Screens.atlas)
    }

    private fun EntityPlayer.life() = Life(
        health.toDouble(), maxHealth.toDouble(), absorptionAmount.toDouble(),
        isPotionActive(Potion.poison), isPotionActive(Potion.wither), isPotionActive(Potion.regeneration)
    )
}
