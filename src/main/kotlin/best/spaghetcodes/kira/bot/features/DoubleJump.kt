package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.utils.Clock
import net.minecraft.entity.player.EntityPlayer
import kotlin.math.abs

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

    /** Cap du saut en cours : là où le serveur doit lancer le joueur. */
    var yaw = 0f
        private set

    /** Saute vers [yaw]. À l'appelant de tourner le regard, vers ce cap et vers le haut, tant que le geste est en cours. */
    fun start(player: EntityPlayer, yaw: Float) {
        if (isPending) return
        val canFly = player.capabilities.allowFlying
        val hasFeather = Inventory.has(FEATHER)
        if (!canFly && !hasFeather) return
        // Sans ce droit, le double saut n'est pas encore rechargé : la plume ne le rendrait pas plus tôt
        if (!canFly && featherWorks == false) return
        val useFeather = hasFeather && (featherWorks ?: (!canFly || wantsFeather))
        this.yaw = yaw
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
        // Le premier appui n'attend pas le second : le regard doit déjà être presque en place
        waitUntil(TURN_LIMIT_MS) { isLooking(player, ticksLeft = PRESS_TICKS) }
        waitTicks(player, 1)
        Movement.startJumping()
        waitTicks(player, 1)
        Movement.releaseJump()
        waitTicks(player, 1)
        // Le second appui lance le saut : le regard doit déjà être en l'air
        waitLook(player, LOOK_LIMIT_MS)
        Movement.startJumping()
        waitTicks(player, 1)
        Movement.releaseJump()
    }

    private suspend fun SequenceScope<Long>.click(player: EntityPlayer) {
        Mouse.releaseRight()
        Inventory.select(FEATHER)
        waitTicks(player, 1)
        waitLook(player, TURN_LIMIT_MS)
        Mouse.rightClick(CLICK_MS)
        waitTicks(player, 2)
        Mouse.releaseRight()
        Inventory.select("bow")
    }

    private suspend fun SequenceScope<Long>.waitLook(player: EntityPlayer, limitMs: Int) {
        waitUntil(limitMs) { isLooking(player) }
        waitTicks(player, 1)
    }

    /** Le regard est en place, ou le sera dans [ticksLeft] ticks. */
    private fun isLooking(player: EntityPlayer, ticksLeft: Int = 0): Boolean {
        val margin = ticksLeft * turnSpeed
        return player.rotationPitch < LOOKS_UP + margin && abs(SpleefWalk.wrap(yaw - player.rotationYaw)) < ON_COURSE + margin
    }

    /** Le jeu lit les touches une fois par tick : une plus courte pression passerait inaperçue. */
    private suspend fun SequenceScope<Long>.waitTicks(player: EntityPlayer, ticks: Int) {
        val end = player.ticksExisted + ticks
        waitUntil(TICK_LIMIT_MS) { player.ticksExisted >= end }
    }

    companion object {
        /** Degrés par tick : le regard tourne au début et à la fin de chacun. */
        val turnSpeed: Float
            get() = Kira.settings.lookSpeedHorizontal.coerceAtLeast(1) * 2f

        private const val FEATHER = "feather"
        private const val CLICK_MS = 100
        private const val LOOKS_UP = -50f
        private const val ON_COURSE = 20f

        /** Du premier appui au second. */
        private const val PRESS_TICKS = 2

        /** Le temps de se retourner les yeux au sol, et un peu de marge. */
        private const val TURN_LIMIT_MS = 600

        /** Au-delà de sept ticks, le second appui ne compterait plus comme un double appui. */
        private const val LOOK_LIMIT_MS = 150
        private const val TICK_LIMIT_MS = 300

        /** Un aller-retour avec le serveur, et un peu de marge. */
        private const val ANSWER_MS = 450

        /** Un saut ordinaire part à 0,42 bloc par tick. */
        private const val LAUNCHED = 0.45
    }
}
