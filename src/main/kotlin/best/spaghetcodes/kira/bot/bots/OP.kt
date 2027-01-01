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
import best.spaghetcodes.kira.bot.features.OpponentWatch
import best.spaghetcodes.kira.bot.features.RodDefence
import best.spaghetcodes.kira.bot.features.RodParams
import best.spaghetcodes.kira.bot.features.RodTactics
import best.spaghetcodes.kira.bot.features.Side
import best.spaghetcodes.kira.bot.features.Strafe
import best.spaghetcodes.kira.bot.features.SwordParry
import best.spaghetcodes.kira.bot.features.consume
import best.spaghetcodes.kira.bot.features.lookDown
import best.spaghetcodes.kira.bot.features.splashAtFeet
import best.spaghetcodes.kira.bot.features.throwPotion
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
import net.minecraft.potion.Potion
import kotlin.math.abs
import kotlin.math.max

/**
 * OP : épée, canne, arc, briquet, pommes en or, deux potions de vitesse et deux de régénération.
 *
 * Prend une potion de chaque en courant vers l'adversaire et garde les autres pour la suite, mange
 * dès que la vie baisse, et profite des moments où l'adversaire est occupé pour lui tirer dessus.
 */
class OP(match: Match, values: ParamValues) : Strategy(match) {

    private val params = OpParams(values)
    private val opponentWatch = OpponentWatch(values)
    private val bow = BowShooter()
    private val rod = RodTactics(RodParams(values), opponentWatch, bow)
    private val parry = SwordParry()
    private val arrows = ArrowDefence(bow, opponentWatch, parry)
    private val chase = Chase()
    private val approach = Approach(opponentWatch)
    private val defence = RodDefence(match, rod, opponentWatch, SWORD_DISTANCE)

    // Potions et repas : un seul à la fois, et rien d'autre pendant ce temps
    private val potion = Script()
    private val meal = Script()
    private var potionAt = 0L
    private var speedAt = 0L
    private var regenAt = 0L
    private var mealAt = 0L

    /** Tirs déjà faits pendant que l'adversaire est occupé. */
    private var shotsWhileBusy = 0

    // Déplacement
    private var pushForwardUntil = 0L
    private var noJumpUntil = 0L
    private var canStrafe = false

    override fun onStart() {
        Aim.start()
        Mouse.startClicking()
        Movement.startForward()
        Movement.startSprinting()
        potion.run {
            pause(220..380)
            throwAhead(SPLASH_SPEED)
            if (distanceToOpponent() >= OPENING_REGEN_DISTANCE) throwAhead(SPLASH_REGENERATION)
        }
    }

    override fun onSearch(player: EntityPlayer) = updateJump(Float.MAX_VALUE)

    override fun onHitLanded() {
        if (Inventory.isHolding("rod")) {
            zTap()
        } else if (Inventory.isHolding("sword")) {
            // Bloquer relance le sprint comme un Z-tap, sans s'arrêter d'avancer
            if (distanceToOpponent() < 2f) {
                Mouse.rightClick(RandomUtils.randomIntInRange(60, 90))
            } else {
                zTap()
            }
            pushForwardUntil = now() + RandomUtils.randomIntInRange(220, 280)
        }
    }

    override fun onTick(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        approach.stop()
        opponentWatch.update(opponent)
        rod.observe(opponent, distance)
        chase.observe(player, opponent, distance)
        if (!opponentWatch.isBusy) shotsWhileBusy = 0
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
        if (arrows.tick(player, distance, isRodOut = rod.isBusy, keepsAway = defence.isHolding)) return

        updateJump(distance)
        moveForward(distance)

        if (!areHandsTaken()) {
            if (distance < 1.5f && !Inventory.isHolding("sword")) Inventory.select("sword")
            if (shouldEat(player, distance)) return eat(opponent, distance)
            if (needsSpeed(player)) return potion.run { throwAtFeet(SPLASH_SPEED) }
            if (needsRegeneration(player)) return potion.run { throwAtFeet(SPLASH_REGENERATION) }
            if (shootBusyOpponent(player, opponent, distance)) return
        }
        // Tant qu'il reste des pommes, manger soigne bien plus vite qu'attendre
        if (!Inventory.has("apple") && defence.tick(player, opponent, distance)) return chase.stop()
        val turnsAway = EntityUtils.entityFacingAway(player, opponent)
        // Tenu à distance, il n'a pas l'épée à portée : ses flèches et son hameçon passent avant la poursuite
        if (chase.isKeptAway && !areHandsTaken() && tryBow(distance, turnsAway)) return
        if (chase.isKeptAway && tryRod(player, opponent, distance)) return
        if (chase.tick(player, opponent, distance, canRun = !areHandsTaken())) return
        if (tryRod(player, opponent, distance)) return
        if (!areHandsTaken() && tryBow(distance, turnsAway)) return
        if (!approach.tick(player, opponent, distance, canLookAway = !areHandsTaken() && !turnsAway)) strafe(player, distance, turnsAway)
    }

    /** Un lancer ou un tir est en cours. */
    private fun areHandsTaken(): Boolean =
        bow.isBusy || rod.isBusy || (Mouse.isRightDown && !Bot.isBlocking)

    override fun gestures() = ongoing(
        "canne" to rod.isBusy, "arc" to bow.isBusy, "pare" to parry.isActive, "esquive-flèche" to arrows.isActive,
        "poursuite" to chase.isRunning, "tenu-à-distance" to chase.isKeptAway,
        "approche-en-biais" to approach.isRunning, "recul-pour-la-vie" to defence.isHolding,
        "potion" to potion.isRunning, "mange" to meal.isRunning
    )

    override val areHandsFree: Boolean
        get() = !potion.isRunning && !meal.isRunning && !bow.isBusy && !rod.holdsHands && !parry.isActive

    // --- Potions

    private fun needsSpeed(player: EntityPlayer): Boolean =
        isPotionAllowed() && !player.isPotionActive(Potion.moveSpeed) && now() - speedAt > 15_000 &&
            Inventory.hasDamage(SPLASH_SPEED)

    /** La régénération sert surtout entre les pommes, ou quand il n'y en a plus. */
    private fun needsRegeneration(player: EntityPlayer): Boolean {
        if (!isPotionAllowed() || player.isPotionActive(Potion.regeneration) || player.health > REGEN_HEALTH) return false
        if (!Inventory.hasDamage(SPLASH_REGENERATION)) return false
        val sinceMeal = now() - mealAt
        if (!Inventory.has("apple")) return sinceMeal >= 6000
        return sinceMeal >= max(params.secondRegenGapDelayMs, 6000) && !opponentWatch.isBusy
    }

    private fun isPotionAllowed(): Boolean = now() - match.startedAt >= OPENING_MS && now() - potionAt > 3500

    /** Jette une potion devant soi sans ralentir, et passe dans le nuage en courant. */
    private suspend fun ScriptScope.throwAhead(potionId: Int) {
        val player = mc.thePlayer ?: return
        Movement.startForward()
        Movement.startSprinting()
        Movement.stopJumping()
        waitUntil(800) { player.onGround && player.getVelocity().let { abs(it.xCoord) + abs(it.zCoord) } > 0.15 }
        pause(160..240)
        Aim.heldPitch = if (RandomUtils.randomBool()) 0f else -RandomUtils.randomIntInRange(6, 12).toFloat()
        throwPotion { Inventory.selectByDamage(potionId) }
        Aim.heldPitch = null
        remember(potionId)
        Movement.singleJump(RandomUtils.randomIntInRange(180, 240))
    }

    /** Jette une potion à ses pieds, à l'écart de l'adversaire. */
    private suspend fun ScriptScope.throwAtFeet(potionId: Int) {
        splashAtFeet(params.feetSplashSafeDistance, params.feetSplashRetreatMaxMs, ::distanceToOpponent) {
            Inventory.selectByDamage(potionId)
        }
        remember(potionId)
        noJumpUntil = now() + 2000
    }

    private fun remember(potionId: Int) {
        potionAt = now()
        if (potionId == SPLASH_SPEED) speedAt = potionAt else regenAt = potionAt
    }

    // --- Pommes en or

    private fun shouldEat(player: EntityPlayer, distance: Float): Boolean {
        if (now() - mealAt < MEAL_GAP_MS || now() - potionAt < 3500 || !Inventory.has("apple")) return false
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
        // Rien d'avalé : inutile d'attendre qu'une pomme fasse effet
        if (!consume { Inventory.select("apple") }) mealAt = now() - MEAL_GAP_MS + RETRY_MS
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
            waitUntil(500) { !rod.isBusy }
        }
    }

    // --- Arc

    private fun shootBusyOpponent(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        // De plus près, courir le frapper rapporte plus qu'une flèche
        if (!opponentWatch.isBusy || shotsWhileBusy >= 2 || distance !in 9f..20f) return false
        if (!hasArrow() || !player.canEntityBeSeen(opponent)) return false
        shotsWhileBusy++
        bow.shoot(850..1000)
        return true
    }

    private fun tryRod(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean =
        chase.letsRod && rod.tryCast(player, opponent, distance, opponentWatch.isAiming)

    private fun tryBow(distance: Float, turnsAway: Boolean): Boolean {
        val isInRange = if (turnsAway || chase.isKeptAway) distance in 10f..30f else distance in 28f..33f
        if (!isInRange || !hasArrow() || now() - potionAt <= 5000) return false
        bow.shoot()
        return true
    }

    private fun hasArrow(): Boolean = Inventory.has("bow") && Inventory.count("arrow") > 0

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
        /** Avec l'effet de vitesse, l'adversaire est au contact avant que la canne soit relancée. */
        const val SWORD_DISTANCE = 4f

        /** Valeurs de dégâts des potions jetables du kit. */
        const val SPLASH_REGENERATION = 16385
        const val SPLASH_SPEED = 16386

        /** Durée de l'approche : pas de seconde potion avant. */
        const val OPENING_MS = 5500L

        /** En dessous, l'adversaire arriverait pendant le lancer. */
        const val OPENING_REGEN_DISTANCE = 19.5f

        /** Dix secondes : cinq points de vie encore à venir. */
        const val LONG_REGEN_TICKS = 200

        /** Au-dessus, la régénération serait gaspillée. */
        const val REGEN_HEALTH = 16f

        /** Délai entre deux pommes, et avant de réessayer quand le repas a été coupé. */
        const val MEAL_GAP_MS = 4500L
        const val RETRY_MS = 1000L
    }
}
