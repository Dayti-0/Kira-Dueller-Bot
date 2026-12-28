package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.ScriptScope
import best.spaghetcodes.kira.bot.Strategy
import best.spaghetcodes.kira.bot.features.Approach
import best.spaghetcodes.kira.bot.features.ArrowDefence
import best.spaghetcodes.kira.bot.features.BowShooter
import best.spaghetcodes.kira.bot.features.Chase
import best.spaghetcodes.kira.bot.features.IncomingArrow
import best.spaghetcodes.kira.bot.features.OpponentWatch
import best.spaghetcodes.kira.bot.features.RodDefence
import best.spaghetcodes.kira.bot.features.RodParams
import best.spaghetcodes.kira.bot.features.RodTactics
import best.spaghetcodes.kira.bot.features.Side
import best.spaghetcodes.kira.bot.features.Strafe
import best.spaghetcodes.kira.bot.features.SwordParry
import best.spaghetcodes.kira.bot.features.consume
import best.spaghetcodes.kira.bot.features.lookDown
import best.spaghetcodes.kira.bot.pause
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemFood
import net.minecraft.item.ItemPotion
import net.minecraft.potion.Potion
import net.minecraft.util.Vec3
import kotlin.math.hypot
import kotlin.math.max

/**
 * OP : épée, canne, arc, briquet, pommes en or, deux potions de vitesse et deux de régénération.
 *
 * Prend une potion de chaque au départ et garde les autres pour la suite, mange
 * dès que la vie baisse, et profite des moments où l'adversaire est occupé pour lui tirer dessus.
 */
class OP(match: Match, values: ParamValues) : Strategy(match) {

    private val params = OpParams(values)
    private val opponentWatch = OpponentWatch(values)
    private val bow = BowShooter()
    private val rod = RodTactics(RodParams(values), opponentWatch, bow)
    private val arrows = ArrowDefence(bow, opponentWatch, SwordParry())
    private val chase = Chase()
    private val approach = Approach(opponentWatch)
    private val defence = RodDefence(match, rod, opponentWatch)

    // Potions et repas : un seul à la fois, et rien d'autre pendant ce temps
    private val potion = Script()
    private val meal = Script()
    private var potionAt = 0L
    private var speedAt = 0L
    private var regenAt = 0L
    private var mealAt = 0L

    private val shots = OpShots()
    private var retryPotionAt = 0L

    // Déplacement
    private var pushForwardUntil = 0L
    private var noJumpUntil = 0L
    private var canStrafe = false

    override fun onStart() {
        Aim.start()
        potion.run {
            pause(150..250)
            splash(SPLASH_SPEED)
            if (distanceToOpponent() >= OPENING_REGEN_DISTANCE) splash(SPLASH_REGENERATION)
            Movement.startForward()
            Movement.startSprinting()
        }
    }

    override fun onSearch(player: EntityPlayer) {
        if (!potion.isRunning && !meal.isRunning) updateJump(Float.MAX_VALUE)
    }

    override fun onHitLanded() {
        if (potion.isRunning || meal.isRunning) return
        if (Inventory.isHolding("rod")) {
            Movement.wTap(300)
        } else if (Inventory.isHolding("sword")) {
            // Bloquer relance le sprint comme un W-tap, sans s'arrêter d'avancer
            if (distanceToOpponent() < 2f) {
                Mouse.rightClick(RandomUtils.randomIntInRange(60, 90))
            } else {
                Movement.wTap(100)
            }
            pushForwardUntil = now() + RandomUtils.randomIntInRange(220, 280)
        }
    }

    override fun onTick(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        approach.stop()
        opponentWatch.update(opponent)
        rod.observe(opponent, distance)
        chase.observe(player, opponent, distance)
        shots.observe(distance)
        if (player.isPotionActive(Potion.moveSpeed) && player.isPotionActive(Potion.regeneration)) canStrafe = true
        if (now() - match.startedAt >= OPENING_MS) canStrafe = true

        if (!player.isSprinting) Movement.startSprinting()
        if (potion.isRunning || meal.isRunning) {
            chase.stop()
            Mouse.stopClicking()
            Strafe.stop()
            return
        }
        Aim.heldPitch = null
        Aim.isFleeing = false
        Mouse.startClicking()
        if (bow.isDrawing && (distance < 8f || !player.canEntityBeSeen(opponent))) bow.giveUp()
        if (arrows.tick(player, opponent, distance, isRodOut = rod.isBusy, keepsAway = defence.isHolding)) return

        updateJump(distance)
        moveForward(distance)

        if (!areHandsTaken()) {
            if (distance < 1.5f && !Inventory.isHolding("sword")) Inventory.select("sword")
            if (shouldEat(player, distance)) return eat(opponent, distance)
            if (isPotionAllowed() && distance >= PREPARE_DISTANCE && player.hurtTime == 0 && !opponentWatch.isDrawingBow) {
                val id = when {
                    needsRegeneration(player) -> SPLASH_REGENERATION
                    needsSpeed(player) -> SPLASH_SPEED
                    else -> null
                }
                if (id != null) return potion.run { splash(id) }
            }
        }
        // Tant qu'il reste des pommes, manger soigne bien plus vite qu'attendre
        if (defence.tick(player, opponent, distance, allowed = !Inventory.has("apple") && !bow.isBusy)) return chase.stop()
        val turnsAway = EntityUtils.entityFacingAway(player, opponent)
        if (!areHandsTaken() && tryBow(player, opponent, distance, turnsAway)) return
        if (chase.tick(player, opponent, distance, canRun = !areHandsTaken())) return
        // La canne repousserait un peu plus celui qui refuse déjà le contact
        if (!chase.isKeptAway && rod.tryCast(player, opponent, distance, opponentWatch.isAiming)) return
        if (!approach.tick(player, opponent, distance, canLookAway = !areHandsTaken() && !turnsAway)) strafe(player, distance, turnsAway)
    }

    /** Un lancer ou un tir est en cours. */
    private fun areHandsTaken(): Boolean =
        bow.isBusy || rod.isBusy || (Mouse.isRightDown && !Bot.isBlocking)

    // --- Potions

    private fun needsSpeed(player: EntityPlayer): Boolean =
        !player.isPotionActive(Potion.moveSpeed) && now() - speedAt > 15_000 &&
            Inventory.hasDamage(SPLASH_SPEED)

    /** La régénération sert surtout entre les pommes, ou quand il n'y en a plus. */
    private fun needsRegeneration(player: EntityPlayer): Boolean {
        if (player.isPotionActive(Potion.regeneration) || player.health > REGEN_HEALTH) return false
        if (!Inventory.hasDamage(SPLASH_REGENERATION)) return false
        val sinceMeal = now() - mealAt
        if (!Inventory.has("apple")) return sinceMeal >= 6000
        return sinceMeal >= max(params.secondRegenGapDelayMs, 6000)
    }

    private fun isPotionAllowed(): Boolean =
        now() >= retryPotionAt && now() - match.startedAt >= OPENING_MS && now() - potionAt > 3500

    /** S'écarte en gardant la cible en vue. Un délai expiré ne donne jamais le feu vert. */
    private suspend fun ScriptScope.splash(id: Int) {
        val player = mc.thePlayer ?: return
        val effect = if (id == SPLASH_SPEED) Potion.moveSpeed else Potion.regeneration
        if (!Inventory.hasDamage(id) || player.isPotionActive(effect)) return
        chase.stop()
        Mouse.stopClicking()
        Mouse.releaseRight()
        Movement.releaseJump()
        Movement.stopForward()
        Movement.stopBackward()
        Strafe.stop()
        Aim.heldYaw = null
        Aim.projectile = null
        try {
            if (!safeToSplash(player)) {
                val back = Movement.direction(player, -1, 0) ?: return
                if (!WorldUtils.hasRoom(player, back, 3)) return
                Movement.startBackward()
                waitUntil(params.feetSplashRetreatMaxMs) {
                    safeToSplash(player) || player.hurtTime > 0 || distanceToOpponent() < PREPARE_DISTANCE ||
                        !WorldUtils.hasRoom(player, back, 1)
                }
                Movement.stopBackward()
                if (!safeToSplash(player)) return
            }
            // Laisser le serveur voir la direction avant le clic. Ne plus pivoter avant l'impact.
            Aim.heldYaw = player.rotationYaw
            lookDown(89..89)
            if (!Inventory.selectByDamage(id)) return
            yield(100L)
            val settled = waitUntil(350) {
                !safeToSplash(player) || SplashWindow.ready(
                    player.onGround, player.getVelocity().let { hypot(it.xCoord, it.zCoord) }, player.rotationPitch
                )
            }
            if (!settled || !safeToSplash(player) || player.heldItem?.itemDamage != id || player.isPotionActive(effect)) return
            if (IncomingArrow.all(player).any { it.isAtBodyHeight && it.pass.ticks <= 6 && it.gap(0.0) < 0.3 }) return
            Mouse.rightClick(100)
            val applied = waitUntil(500) { player.isPotionActive(effect) }
            if (applied) remember(id)
        } finally {
            Mouse.releaseRight()
            Inventory.select("sword")
            Aim.heldPitch = null
            Aim.heldYaw = null
            Movement.stopBackward()
            Movement.startForward()
            retryPotionAt = now() + 1200
            noJumpUntil = now() + 250
        }
    }

    private fun safeToSplash(player: EntityPlayer): Boolean {
        if (opponentWatch.isDrawingBow || player.hurtTime > 0) return false
        val enemy = match.opponent ?: return !match.hasContact && now() - match.startedAt < OPENING_MS
        val towardsMe = Vec3(player.posX - enemy.posX, 0.0, player.posZ - enemy.posZ).normalize()
        val closing = enemy.getVelocity().dotProduct(towardsMe)
        return SplashWindow.safe(distanceToOpponent(), params.feetSplashSafeDistance, closing, player.hurtTime)
    }

    private fun remember(potionId: Int) {
        potionAt = now()
        if (potionId == SPLASH_SPEED) speedAt = potionAt else regenAt = potionAt
    }

    // --- Pommes en or

    private fun shouldEat(player: EntityPlayer, distance: Float): Boolean {
        if (now() - mealAt < 4500 || now() - potionAt < 3500 || !Inventory.has("apple")) return false
        // Il se soigne aussi : manger garde l'égalité, même sans urgence
        val hasTime = opponentWatch.isBusy && distance >= 3f && player.health + player.absorptionAmount <= 14f
        if (hasTime && !isPotionStillUseful(player)) return true
        // En danger, manger passe avant tout
        return player.health < if (now() - regenAt < 30_000) 8f else 10f
    }

    /** Une pomme remplace la régénération de la potion : tout ce qui en restait serait perdu. */
    private fun isPotionStillUseful(player: EntityPlayer): Boolean {
        val effect = player.getActivePotionEffect(Potion.regeneration) ?: return false
        return effect.amplifier == 0 && effect.duration > LONG_REGEN_TICKS
    }

    private fun eat(opponent: EntityPlayer, distance: Float) = meal.run {
        mealAt = now()
        Movement.stopForward()
        Movement.startBackward()
        keepAway(opponent, distance)
        if (!rod.isBusy && consume { Inventory.select("apple") }) mealAt = now()
        Movement.stopBackward()
        Movement.startForward()
    }

    /** Repousse l'adversaire avant de manger : un feu entre les deux joueurs, ou un coup de canne. */
    private suspend fun ScriptScope.keepAway(opponent: EntityPlayer, distance: Float) {
        if (distance <= 3.5f && Inventory.select("flintandsteel")) {
            lookDown(44..50)
            Mouse.releaseRight()
            Mouse.rightClick(RandomUtils.randomIntInRange(80, 110))
            pause(200..290)
            Aim.heldPitch = null
        } else if (distance in 3.5f..6f && rod.isReady) {
            rod.cast(opponent, distance)
            waitUntil(900) { !rod.isBusy }
        }
    }

    // --- Arc

    private fun tryBow(player: EntityPlayer, opponent: EntityPlayer, distance: Float, turnsAway: Boolean): Boolean {
        if (distance < 9f || distance > 27f || opponentWatch.holdsBow || now() - potionAt <= 5000) return false
        val held = opponent.heldItem?.item
        val healing = opponentWatch.isBusy && (held is ItemFood || held is ItemPotion)
        if (!shots.canShoot(now(), Inventory.count("arrow"), distance, healing, turnsAway || opponentWatch.isStill)) return false
        if (!Inventory.has("bow") || !player.canEntityBeSeen(opponent)) return false
        chase.stop()
        Movement.releaseJump()
        bow.shoot(if (healing) 850..1000 else 1030..1110) { shots.fired(now()) }
        return true
    }

    // --- Déplacement

    /** Saute pour aller plus vite de loin, sauf si l'adversaire peut viser : en l'air, on ne s'écarte plus. */
    private fun updateJump(distance: Float) {
        val canBeAimedAt = opponentWatch.holdsBow || (opponentWatch.holdsRod && distance < 15f)
        if (distance > 8.8f && speedAt != 0L && now() >= noJumpUntil && !canBeAimedAt) {
            Movement.startJumping()
        } else {
            Movement.stopJumping()
        }
    }

    private fun moveForward(distance: Float) {
        if (distance < 1.4f && now() >= pushForwardUntil) Movement.stopForward() else Movement.startForward()
    }

    private fun strafe(player: EntityPlayer, distance: Float, turnsAway: Boolean) {
        when {
            !canStrafe -> Strafe.stop()
            turnsAway -> Strafe.towards(Side.left(WorldUtils.leftOrRightToPoint(player, WorldUtils.CENTER)))
            distance < Strafe.MIN_DISTANCE -> Strafe.stop()
            else -> Strafe.wander()
        }
    }

    private companion object {
        /** Valeurs de dégâts des potions jetables du kit. */
        const val SPLASH_REGENERATION = 16385
        const val SPLASH_SPEED = 16386

        /** Durée de l'approche : pas de seconde potion avant. */
        const val OPENING_MS = 5500L

        /** En dessous, l'adversaire arriverait pendant le lancer. */
        const val OPENING_REGEN_DISTANCE = 12f
        const val PREPARE_DISTANCE = 5f

        /** Dix secondes : cinq points de vie encore à venir. */
        const val LONG_REGEN_TICKS = 200

        /** Au-dessus, la régénération serait gaspillée. */
        const val REGEN_HEALTH = 16f
    }
}
