package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.BotMode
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
 * Gestes qui ne servent à rien, pour le style : salut, objets qui défilent, tours complets.
 *
 * Chacun n'a lieu que si le bot ne fait rien d'autre et s'il ne risque presque rien, et pas à chaque occasion. Un
 * objet par partie. Le tour à l'arc et la danse de la victoire sont à part.
 */
class Flair(private val match: Match) {

    private val bow = Script()
    private val scroll = Script()

    private var hasGreeted = false
    private var scrollAt = 0L
    private var leapAt = 0L

    /** Le saut du tour complet est demandé, mais les pieds touchaient encore le sol au dernier tick. */
    private var isLeaping = false
    private var spunAt = 0L

    private val settings: Settings
        get() = Kira.settings

    /** À appeler une fois par tick, après la stratégie. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float, areHandsFree: Boolean) {
        val now = Clock.now()
        val isCalm = distance >= SAFE_DISTANCE && isFree(player, areHandsFree) && opponent.heldItem?.item !is ItemBow
        if (bow.isRunning && !isCalm) straighten()
        if (isLeaping) return leap(player, isCalm, now)
        if (!isCalm || bow.isRunning || scroll.isRunning) return
        when {
            !hasGreeted -> {
                hasGreeted = true
                leapAt = now + if (Whim.strikes(LEAP_CHANCE)) RandomUtils.randomIntInRange(0, 600) else RandomUtils.randomIntInRange(10_000, 20_000)
                scrollAt = now + RandomUtils.randomIntInRange(400, 2000)
                if (settings.greeting && now - match.startedAt < GREETING_MS && Whim.strikes(GREETING_CHANCE)) greet()
            }
            settings.jumpSpin && now >= leapAt && Keys.isDown(Key.FORWARD) && (player.onGround || player.motionY > RISING) -> {
                isLeaping = true
                if (player.onGround) Movement.singleJump(RandomUtils.randomIntInRange(130, 190)) else leap(player, isCalm, now)
            }
            settings.hotbarScroll && now >= scrollAt -> {
                scrollAt = now + RandomUtils.randomIntInRange(10_000, 20_000)
                scroll(player)
            }
        }
    }

    /**
     * L'adversaire touché ne peut pas l'être de nouveau pendant une demi-seconde : le temps d'un tour complet, si le
     * bot mène.
     */
    fun onHitLanded(player: EntityPlayer, areHandsFree: Boolean) {
        val now = Clock.now()
        if (!settings.hitSpin || match.mode !in MODES_WITH_HIT_SPIN || match.combo < SPIN_COMBO || now - spunAt < SPIN_PAUSE_MS) return
        if (match.hitsLanded - match.hitsTaken < SPIN_LEAD || player.health < SPIN_HEALTH) return
        if (!isFree(player, areHandsFree) || Aim.heldYaw != null) return
        spunAt = now
        if (!Whim.strikes(SPIN_CHANCE)) return
        Aim.turnAround(FullTurn.Pace.FLASH)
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

    /** Fait défiler les neuf cases de la barre et revient à la première, sauf si le bot prend un objet entre-temps. */
    private fun scroll(player: EntityPlayer) {
        val inventory = player.inventory
        val first = inventory.currentItem
        if (Inventory.HOTBAR.count { inventory.getStackInSlot(it) != null } < FEWEST_ITEMS) return
        val step = if (RandomUtils.randomBool()) 1 else SLOTS - 1
        scroll.run {
            var slot = first
            repeat(SLOTS) {
                if (mc.thePlayer !== player || inventory.currentItem != slot || Keys.isDown(Key.USE)) return@run
                slot = (slot + step) % SLOTS
                Inventory.selectSlot(slot)
                yield(TICK_MS)
            }
        }
    }

    private companion object {
        /** Les deux joueurs se rapprochent de six blocs pendant un tour. */
        const val SAFE_DISTANCE = 11f

        /** Le saut vient de commencer : il reste le temps d'un tour avant de retomber. */
        const val RISING = 0.2

        const val BOW_PITCH = 55f
        const val GREETING_MS = 5000L

        /** Un duel sur deux, à peu près. */
        const val GREETING_CHANCE = 50
        const val LEAP_CHANCE = 50

        const val LEAP_WAIT_MS = 500L

        const val SLOTS = 9
        const val FEWEST_ITEMS = 3
        const val TICK_MS = 50L

        /** Coups d'affilée sans en prendre un : l'adversaire recule encore. */
        const val SPIN_COMBO = 3
        const val SPIN_PAUSE_MS = 10_000L
        const val SPIN_CHANCE = 40

        /** Coups d'avance, et points de vie : le bot mène. */
        const val SPIN_LEAD = 2
        const val SPIN_HEALTH = 10f

        /**
         * Là où ce tour ne coûte rien. En UHC et en NoDebuff, il ferait perdre un duel sur vingt. En Sumo, le bot regarde
         * où est le vide, et en Combo, l'adversaire touché peut l'être de nouveau aussitôt.
         */
        val MODES_WITH_HIT_SPIN = setOf(BotMode.CLASSIC, BotMode.CLASSIC_V2, BotMode.OP, BotMode.BLITZ, BotMode.BOXING)
    }
}
