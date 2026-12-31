package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.utils.Clock
import net.minecraft.entity.player.EntityPlayer
import kotlin.math.cos
import kotlin.math.sin

/**
 * Le double saut du Bow Spleef : le serveur lance le joueur là où il regarde.
 *
 * Deux façons de le demander, comme sur Hypixel : appuyer deux fois sur « sauter », ce que le serveur permet en
 * autorisant le vol, ou cliquer avec la plume. Si la première reste sans effet, la suivante est essayée.
 */
class DoubleJump {

    private val gesture = Script()
    private var askedAt = 0L
    private var wantsFeather = false

    /** La façon qui a déjà marché dans ce duel : la seule à garder. */
    private var featherWorks: Boolean? = null

    /** Le geste est en cours : la touche « sauter » et l'objet en main lui appartiennent. */
    val isActive: Boolean
        get() = gesture.isRunning

    /** Le serveur n'a pas encore eu le temps de répondre. */
    val isPending: Boolean
        get() = isActive || Clock.now() - askedAt < ANSWER_MS

    /** Double sauts qui ont vraiment lancé le joueur. */
    var used = 0
        private set

    /**
     * Le regard qui fait ressortir du trou. Le plus penché va le plus loin, mais, parti d'en dessous, il cognerait le
     * bord du sol : il faut alors sauter plus droit.
     *
     * @param delay ticks avant d'être lancé
     * @param level hauteur du sol à retrouver
     */
    fun pitch(player: EntityPlayer, floor: SpleefFloor, delay: Int, level: Double): Float {
        var y = player.posY
        var speed = player.motionY
        repeat(delay) {
            y += speed
            speed = (speed - GRAVITY) * FALL_DRAG
        }
        val x = player.posX + player.motionX * delay / 2
        val z = player.posZ + player.motionZ * delay / 2
        return PITCHES.firstOrNull { isFree(x, y, z, player.rotationYaw, it, floor, level) } ?: PITCHES.last()
    }

    private fun isFree(fromX: Double, fromY: Double, fromZ: Double, yaw: Float, pitch: Float, floor: SpleefFloor, level: Double): Boolean {
        val heading = Math.toRadians(yaw.toDouble())
        val ahead = cos(Math.toRadians(pitch.toDouble())) * LAUNCH
        var up = -sin(Math.toRadians(pitch.toDouble())) * LAUNCH
        var x = fromX
        var y = fromY
        var z = fromZ
        var pace = ahead
        repeat(CLIMB_TICKS) {
            if (y >= level) return true
            x -= sin(heading) * pace
            y += up
            z += cos(heading) * pace
            if (!floor.isClear(x, y, z)) return false
            pace *= AIR_DRAG
            up = (up - GRAVITY) * FALL_DRAG
        }
        return true
    }

    fun start(player: EntityPlayer) {
        if (isPending) return
        val canFly = player.capabilities.allowFlying
        val hasFeather = Inventory.has(FEATHER)
        if (!canFly && !hasFeather) return
        // Sans ce droit, le double saut n'est pas encore rechargé : la plume ne le rendrait pas plus tôt
        if (!canFly && featherWorks == false) return
        val useFeather = hasFeather && (featherWorks ?: (!canFly || wantsFeather))
        gesture.run {
            if (useFeather) click(player) else pressTwice(player)
            askedAt = Clock.now()
            val hasWorked = waitUntil(ANSWER_MS) { player.motionY > LAUNCHED }
            if (hasWorked) {
                used++
                featherWorks = useFeather
            } else if (featherWorks == null) {
                wantsFeather = !useFeather
            }
        }
    }

    private suspend fun SequenceScope<Long>.pressTwice(player: EntityPlayer) {
        Movement.releaseJump()
        waitTicks(player, 1)
        Movement.startJumping()
        waitTicks(player, 1)
        Movement.releaseJump()
        waitTicks(player, 1)
        // Le second appui lance le saut : le regard doit déjà être en l'air
        waitLook(player)
        Movement.startJumping()
        waitTicks(player, 1)
        Movement.releaseJump()
    }

    private suspend fun SequenceScope<Long>.click(player: EntityPlayer) {
        Mouse.releaseRight()
        Inventory.select(FEATHER)
        waitTicks(player, 1)
        waitLook(player)
        Mouse.rightClick(CLICK_MS)
        waitTicks(player, 2)
        Mouse.releaseRight()
        Inventory.select("bow")
    }

    private suspend fun SequenceScope<Long>.waitLook(player: EntityPlayer) {
        waitUntil(LOOK_LIMIT_MS) { player.rotationPitch < LOOKS_UP }
        waitTicks(player, 1)
    }

    /** Le jeu lit les touches une fois par tick : une plus courte pression passerait inaperçue. */
    private suspend fun SequenceScope<Long>.waitTicks(player: EntityPlayer, ticks: Int) {
        val end = player.ticksExisted + ticks
        waitUntil(TICK_LIMIT_MS) { player.ticksExisted >= end }
    }

    private companion object {
        const val FEATHER = "feather"
        const val CLICK_MS = 100
        const val LOOKS_UP = -50f

        /** Au-delà de sept ticks, le second appui ne compterait plus comme un double appui. */
        const val LOOK_LIMIT_MS = 150
        const val TICK_LIMIT_MS = 300

        /** Un aller-retour avec le serveur, et un peu de marge. */
        const val ANSWER_MS = 450

        /** De préférence loin, sinon de plus en plus droit. */
        val PITCHES = listOf(-60f, -75f, -89f)

        /** L'élan supposé, en blocs par tick : il n'est publié nulle part. */
        const val LAUNCH = 1.6
        const val CLIMB_TICKS = 12
        const val GRAVITY = 0.08
        const val FALL_DRAG = 0.98
        const val AIR_DRAG = 0.91

        /** Un saut ordinaire part à 0,42 bloc par tick. */
        const val LAUNCHED = 0.45
    }
}
