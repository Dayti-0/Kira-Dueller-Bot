package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.ScriptScope
import best.spaghetcodes.kira.bot.Strategy
import best.spaghetcodes.kira.bot.features.Chase
import best.spaghetcodes.kira.bot.features.EFFECT_DELAY_MS
import best.spaghetcodes.kira.bot.features.HotbarRefill
import best.spaghetcodes.kira.bot.features.PearlEscape
import best.spaghetcodes.kira.bot.features.Potions
import best.spaghetcodes.kira.bot.features.SplashHealing
import best.spaghetcodes.kira.bot.features.Strafe
import best.spaghetcodes.kira.bot.features.consume
import best.spaghetcodes.kira.bot.pause
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.player.Projectile
import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.RandomUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemFood
import net.minecraft.potion.Potion

/**
 * NoDebuff : épée, une trentaine de potions de soin à jeter, vitesse, résistance au feu et perles.
 *
 * Les deux joueurs ont de quoi se soigner longtemps : gagne celui qui perd le moins de potions, et qui n'est jamais
 * pris sans une dans la barre.
 */
class NoDebuff(match: Match, values: ParamValues) : Strategy(match) {

    private val params = NoDebuffParams(values)
    private val chase = Chase()
    private val healing = SplashHealing()
    private val refill = HotbarRefill()
    private val escape = PearlEscape("sword", minRoom = 10.0)

    /** Boire, manger ou lancer une perle : une seule chose à la fois. */
    private val action = Script()
    private var retryAt = 0L

    /** Dernier effet bu, que le jeu ne montre pas encore. */
    private var drunk: Potion? = null
    private var drunkAt = 0L
    private var pearlAt = 0L

    override fun onStart() {
        Aim.start()
        Movement.startSprinting()
        action.run {
            pause(150..300)
            for (effect in BUFFS) drink(effect)
        }
    }

    override fun onEnd(won: Boolean?) = refill.close()

    /** Pas de Z-tap : repoussé loin, l'adversaire aurait le temps de jeter ses potions sans prendre de coup. */
    override fun onHitLanded() {}

    override fun onSprintLost() {}

    override fun gestures() = ongoing(
        "potion" to action.isRunning, "soin" to healing.isActive, "remplit-la-barre" to refill.isActive,
        "perle" to escape.isActive, "poursuite" to chase.isRunning, "tenu-à-distance" to chase.isKeptAway
    )

    override val areHandsFree: Boolean
        get() = !isBusy

    private val isBusy: Boolean
        get() = action.isRunning || healing.isActive || refill.isActive || escape.isActive

    override fun onTick(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        chase.observe(player, opponent, distance)
        if (!isBusy && isInDanger(player, distance) && flee(player, opponent)) return
        if (!healing.isActive && !refill.isActive && !escape.isActive && needsHealing(player) && healing.has() && canThrow(player, distance)) {
            action.cancel()
            chase.stop()
            Aim.projectile = null
            return healing.start(player, opponent, if (player.health <= params.doubleHealHealth) 2 else 1)
        }
        if (isBusy) return
        if (prepare(player, distance)) return chase.stop()

        if (!Inventory.isHolding("sword")) Inventory.select("sword")
        if (!player.isSprinting) Movement.startSprinting()
        Mouse.startClicking()
        Movement.startForward()
        if (chase.tick(player, opponent, distance, canRun = true)) return
        if (distance > JUMP_DISTANCE) Movement.startJumping() else Movement.stopJumping()
        if (distance < Strafe.MIN_DISTANCE) Strafe.stop() else Strafe.wander()
    }

    private fun needsHealing(player: EntityPlayer): Boolean = player.health <= params.healHealth && !healing.isHealing

    /**
     * Un coup reçu pendant la chute de la potion envoie le bot loin d'elle. Le bon moment est donc hors de portée, ou
     * juste après un coup : l'adversaire ne peut plus blesser avant une demi-seconde.
     */
    private fun canThrow(player: EntityPlayer, distance: Float): Boolean =
        distance >= SAFE_DISTANCE || player.hurtTime >= JUST_HURT || player.health <= params.doubleHealHealth

    private fun isInDanger(player: EntityPlayer, distance: Float): Boolean =
        player.health <= ESCAPE_HEALTH && distance < SAFE_DISTANCE && !healing.isHealing && healing.has()

    /** Une perle ne blesse pas : elle met hors de portée, le temps de jeter une potion tranquillement. */
    private fun flee(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        if (!canPearl()) return false
        val way = escape.findWay(player, opponent) ?: return false
        pearlAt = now()
        chase.stop()
        Aim.projectile = null
        Mouse.stopClicking()
        escape.start(way)
        return true
    }

    /** Profite de la distance pour remplir la barre, boire ou manger. Vrai si le bot s'y met. */
    private fun prepare(player: EntityPlayer, distance: Float): Boolean {
        if (now() < retryAt) return false
        val missing = refill.missing()
        val isOut = !healing.has() && missing > 0
        when {
            isOut && needsHealing(player) || missing > 0 && distance >= params.refillDistance ->
                refill.start { taken -> taken >= MIN_TAKEN && distanceToOpponent() < CONTACT }
            distance >= DRINK_DISTANCE && BUFFS.any { isMissing(player, it) && Potions.find(it) >= 0 } ->
                action.run { drink(BUFFS.first { isMissing(player, it) && Potions.find(it) >= 0 }) }
            distance >= DRINK_DISTANCE && player.foodStats.foodLevel <= HUNGRY && foodSlot() >= 0 ->
                action.run { if (!consume { Inventory.selectSlot(foodSlot()) }) retryLater() }
            canPearl() && distance > params.chasePearlDistance -> action.run { throwPearl() }
            else -> return false
        }
        return true
    }

    private fun isMissing(player: EntityPlayer, effect: Potion) =
        !player.isPotionActive(effect) && !(effect === drunk && now() - drunkAt < EFFECT_DELAY_MS)

    private suspend fun ScriptScope.drink(effect: Potion) {
        val slot = Potions.find(effect)
        if (slot < 0) return
        Strafe.stop()
        Movement.stopJumping()
        Movement.stopForward()
        if (consume { Inventory.selectSlot(slot) }) {
            drunk = effect
            drunkAt = now()
        } else {
            retryLater()
        }
    }

    private fun foodSlot(): Int = Inventory.find { it.item is ItemFood }

    private fun canPearl(): Boolean = now() - pearlAt > PEARL_COOLDOWN_MS && Inventory.has("pearl")

    private suspend fun ScriptScope.throwPearl() {
        pearlAt = now()
        Mouse.stopClicking()
        Mouse.releaseRight()
        Inventory.select("pearl")
        Aim.projectile = Projectile.ENDER_PEARL
        pause(250..400)
        Mouse.rightClick(RandomUtils.randomIntInRange(60, 90))
        pause(120..180)
        Aim.projectile = null
        Inventory.select("sword")
    }

    private fun retryLater() {
        retryAt = now() + 1500
    }

    private companion object {
        val BUFFS = listOf(Potion.moveSpeed, Potion.fireResistance)
        const val JUMP_DISTANCE = 8f
        const val DRINK_DISTANCE = 7f

        /** Distance où l'adversaire ne touchera pas avant que la potion éclate, et ticks rouges restants d'un coup tout juste reçu. */
        const val SAFE_DISTANCE = 5.5f
        const val JUST_HURT = 8

        /** Rejoint par l'adversaire, il referme l'inventaire, mais avec au moins deux potions de plus. */
        const val MIN_TAKEN = 2
        const val CONTACT = 4.5f

        /** Plus tôt, il gâcherait la perle ; plus tard, il serait mort avant qu'elle arrive. */
        const val ESCAPE_HEALTH = 8f
        const val HUNGRY = 12
        const val PEARL_COOLDOWN_MS = 16_000L
    }
}
