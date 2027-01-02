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
import best.spaghetcodes.kira.bot.features.SideShot
import best.spaghetcodes.kira.bot.features.SplashHealing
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
import net.minecraft.potion.Potion
import kotlin.math.max

/**
 * OP : épée, canne, arc, briquet, pommes en or, deux potions de vitesse et deux de régénération.
 *
 * Prend une potion de chaque en courant vers l'adversaire, et les autres dès que leur effet manque et que l'adversaire
 * est loin. Mange dès que la vie baisse, et profite des moments où l'adversaire est occupé pour lui tirer dessus.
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
    private val sideShot = SideShot(bow, opponentWatch)
    private val defence = RodDefence(match, rod, opponentWatch, SWORD_DISTANCE)

    // Potions et repas : un seul à la fois, et rien d'autre pendant ce temps
    private val potion = Script()
    private val meal = Script()
    private val speed = SplashHealing(Potion.moveSpeed, isLeaping = true)
    private val regeneration = SplashHealing(Potion.regeneration, isLeaping = true)
    private var potionAt = 0L

    /** Dernier lancer commencé, même abandonné. */
    private var potionTriedAt = 0L
    private var speedAt = 0L
    private var regenAt = 0L
    private var mealAt = 0L

    /** Tirs déjà faits pendant que l'adversaire est occupé. */
    private var shotsWhileBusy = 0

    // Déplacement
    private var pushForwardUntil = 0L
    private var canStrafe = false

    override fun onStart() {
        Aim.start()
        Mouse.startClicking()
        Movement.startForward()
        Movement.startSprinting()
        potion.run {
            waitUntil(800) { mc.thePlayer?.let { it.onGround && it.getVelocity().lengthVector() > RUNNING } == true }
            throwRunning(SPLASH_SPEED)
            throwRunning(SPLASH_REGENERATION)
        }
    }

    override fun onSearch(player: EntityPlayer) {
        // Un saut l'emmènerait loin de la potion qu'il vient de jeter
        if (!potion.isRunning) updateJump(Float.MAX_VALUE)
    }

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
        if (sideShot.tick(player)) return
        if (arrows.tick(player, distance, isRodOut = rod.isBusy, keepsAway = defence.isHolding)) return

        updateJump(distance)
        moveForward(distance)

        if (!areHandsTaken()) {
            if (distance < 1.5f && !Inventory.isHolding("sword")) Inventory.select("sword")
            if (shouldEat(player, distance)) return eat(opponent, distance)
            if (speed.isSafe(player, opponent)) neededPotion(player, distance)?.let { return potion.run { throwRunning(it) } }
            if (shootBusyOpponent(player, opponent, distance)) return
        }
        // Tant qu'il reste des pommes, manger soigne bien plus vite qu'attendre
        if (!Inventory.has("apple") && defence.tick(player, opponent, distance)) return chase.stop()
        val turnsAway = EntityUtils.entityFacingAway(player, opponent)
        // Tenu à distance, il n'a pas l'épée à portée : ses flèches et son hameçon passent avant la poursuite
        if (chase.isKeptAway && !areHandsTaken() && tryBow(player, opponent, distance, turnsAway)) return
        if (chase.isKeptAway && tryRod(player, opponent, distance)) return
        if (chase.tick(player, opponent, distance, canRun = !areHandsTaken())) return
        if (tryRod(player, opponent, distance)) return
        if (!areHandsTaken() && tryBow(player, opponent, distance, turnsAway)) return
        if (sideShot.keepsSide()) return
        if (!approach.tick(player, opponent, distance, canLookAway = !areHandsTaken() && !turnsAway)) strafe(player, opponent, distance, turnsAway)
    }

    /** Un lancer ou un tir est en cours. */
    private fun areHandsTaken(): Boolean =
        bow.isBusy || sideShot.isActive || rod.isBusy || (Mouse.isRightDown && !Bot.isBlocking)

    override fun gestures() = ongoing(
        "canne" to rod.isBusy, "arc" to bow.isBusy, "élan-de-côté" to sideShot.isActive, "pare" to parry.isActive, "esquive-flèche" to arrows.isActive,
        "poursuite" to chase.isRunning, "tenu-à-distance" to chase.isKeptAway,
        "approche-en-biais" to approach.isRunning, "recul-pour-la-vie" to defence.isHolding,
        "potion" to potion.isRunning, "mange" to meal.isRunning
    )

    override val areHandsFree: Boolean
        get() = !potion.isRunning && !meal.isRunning && !bow.isBusy && !sideShot.isActive && !rod.holdsHands && !parry.isActive

    // --- Potions

    private fun neededPotion(player: EntityPlayer, distance: Float): Int? = when {
        now() - potionTriedAt < POTION_GAP_MS -> null
        distance >= AFAR -> missingFromAfar(player)
        needsSpeed(player) -> SPLASH_SPEED
        needsRegeneration(player) -> SPLASH_REGENERATION
        else -> null
    }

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

    /**
     * La potion à jeter quand l'adversaire est trop loin pour en profiter ou frapper, ou null. Elle ne coûte alors presque
     * rien : inutile d'attendre la fin du dernier effet ou une blessure. Gardée plus longtemps, elle finit souvent inutilisée.
     */
    private fun missingFromAfar(player: EntityPlayer): Int? {
        // Un effet tout juste pris n'est pas encore annoncé par le serveur
        if (now() - match.startedAt < OPENING_MS || now() - potionAt < POTION_GAP_MS) return null
        if (ticksLeft(player, Potion.moveSpeed) <= SPEED_ENDING_TICKS && Inventory.hasDamage(SPLASH_SPEED)) return SPLASH_SPEED
        // La régénération plus forte d'une pomme annulerait celle de la potion
        val isHealing = (player.getActivePotionEffect(Potion.regeneration)?.amplifier ?: 0) > 0 || now() - mealAt < MEAL_MS
        val needsIt = !isHealing && ticksLeft(player, Potion.regeneration) <= REGEN_ENDING_TICKS
        return SPLASH_REGENERATION.takeIf { needsIt && Inventory.hasDamage(it) }
    }

    private fun ticksLeft(player: EntityPlayer, effect: Potion): Int = player.getActivePotionEffect(effect)?.duration ?: 0

    private fun isPotionAllowed(): Boolean = now() - match.startedAt >= OPENING_MS && now() - potionAt > 3500

    /** Jette une potion devant soi sans ralentir, et garde son cap jusqu'à ce qu'elle éclate sur lui. */
    private suspend fun ScriptScope.throwRunning(potionId: Int) {
        val player = mc.thePlayer ?: return
        val splash = if (potionId == SPLASH_SPEED) speed else regeneration
        if (!splash.isSafe(player, match.opponent)) return
        val before = splash.count()
        potionTriedAt = now()
        splash.start(player, match.opponent, 1)
        waitUntil(THROW_MAX_MS) { !splash.isActive }
        // L'adversaire est arrivé trop vite : la potion attendra
        if (splash.count() < before) remember(potionId)
    }

    private fun remember(potionId: Int) {
        potionAt = now()
        if (potionId == SPLASH_SPEED) speedAt = potionAt else regenAt = potionAt
    }

    // --- Pommes en or

    private fun shouldEat(player: EntityPlayer, distance: Float): Boolean {
        if (now() - mealAt < MEAL_GAP_MS || now() - potionAt < 3500 || !Inventory.has("apple")) return false
        val life = player.health + player.absorptionAmount
        // Loin de lui, ou pendant qu'il se soigne aussi, une pomme ne coûte presque rien, même sans urgence
        val hasTime = distance >= CALM_DISTANCE && life <= CALM_LIFE || opponentWatch.isBusy && distance >= 3f && life <= 14f
        if (hasTime && !isPotionStillUseful(player)) return true
        // En danger, manger passe avant tout
        return player.health < if (now() - regenAt < 30_000) 11f else 12f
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

    private fun tryBow(player: EntityPlayer, opponent: EntityPlayer, distance: Float, turnsAway: Boolean): Boolean {
        val isInRange = if (turnsAway || chase.isKeptAway) distance in 10f..30f else distance in 28f..33f
        if (!isInRange || !hasArrow() || now() - potionAt <= 5000) return false
        sideShot.start(player, opponent, distance) { bow.shoot() }
        return true
    }

    private fun hasArrow(): Boolean = Inventory.has("bow") && Inventory.count("arrow") > 0

    // --- Déplacement

    /** Saute pour aller plus vite de loin, sauf si l'adversaire peut viser : en l'air, on ne s'écarte plus. */
    private fun updateJump(distance: Float) {
        val canBeAimedAt = opponentWatch.holdsBow || (opponentWatch.holdsRod && distance < 15f)
        if (distance > 8.8f && speedAt != 0L && !canBeAimedAt) {
            Movement.startJumping()
        } else {
            Movement.stopJumping()
        }
    }

    private fun moveForward(distance: Float) {
        if (distance < 1.4f && now() >= pushForwardUntil) Movement.stopForward() else Movement.startForward()
    }

    private fun strafe(player: EntityPlayer, opponent: EntityPlayer, distance: Float, turnsAway: Boolean) {
        when {
            !canStrafe -> Strafe.stop()
            turnsAway -> Strafe.towards(Side.left(WorldUtils.leftOrRightToPoint(player, WorldUtils.CENTER)))
            else -> Strafe.around(opponent, distance)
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

        /** Assez loin pour reprendre une potion avant que l'effet manque. */
        const val AFAR = 9f

        /** Course lancée, en blocs par tick. */
        const val RUNNING = 0.15

        /** Ce qui reste d'un effet quand le bot reprend la potion de loin : le reste est perdu, mais il ne manque jamais. */
        const val SPEED_ENDING_TICKS = 300
        const val REGEN_ENDING_TICKS = 100

        /** Délai entre deux potions jetées de loin, et le temps de manger une pomme et d'en voir l'effet. */
        const val POTION_GAP_MS = 1000L
        const val MEAL_MS = 2500L
        const val THROW_MAX_MS = 2500

        /** Dix secondes : cinq points de vie encore à venir. */
        const val LONG_REGEN_TICKS = 200

        /** Au-dessus, la régénération serait gaspillée. */
        const val REGEN_HEALTH = 16f

        /**
         * De plus loin, et avec moins de vie que cela, il mange. Attendre la moitié de la vie le faisait mourir avec quatre à six
         * pommes en réserve dans plus d'une défaite simulée sur deux.
         */
        const val CALM_DISTANCE = 7f
        const val CALM_LIFE = 16f

        /** Délai entre deux pommes, et avant de réessayer quand le repas a été coupé. */
        const val MEAL_GAP_MS = 4500L
        const val RETRY_MS = 1000L
    }
}
