package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.Extensions.scale
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.Task
import best.spaghetcodes.kira.utils.Tasks
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.Vec3
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Déplacements du bot : touches tenues, sauts, relance du sprint et pas de côté. */
object Movement {

    private var wantsForward = false
    private var wTap: Task? = null
    private var nextWTap: Task? = null
    private var hop: Task? = null

    private var randomStrafe: Task? = null
    private var randomStrafeMs = 0..0

    val isLeft: Boolean get() = Keys.isHeld(Key.LEFT)
    val isRight: Boolean get() = Keys.isHeld(Key.RIGHT)
    val isJumping: Boolean get() = Keys.isHeld(Key.JUMP)
    val isSprinting: Boolean get() = Keys.isHeld(Key.SPRINT)

    /** Un élan est en cours, par exemple pour éviter une flèche : rien ne doit le ralentir. */
    var isDashing = false

    /**
     * Pendant un [wTap], attend la fin du geste. Relâche « reculer » : les deux touches ensemble s'annulent, et un geste
     * interrompu qui en oublierait une laisserait le bot planté sur place.
     */
    fun startForward() {
        wantsForward = true
        stopBackward()
        if (!wTap.isPending) Keys.press(Key.FORWARD)
    }

    fun stopForward() {
        wantsForward = false
        Keys.release(Key.FORWARD)
    }

    fun startBackward() {
        stopForward()
        Keys.press(Key.BACK)
    }

    fun stopBackward() = Keys.release(Key.BACK)
    fun startLeft() = Keys.press(Key.LEFT)
    fun stopLeft() = Keys.release(Key.LEFT)
    fun startRight() = Keys.press(Key.RIGHT)
    fun stopRight() = Keys.release(Key.RIGHT)
    fun startSprinting() = Keys.press(Key.SPRINT)
    fun stopSprinting() = Keys.release(Key.SPRINT)
    fun startSneaking() = Keys.press(Key.SNEAK)
    fun stopSneaking() = Keys.release(Key.SNEAK)

    /** Saute en continu. */
    fun startJumping() {
        hop?.cancel()
        Keys.press(Key.JUMP)
    }

    /** Arrête les sauts en continu. Un [singleJump] en cours va au bout. */
    fun stopJumping() {
        if (!hop.isPending) Keys.release(Key.JUMP)
    }

    fun singleJump(holdMs: Int) {
        hop?.cancel()
        Keys.press(Key.JUMP)
        hop = Tasks.match.after(holdMs, ::releaseJump)
    }

    /** Relâche tout de suite la touche, même au milieu d'un [singleJump]. */
    fun releaseJump() {
        hop?.cancel()
        Keys.release(Key.JUMP)
    }

    /**
     * Lâche « avancer » un court instant (Z-tap) pour relancer le sprint, et donc le recul du prochain coup.
     * Sans [durationMs], ne lâche que le temps d'un tick du jeu. [delayMs] : temps à attendre avant de lâcher.
     */
    fun wTap(durationMs: Int = 0, delayMs: Int = 0) {
        if (RandomUtils.randomIntInRange(1, 100) > Kira.settings.wTapChance) return
        nextWTap?.cancel()
        if (delayMs > 0) nextWTap = Tasks.match.after(delayMs) { releaseForward(durationMs) } else releaseForward(durationMs)
    }

    private fun releaseForward(durationMs: Int) {
        // Le bot s'est arrêté ou recule entre-temps, par exemple pour manger : rappuyer le bloquerait sur place
        if (!wantsForward) return
        wTap?.cancel()
        Keys.release(Key.FORWARD)
        wTap = Tasks.match.after(durationMs, ::endWTap)
    }

    /** Le jeu lit les touches une fois par tick : rappuyer avant qu'il ait vu celle-ci relâchée ne relancerait rien. */
    private fun endWTap() {
        val isSeenHeld = (mc.thePlayer?.movementInput?.moveForward ?: 0f) > 0f
        if (isSeenHeld) wTap = Tasks.match.after(0, ::endWTap) else if (wantsForward) Keys.press(Key.FORWARD)
    }

    fun clearLeftRight() {
        stopLeft()
        stopRight()
    }

    /** Marche vers [point] sans tourner la tête, à l'une des huit directions que permettent les touches. */
    fun walkTowards(player: EntityPlayer, point: Vec3) {
        val course = Math.toDegrees(atan2(point.zCoord - player.posZ, point.xCoord - player.posX)).toFloat() - 90f
        val (forward, left) = turnedKeys(1, 0, player.rotationYaw - course)
        if (forward > 0) startForward() else if (forward < 0) startBackward() else { stopForward(); stopBackward() }
        if (left > 0) startLeft() else stopLeft()
        if (left < 0) startRight() else stopRight()
    }

    /** Arrête les pas, sans toucher à la course ni au saut. */
    fun stopWalking() {
        stopForward()
        stopBackward()
        clearLeftRight()
    }

    /** Direction dans laquelle les touches enfoncées emmènent le joueur, ou null s'il ne va nulle part. */
    fun direction(player: EntityPlayer): Vec3? =
        direction(player, down(Key.FORWARD) - down(Key.BACK), down(Key.LEFT) - down(Key.RIGHT))

    /** La même chose pour d'autres touches : [forward] et [left] valent -1, 0 ou 1. */
    fun direction(player: EntityPlayer, forward: Int, left: Int): Vec3? {
        if (forward == 0 && left == 0) return null
        val look = EntityUtils.get2dLookVec(player)
        return look.scale(forward.toDouble()).add(look.rotateLeft(90.0).scale(left.toDouble())).normalize()
    }

    /**
     * Pendant un tour complet, enfonce les touches qui continuent d'emmener le joueur là où il allait. À appeler à
     * chaque demi-tick, une fois les touches choisies : un autre réflexe, comme éviter le feu, passe avant.
     */
    fun keepCourse(player: EntityPlayer) {
        val course = Aim.courseWhileTurning ?: return
        if (Keys.hasReflex) return
        val (forward, left) = turnedKeys(down(Key.FORWARD) - down(Key.BACK), down(Key.LEFT) - down(Key.RIGHT), player.rotationYaw - course)
        Keys.force(Key.FORWARD, forward > 0)
        Keys.force(Key.BACK, forward < 0)
        Keys.force(Key.LEFT, left > 0)
        Keys.force(Key.RIGHT, left < 0)
    }

    /**
     * Les touches qui emmènent dans la même direction que [forward] et [left], une fois le regard tourné de [turn]
     * degrés vers la droite. À 22,5° près : il n'y a que huit directions.
     */
    internal fun turnedKeys(forward: Int, left: Int, turn: Float): Pair<Int, Int> {
        if (forward == 0 && left == 0) return 0 to 0
        val angle = atan2(left.toDouble(), forward.toDouble()) + Math.toRadians(turn.toDouble())
        return Math.round(cos(angle) * DIAGONAL).toInt().coerceIn(-1, 1) to Math.round(sin(angle) * DIAGONAL).toInt().coerceIn(-1, 1)
    }

    private fun down(key: Key): Int = if (Keys.isDown(key)) 1 else 0

    /** Relâche toutes les touches de déplacement. */
    fun clearAll() {
        stopForward()
        stopBackward()
        clearLeftRight()
        releaseJump()
        stopSprinting()
        stopSneaking()
        isDashing = false
    }

    /** Change de côté tout seul, à un intervalle tiré dans [minMs]..[maxMs]. */
    fun startRandomStrafe(minMs: Int, maxMs: Int) {
        randomStrafeMs = minMs..maxMs
        if (!randomStrafe.isPending) strafeAgain()
    }

    fun stopRandomStrafe() {
        val task = randomStrafe ?: return
        task.cancel()
        randomStrafe = null
        clearLeftRight()
    }

    private fun strafeAgain() {
        when {
            isLeft -> { stopLeft(); startRight() }
            isRight -> { stopRight(); startLeft() }
            RandomUtils.randomBool() -> startLeft()
            else -> startRight()
        }
        randomStrafe = Tasks.match.after(RandomUtils.randomIntInRange(randomStrafeMs.first, randomStrafeMs.last), ::strafeAgain)
    }

    private val Task?.isPending: Boolean
        get() = this != null && isPending

    /** Une touche compte à moins de 67,5° de la direction voulue : cos(67,5°) × 1,3066 = 0,5. */
    private const val DIAGONAL = 1.3066
}
