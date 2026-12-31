package best.spaghetcodes.kira.core

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.core.CameraDirector.Actor
import net.minecraft.block.material.Material
import net.minecraft.client.renderer.GlStateManager
import net.minecraft.entity.Entity
import net.minecraft.init.Blocks
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import net.minecraftforge.client.GuiIngameForge
import net.minecraftforge.client.event.DrawBlockHighlightEvent
import net.minecraftforge.client.event.EntityViewRenderEvent
import net.minecraftforge.client.event.RenderGameOverlayEvent
import net.minecraftforge.client.event.RenderGameOverlayEvent.ElementType
import net.minecraftforge.fml.common.eventhandler.EventPriority
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent
import net.minecraftforge.fml.common.gameevent.TickEvent

/**
 * Caméra cinématique : filme le bot pendant qu'il joue, comme un spectateur le ferait.
 *
 * [CameraDirector] décide d'où elle filme, et cet objet l'applique au jeu. Seule l'image change : le joueur garde
 * son regard, sa visée et ce qu'il envoie au serveur. De ses barres, il ne reste que la vie, dessinée par
 * `LifeHud`. Il retrouve le tout dès
 * que le bot s'arrête.
 */
object CameraController {

    private const val BEHIND_PLAYER = 1
    private const val TICKS_PER_SECOND = 20

    /** Ce qui entoure les cœurs, et qu'elle cache. */
    private val HIDDEN = setOf(
        ElementType.HOTBAR, ElementType.EXPERIENCE, ElementType.JUMPBAR,
        ElementType.ARMOR, ElementType.FOOD, ElementType.HEALTHMOUNT, ElementType.AIR
    )

    /** Ce que la caméra remplace, à remettre ensuite. */
    private class OwnView(val perspective: Int, val hasCrosshair: Boolean)

    private val director = CameraDirector(::isSolid)
    private var ownView: OwnView? = null

    /** L'heure du jeu, en ticks. C'est d'après elle qu'il place les joueurs : avec une autre horloge, l'image tremblerait. */
    private var ticks = 0
    private var filmedAt = 0.0

    /** Vrai le temps d'une image, quand le nom de l'objet pris en main est caché. */
    private var isItemNameHidden = false

    /** La dernière image filmée, ou null si le joueur a sa propre vue. */
    @JvmStatic
    var view: View? = null
        private set

    val isFilming: Boolean
        get() = ownView != null && mc.gameSettings.thirdPersonView == BEHIND_PLAYER

    @SubscribeEvent
    fun onClientTick(event: TickEvent.ClientTickEvent) {
        if (event.phase != TickEvent.Phase.END) return
        ticks++
        if (Kira.settings.cinematicCamera && Bot.isRunning && mc.theWorld != null) start() else stop()
    }

    private fun start() {
        if (ownView == null) {
            ownView = OwnView(mc.gameSettings.thirdPersonView, GuiIngameForge.renderCrosshairs)
            director.restart()
        }
        mc.gameSettings.thirdPersonView = BEHIND_PLAYER
        GuiIngameForge.renderCrosshairs = false
    }

    private fun stop() {
        val ownView = ownView ?: return
        mc.gameSettings.thirdPersonView = ownView.perspective
        GuiIngameForge.renderCrosshairs = ownView.hasCrosshair
        this.ownView = null
        view = null
    }

    @SubscribeEvent
    fun onCameraSetup(event: EntityViewRenderEvent.CameraSetup) {
        val player = mc.thePlayer
        if (!isFilming || event.entity !== player) {
            view = null
            return
        }
        val moment = event.renderPartialTicks
        val opponent = Bot.match?.opponent?.takeIf { it.isEntityAlive && it.worldObj === player.worldObj }
        val now = ticks + moment
        director.aspect = mc.displayWidth.toDouble() / mc.displayHeight
        director.distanceScale = Kira.settings.cameraDistance.toDouble()
        val view = director.film(
            player.asActor(moment), opponent?.asActor(moment), player.rotationYaw.toDouble(), (now - filmedAt) / TICKS_PER_SECOND
        )
        filmedAt = now
        this.view = view

        event.yaw = (view.yaw % 360).toFloat() + 180
        event.pitch = view.pitch.toFloat()
        event.roll = 0f
        // Repart de zéro : ni le balancement de la marche, ni les secousses des coups reçus. Le jeu place ensuite tout
        // le reste autour des yeux du joueur
        val eyes = view.see(player.placeAt(moment).up(player.eyeHeight.toDouble()))
        GlStateManager.loadIdentity()
        GlStateManager.translate(eyes.x, eyes.y, -eyes.z)
        // Le jeu ne refait la liste de ce qui est visible que si le joueur bouge ou tourne la tête
        mc.renderGlobal.setDisplayListEntitiesDirty()
    }

    /** Le jeu élargit l'image quand le joueur court, et la resserre quand il bande son arc. Pas ici. */
    @SubscribeEvent
    fun onFieldOfView(event: EntityViewRenderEvent.FOVModifier) {
        if (isFilming) event.fov = CameraDirector.FIELD_OF_VIEW.toFloat()
    }

    /** Le contour noir du bloc visé n'a pas plus de sens que le viseur, vu d'ailleurs. */
    @SubscribeEvent
    fun onBlockOutline(event: DrawBlockHighlightEvent) {
        if (isFilming) event.isCanceled = true
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    fun onOverlay(event: RenderGameOverlayEvent.Pre) {
        if (isFilming && event.type in HIDDEN) event.isCanceled = true
    }

    /**
     * Le nom de l'objet pris en main s'écrit au-dessus de la barre d'objets, sans événement pour le retirer. L'option du
     * jeu qui l'affiche est donc coupée, mais seulement pendant le dessin : elle est enregistrée avec les autres.
     */
    @SubscribeEvent
    fun onRenderTick(event: TickEvent.RenderTickEvent) {
        if (event.phase == TickEvent.Phase.START) {
            if (!isFilming || !mc.gameSettings.heldItemTooltips) return
            mc.gameSettings.heldItemTooltips = false
            isItemNameHidden = true
        } else if (isItemNameHidden) {
            mc.gameSettings.heldItemTooltips = true
            isItemNameHidden = false
        }
    }

    private fun Entity.asActor(moment: Double) = Actor(placeAt(moment), height.toDouble())

    /** Où le jeu dessine ce joueur entre deux ticks. */
    private fun Entity.placeAt(moment: Double) = Point(
        lastTickPosX + (posX - lastTickPosX) * moment,
        lastTickPosY + (posY - lastTickPosY) * moment,
        lastTickPosZ + (posZ - lastTickPosZ) * moment
    )

    /** Vrai si un bloc boucherait la vue. Les barrières invisibles qui entourent les arènes laissent passer la caméra. */
    private fun isSolid(point: Point): Boolean {
        val world = mc.theWorld ?: return false
        val pos = BlockPos(point.x, point.y, point.z)
        val state = world.getBlockState(pos)
        val block = state.block
        if (block.material === Material.air || block === Blocks.barrier) return false
        val box = block.getCollisionBoundingBox(world, pos, state) ?: return false
        return box.isVecInside(Vec3(point.x, point.y, point.z))
    }
}
