package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.pause
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.FullTurn
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Key
import best.spaghetcodes.kira.bot.player.Keys
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.Settings
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.RandomUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemBow

/**
 * Gestes qui ne servent à rien, pour le style : salut, coups dans le vide, tours complets.
 *
 * Chacun n'a lieu que si le bot ne fait rien d'autre et s'il ne risque presque rien, et pas à chaque occasion. Un
 * objet par partie. Le tour à l'arc et la danse de la victoire sont à part.
 */
class Flair(private val match: Match) {

    private val bow = Script()
    private val punches = Script()
    private var weaponSlot = 0
    private var handSlot = 0

    private var hasGreeted = false
    private var punchAt = 0L
    private var leapAt = 0L

    /** Le saut du tour complet est demandé, mais les pieds touchaient encore le sol au dernier tick. */
    private var isLeaping = false

    private val settings: Settings
        get() = Kira.settings

    /** À appeler une fois par tick, après la stratégie. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float, areHandsFree: Boolean) {
        val now = Clock.now()
        val isCalm = distance >= SAFE_DISTANCE && isFree(player, areHandsFree) && opponent.heldItem?.item !is ItemBow
        if (bow.isRunning && !isCalm) straighten()
        if (punches.isRunning && !isCalm) takeWeapon()
        if (isLeaping) return leap(player, isCalm, now)
        if (!isCalm || bow.isRunning || punches.isRunning) return
        when {
            !hasGreeted -> {
                hasGreeted = true
                leapAt = now + if (Whim.strikes(LEAP_CHANCE)) RandomUtils.randomIntInRange(0, 600) else RandomUtils.randomIntInRange(10_000, 20_000)
                punchAt = now + RandomUtils.randomIntInRange(400, 2000)
                if (settings.greeting && now - match.startedAt < GREETING_MS && Whim.strikes(GREETING_CHANCE)) greet()
            }
            settings.jumpSpin && now >= leapAt && Keys.isDown(Key.FORWARD) && (player.onGround || player.motionY > RISING) -> {
                isLeaping = true
                if (player.onGround) Movement.singleJump(RandomUtils.randomIntInRange(130, 190)) else leap(player, isCalm, now)
            }
            settings.airPunch && now >= punchAt && distance >= PUNCH_DISTANCE -> {
                punchAt = now + RandomUtils.randomIntInRange(10_000, 20_000)
                punch(player)
            }
        }
    }

    private fun isFree(player: EntityPlayer, areHandsFree: Boolean): Boolean =
        areHandsFree && !player.isUsingItem && !Keys.isDown(Key.USE) && !Movement.isDashing && !Aim.isFleeing &&
            Aim.projectile == null && Aim.heldPitch == null && player.heldItem?.item !is ItemBow

    /** Tourne dès que les pieds quittent le sol. */
    private fun leap(player: EntityPlayer, isCalm: Boolean, now: Long) {
        if (player.onGround && isCalm && now - leapAt < LEAP_WAIT_MS) return
        isLeaping = false
        leapAt = now + RandomUtils.randomIntInRange(12_000, 25_000)
        if (!player.onGround && isCalm) Aim.turnAround(FullTurn.Pace.LEAP)
    }

    /** S'incline devant l'adversaire. */
    private fun greet() = bow.run {
        Aim.nodPitch = BOW_PITCH
        Movement.startSneaking()
        pause(350..450)
        Movement.stopSneaking()
        Aim.nodPitch = 0f
        pause(150..200)
        Aim.nodPitch = null
    }

    private fun straighten() {
        bow.cancel()
        Movement.stopSneaking()
        Aim.nodPitch = null
    }

    /** Range son arme, donne quelques coups dans le vide à main nue, puis la reprend. Sans case vide, il s'en passe. */
    private fun punch(player: EntityPlayer) {
        val inventory = player.inventory
        val bareHand = Inventory.HOTBAR.firstOrNull { inventory.getStackInSlot(it) == null } ?: return
        weaponSlot = inventory.currentItem
        handSlot = bareHand
        Inventory.selectSlot(bareHand)
        punches.run {
            pause(80..140)
            repeat(RandomUtils.randomIntInRange(3, 6)) {
                if (mc.thePlayer !== player || !Inventory.hasChosen(bareHand)) return@run
                // Le bras seulement : le bouton enfoncé casserait le bloc visé
                player.swingItem()
                pause(140..230)
            }
            takeWeapon()
        }
    }

    /** Reprend l'arme, sauf si le bot a déjà pris autre chose. */
    private fun takeWeapon() {
        punches.cancel()
        if (Inventory.hasChosen(handSlot)) Inventory.selectSlot(weaponSlot)
    }

    private companion object {
        /** Les deux joueurs se rapprochent de six blocs pendant un tour. */
        const val SAFE_DISTANCE = 11f

        /** Le temps de donner quelques coups avant d'être à [SAFE_DISTANCE], où il reprend son arme. */
        const val PUNCH_DISTANCE = 14f

        /** Le saut vient de commencer : il reste le temps d'un tour avant de retomber. */
        const val RISING = 0.2

        const val BOW_PITCH = 55f
        const val GREETING_MS = 5000L

        /** Un duel sur deux, à peu près. */
        const val GREETING_CHANCE = 50
        const val LEAP_CHANCE = 50

        const val LEAP_WAIT_MS = 500L
    }
}
