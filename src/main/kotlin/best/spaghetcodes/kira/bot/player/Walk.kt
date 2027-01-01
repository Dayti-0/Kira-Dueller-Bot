package best.spaghetcodes.kira.bot.player

import net.minecraft.entity.player.EntityPlayer
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * La marche d'un joueur, refaite tick par tick avec les règles du jeu, sur un sol plat de hauteur [ground] : dit
 * où mènent des touches avant de les enfoncer.
 *
 * @property ground hauteur du sol. Peut changer d'un tick à l'autre, là où il y a des trous
 * @property yaw direction du regard, comme dans Minecraft : 0 vers les z croissants. Peut changer d'un tick à l'autre
 * @property isUsingItem vrai pendant qu'il bande son arc ou pare : il avance bien moins vite
 * @param walkSpeed vitesse de marche du joueur sans courir, 0,1 sans potion
 */
class Walk(
    x: Double, y: Double, z: Double, var ground: Double,
    private var motionX: Double = 0.0, private var motionY: Double = 0.0, private var motionZ: Double = 0.0,
    var yaw: Float = 0f, private val walkSpeed: Double = 0.1, var isUsingItem: Boolean = false
) {

    /** Des touches tenues. [forward] et [left] valent -1, 0 ou 1. */
    class Input(val forward: Int, val left: Int, val jumps: Boolean)

    constructor(player: EntityPlayer, ground: Double, isUsingItem: Boolean = player.isUsingItem) : this(
        player.posX, player.posY, player.posZ, ground, player.motionX, player.motionY, player.motionZ, player.rotationYaw,
        player.aiMoveSpeed / if (player.isSprinting) SPRINT_BONUS else 1.0, isUsingItem
    ) {
        isOnGround = player.onGround
    }

    var x = x
        private set
    var y = y
        private set
    var z = z
        private set

    var isOnGround = y <= ground
        private set

    /** La même marche, à continuer autrement. */
    fun copy(): Walk = Walk(x, y, z, ground, motionX, motionY, motionZ, yaw, walkSpeed, isUsingItem).also { it.isOnGround = isOnGround }

    /**
     * Avance d'un tick dans la lave : cinq fois moins vite qu'à pied, et courir n'y change rien.
     */
    fun wade(input: Input) {
        val angle = Math.toRadians(yaw.toDouble())
        if (input.jumps) motionY += SWIM_PUSH
        push(input, -sin(angle), cos(angle), AIR_SPEED)
        x += motionX
        y = maxOf(y + motionY, ground)
        z += motionZ
        isOnGround = y <= ground
        motionX *= LAVA_DRAG
        motionY = if (isOnGround) 0.0 else motionY * LAVA_DRAG - LAVA_GRAVITY
        motionZ *= LAVA_DRAG
    }

    /** Avance d'un tick. */
    fun step(input: Input) {
        val isSprinting = input.forward > 0 && !isUsingItem
        val angle = Math.toRadians(yaw.toDouble())
        val lookX = -sin(angle)
        val lookZ = cos(angle)
        if (input.jumps && isOnGround) {
            motionY = JUMP_SPEED
            if (isSprinting) {
                motionX += lookX * SPRINT_JUMP_PUSH
                motionZ += lookZ * SPRINT_JUMP_PUSH
            }
        }
        push(input, lookX, lookZ, (if (isOnGround) walkSpeed else AIR_SPEED) * (if (isSprinting) SPRINT_BONUS else 1.0))

        // Le frottement dépend de l'endroit où le tick commence
        val drag = if (isOnGround) GROUND_DRAG else AIR_DRAG
        x += motionX
        y += motionY
        z += motionZ
        isOnGround = y <= ground
        if (isOnGround) {
            y = ground
            motionY = 0.0
        }
        motionX *= drag
        motionY = (motionY - GRAVITY) * FALL_DRAG
        motionZ *= drag
    }

    private fun push(input: Input, lookX: Double, lookZ: Double, speed: Double) {
        val strength = KEY_STRENGTH * if (isUsingItem) USING_ITEM_PACE else 1.0
        val length = hypot(input.forward.toDouble(), input.left.toDouble()) * strength
        val scale = speed * strength / maxOf(1.0, length)
        motionX += (lookX * input.forward + lookZ * input.left) * scale
        motionZ += (lookZ * input.forward - lookX * input.left) * scale
    }

    private companion object {
        const val JUMP_SPEED = 0.42
        const val SPRINT_JUMP_PUSH = 0.2
        const val SPRINT_BONUS = 1.3
        const val AIR_SPEED = 0.02
        const val GRAVITY = 0.08
        const val FALL_DRAG = 0.98
        const val AIR_DRAG = 0.91
        const val LAVA_DRAG = 0.5
        const val LAVA_GRAVITY = 0.02
        const val SWIM_PUSH = 0.04

        /** Celui de presque tous les blocs. */
        const val GROUND_DRAG = 0.546
        const val KEY_STRENGTH = 0.98
        const val USING_ITEM_PACE = 0.2
    }
}
