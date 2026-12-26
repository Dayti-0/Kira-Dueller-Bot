package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.core.mc
import net.minecraft.client.renderer.ActiveRenderInfo
import net.minecraft.entity.Entity
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import net.minecraftforge.client.event.RenderGameOverlayEvent
import net.minecraftforge.client.event.RenderWorldLastEvent
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11
import org.lwjgl.util.glu.GLU
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos

/**
 * Note ce que chaque image montre vraiment, d'après ce que la carte graphique a reçu : où sont la caméra et les deux
 * joueurs, et si le viseur est dessiné.
 */
object FilmProbe {

    /**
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
        val feet: Vec3,
        val distance: Double,
        val isFight: Boolean,
        val player: ClosedFloatingPointRange<Double>?,
        val opponent: ClosedFloatingPointRange<Double>?,
        val isInBlock: Boolean,
        val isFacingCamera: Boolean
    )

    /** Images où le viseur a été dessiné. */
    var crosshairs = 0
        private set

    private val frames = ArrayList<Frame>()
    private var isRecording = false

    private val model = BufferUtils.createFloatBuffer(16)
    private val projection = BufferUtils.createFloatBuffer(16)
    private val viewport = BufferUtils.createIntBuffer(16)
    private val onScreen = BufferUtils.createFloatBuffer(3)

    private val raw = ArrayList<String>()

    fun dump(name: String, rules: Rules) {
        java.io.File(Report.folder, "film-$name.csv").writeText(raw.joinToString("\n"))
        val world = mc.theWorld
        val blocks = ArrayList<String>()
        for (x in -20..20) for (z in -32..32) for (y in -4..14) {
            val pos = rules.center.add(x, y, z)
            val state = world.getBlockState(pos)
            if (state.block.getCollisionBoundingBox(world, pos, state) != null) blocks += "${pos.x} ${pos.y} ${pos.z} ${net.minecraft.block.Block.blockRegistry.getNameForObject(state.block)}"
        }
        java.io.File(Report.folder, "film-$name.blocks").writeText(blocks.joinToString("\n"))
    }

    fun start() {
        raw.clear()
        frames.clear()
        crosshairs = 0
        isRecording = true
    }

    fun stop(): List<Frame> {
        isRecording = false
        return frames.toList()
    }

    @SubscribeEvent
    fun onOverlay(event: RenderGameOverlayEvent.Pre) {
        if (isRecording && event.type == RenderGameOverlayEvent.ElementType.CROSSHAIRS) crosshairs++
    }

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
        val pitch = best.spaghetcodes.kira.core.CameraController.view?.pitch ?: player.rotationPitch.toDouble()
        val there = opponent?.placeAt(event.partialTicks)
        raw += listOf(
            camera.xCoord, camera.yCoord, camera.zCoord, yaw, pitch, player.rotationYaw.toDouble(), origin.xCoord, origin.yCoord, origin.zCoord,
            there?.xCoord, there?.yCoord, there?.zCoord,
            heightsOf(player, origin, event.partialTicks)?.start, heightsOf(player, origin, event.partialTicks)?.endInclusive,
            opponent?.let { heightsOf(it, origin, event.partialTicks) }?.start, opponent?.let { heightsOf(it, origin, event.partialTicks) }?.endInclusive
        ).joinToString(",", prefix = "${System.currentTimeMillis()},") { if (it == null) "" else "%.3f".format(java.util.Locale.ROOT, it) }
        frames += Frame(
            time = System.nanoTime(),
            camera = camera,
            yaw = yaw,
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
