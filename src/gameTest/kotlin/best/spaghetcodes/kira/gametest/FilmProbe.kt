package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.core.mc
import net.minecraft.client.renderer.ActiveRenderInfo
import net.minecraft.entity.Entity
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import net.minecraftforge.client.event.RenderGameOverlayEvent
import net.minecraftforge.client.event.RenderGameOverlayEvent.ElementType
import net.minecraftforge.client.event.RenderWorldLastEvent
import net.minecraftforge.fml.common.eventhandler.EventPriority
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent
import net.minecraftforge.fml.common.gameevent.TickEvent
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11
import org.lwjgl.util.glu.GLU
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos

/**
 * Note ce que chaque image montre vraiment, d'après ce que la carte graphique a reçu : où sont la caméra et les deux
 * joueurs, et ce qui est dessiné par-dessus.
 */
object FilmProbe {

    /**
     * @property ownYaw ce que le jeu montrerait du regard du joueur, si Kira n'y touchait pas
     * @property feet place du joueur dans le monde
     * @property distance de la caméra à la tête du joueur
     * @property isFight les deux joueurs se battent encore
     * @property player place du joueur dans la hauteur de l'image, de 0 en bas à 1 en haut, ou null s'il en dépasse
     * @property opponent de même pour l'adversaire
     * @property isFacingCamera les pseudos et les particules sont tournés vers la caméra
     */
    class Frame(
        val time: Long,
        val camera: Vec3,
        val yaw: Double,
        val ownYaw: Double,
        val feet: Vec3,
        val distance: Double,
        val isFight: Boolean,
        val player: ClosedFloatingPointRange<Double>?,
        val opponent: ClosedFloatingPointRange<Double>?,
        val isInBlock: Boolean,
        val isFacingCamera: Boolean
    )

    /** Combien d'images montraient le viseur, les cœurs, la barre d'objets... */
    private val overlays = HashMap<ElementType, Int>()

    /** Images où le jeu pouvait écrire le nom de l'objet pris en main. */
    var itemNames = 0
        private set

    /** Images après lesquelles le joueur n'a pas retrouvé son vrai regard. */
    var changedLooks = 0
        private set

    /** Images où Kira a dessiné ses propres cœurs. */
    var ownHearts = 0
        private set
    private var heartsAt = 0L

    private var ownYaw = 0.0
    private var ownLook = 0f to 0f
    private val frames = ArrayList<Frame>()
    private var isRecording = false

    private val model = BufferUtils.createFloatBuffer(16)
    private val projection = BufferUtils.createFloatBuffer(16)
    private val viewport = BufferUtils.createIntBuffer(16)
    private val onScreen = BufferUtils.createFloatBuffer(3)

    fun start() {
        frames.clear()
        overlays.clear()
        itemNames = 0
        ownHearts = 0
        heartsAt = Camera.heartsDrawnAt
        changedLooks = 0
        isRecording = true
    }

    fun stop(): List<Frame> {
        isRecording = false
        return frames.toList()
    }

    /** Avant et après le dessin de chaque image. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onRenderTick(event: TickEvent.RenderTickEvent) {
        val player = mc.thePlayer
        if (!isRecording || player == null) return
        val look = player.rotationYaw to player.rotationPitch
        if (event.phase == TickEvent.Phase.START) {
            ownLook = look
            ownYaw = player.prevRotationYaw + (player.rotationYaw - player.prevRotationYaw) * event.renderTickTime.toDouble()
        } else if (look != ownLook) {
            changedLooks++
        }
    }

    /** Le jeu ne le dit que de ce qu'il vient vraiment de dessiner. */
    @SubscribeEvent
    fun onOverlay(event: RenderGameOverlayEvent.Post) {
        if (!isRecording) return
        overlays[event.type] = shown(event.type) + 1
        if (event.type != ElementType.ALL) return
        if (mc.gameSettings.heldItemTooltips) itemNames++
        if (Camera.heartsDrawnAt != heartsAt) ownHearts++
        heartsAt = Camera.heartsDrawnAt
    }

    /** Nombre d'images où [overlay] a été dessiné. */
    fun shown(overlay: ElementType) = overlays[overlay] ?: 0

    @SubscribeEvent
    fun onWorldDrawn(event: RenderWorldLastEvent) {
        val player = mc.thePlayer
        if (!isRecording || player == null) return
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, model)
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, projection)
        GL11.glGetInteger(GL11.GL_VIEWPORT, viewport)
        // Le jeu dessine le monde autour des pieds du joueur
        val origin = player.placeAt(event.partialTicks)
        val camera = origin.add(ActiveRenderInfo.getPosition())
        // La troisième ligne de la matrice est la direction opposée au regard
        val yaw = Math.toDegrees(atan2(model.get(2).toDouble(), -model.get(10).toDouble()))
        val opponent = Bot.match?.takeIf { it.won == null }?.opponent?.takeIf { it.isEntityAlive }
        frames += Frame(
            time = System.nanoTime(),
            camera = camera,
            yaw = yaw,
            ownYaw = ownYaw,
            feet = origin,
            distance = camera.distanceTo(origin.addVector(0.0, player.height.toDouble(), 0.0)),
            isFight = opponent != null,
            player = heightsOf(player, origin, event.partialTicks),
            opponent = opponent?.let { heightsOf(it, origin, event.partialTicks) },
            isInBlock = mc.theWorld.getBlockState(BlockPos(camera)).block.isOpaqueCube,
            isFacingCamera = abs(turn(mc.renderManager.playerViewY.toDouble(), yaw)) < 1 &&
                abs(ActiveRenderInfo.getRotationX() - cos(Math.toRadians(yaw))) < 0.02
        )
    }

    /** De combien il faut tourner pour passer d'un angle à l'autre, en degrés. */
    fun turn(from: Double, to: Double) = Math.IEEEremainder(to - from, 360.0)

    private fun Entity.placeAt(moment: Float) = Vec3(
        lastTickPosX + (posX - lastTickPosX) * moment,
        lastTickPosY + (posY - lastTickPosY) * moment,
        lastTickPosZ + (posZ - lastTickPosZ) * moment
    )

    private fun heightsOf(entity: Entity, origin: Vec3, moment: Float): ClosedFloatingPointRange<Double>? {
        val feet = entity.placeAt(moment).subtract(origin)
        val bottom = heightOf(feet) ?: return null
        val top = heightOf(feet.addVector(0.0, entity.height.toDouble(), 0.0)) ?: return null
        return bottom..top
    }

    private fun heightOf(point: Vec3): Double? {
        val isDrawn = GLU.gluProject(
            point.xCoord.toFloat(), point.yCoord.toFloat(), point.zCoord.toFloat(), model, projection, viewport, onScreen
        )
        val x = onScreen.get(0) / viewport.get(2)
        val y = onScreen.get(1) / viewport.get(3)
        return if (isDrawn && x in 0f..1f && y in 0f..1f && onScreen.get(2) in 0f..1f) y.toDouble() else null
    }
}
