package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.BlitzKit
import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.features.Beasts
import best.spaghetcodes.kira.bot.features.Breach
import best.spaghetcodes.kira.bot.features.Detour
import best.spaghetcodes.kira.bot.features.EFFECT_DELAY_MS
import best.spaghetcodes.kira.bot.features.Evasion
import best.spaghetcodes.kira.bot.features.HotbarSetup
import best.spaghetcodes.kira.bot.features.KitPicker
import best.spaghetcodes.kira.bot.features.PotionSwirls
import best.spaghetcodes.kira.bot.features.Potions
import best.spaghetcodes.kira.bot.features.SplashHealing
import best.spaghetcodes.kira.bot.features.consume
import best.spaghetcodes.kira.bot.features.lookDown
import best.spaghetcodes.kira.bot.pause
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.player.Projectile
import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Items
import net.minecraft.item.ItemAppleGold
import net.minecraft.item.ItemFishingRod
import net.minecraft.item.ItemFood
import net.minecraft.item.ItemMonsterPlacer
import net.minecraft.item.ItemPotion
import net.minecraft.item.ItemStack
import net.minecraft.item.ItemSword
import net.minecraft.potion.Potion

/**
 * Blitz : le contenu de la barre dépend du kit choisi.
 *
 * Se bat comme en Classic, avec la meilleure arme du kit, et se sert de ce qu'il trouve : potions reconnues à leur effet,
 * pommes en or, œufs qui font apparaître des monstres.
 */
class Blitz(match: Match, values: ParamValues) : RodBowFighter(match, values) {

    private val params = BlitzParams(values)
    private val healing = SplashHealing(*HEALING, isHasty = true)
    private val boosting = SplashHealing(*BOOSTS, isHasty = true)

    // Tout le monde reçoit des planches : certains s'enferment derrière pour reprendre de la vie
    private val detour = Detour()
    private val breach = Breach()
    private val beasts = Beasts()
    private val evasion = Evasion()
    private val setup = HotbarSetup(NEEDED)

    /** Boire, manger, jeter ou poser : une seule chose à la fois, et sans frapper pendant ce temps. */
    private val action = Script()
    private var retryAt = 0L
    private var throwAgainAt = 0L
    private var flaskLandsAt = 0L
    private var poisonedAt = 0L
    private var eggFailures = 0

    // Les potions de force de l'adversaire
    private var furies = 0
    private var wasFurious = false
    private var waryFury = -1
    private var warySince = 0L

    override fun onStart() {
        super.onStart()
        startFight()
        Movement.startSprinting()
    }

    override fun onEnd(won: Boolean?) = setup.close()

    override fun onSearch(player: EntityPlayer) = updateJump(player, Float.MAX_VALUE)

    private val isUsingItems: Boolean
        get() = action.isRunning || setup.isActive || healing.isActive || boosting.isActive

    override fun gestures() = super.gestures() + ongoing(
        "soin" to healing.isActive, "renfort" to boosting.isActive, "objet" to action.isRunning,
        "détour" to detour.isRunning, "saut-de-lave" to detour.isLeaping, "casse-un-bloc" to breach.isActive, "fuite" to evasion.isRunning, "range-la-barre" to setup.isActive
    )

    override val areHandsFree: Boolean
        get() = super.areHandsFree && !isUsingItems && !breach.isActive

    override fun onTick(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        if (isUsingItems) return
        if (evade(player, opponent, distance)) return
        if (!isBusy() && !parry.isActive) {
            if (useItems(player, opponent, distance)) return
            if (!detour.isRunning && breach.tick(player, opponent)) return
        }
        super.onTick(player, opponent, distance)
    }

    // --- Mieux vaut s'éloigner

    /** Vrai si le bot court se mettre à l'abri : d'un adversaire dopé, le temps que sa potion passe, ou de ses monstres. */
    private fun evade(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        val swirls = PotionSwirls.of(opponent)
        val isFurious = PotionSwirls.STRENGTH in swirls && !player.isPotionActive(Potion.damageBoost)
        // Le poison travaille tout seul : se battre pendant ce temps ne ferait que donner des coups à prendre. Le wither, lui,
        // passe trop vite, et le kit qui l'a frappe fort
        val isSuffering = PotionSwirls.POISON in swirls && now() - poisonedAt <= POISON_MS && (evasion.isRunning || distance >= CONTACT) ||
            now() < flaskLandsAt
        if (isFurious && !wasFurious) furies++
        wasFurious = isFurious
        // Rien ne s'est passé : la potion est tombée à côté, le bot peut en jeter une autre
        if (flaskLandsAt != 0L && now() >= flaskLandsAt) {
            flaskLandsAt = 0L
            if (PotionSwirls.POISON !in swirls && PotionSwirls.WITHER !in swirls) throwAgainAt = 0L
        }
        val wantsToRun = evasion.isWanted(player, distance, isFurious || isSuffering, isWary(player, opponent, distance), beasts.hostile(player))
        if (!wantsToRun) {
            evasion.stop()
            return false
        }
        if (!evasion.isRunning) {
            detour.stop()
            breach.stop()
            standDown()
            if (bow.isDrawing) bow.cancel()
        }
        evasion.run(player, opponent)
        return true
    }

    /**
     * Vrai face à un Démoniste qui a encore de quoi se doper : s'approcher lui offrirait deux coups terribles. Le bot
     * l'attend donc à distance, mais pas indéfiniment.
     */
    private fun isWary(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        if (furies >= WARLOCK_POTIONS || distance > WARY_DISTANCE || !BlitzKit.WARLOCK.isWornBy(KitPicker.armorOf(opponent))) return false
        if (player.isPotionActive(Potion.damageBoost)) return false
        val now = now()
        if (waryFury != furies || wasFurious) {
            waryFury = furies
            warySince = now
        }
        return now - warySince < WARY_MS
    }

    // --- Objets du kit

    /** Vrai si un geste commence. */
    private fun useItems(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        val health = player.health + player.absorptionAmount
        val isHurt = health <= params.healHealth && !player.isPotionActive(Potion.regeneration)
        // Ces potions rendent quatre points et se jettent en une seconde : autant s'en servir avant d'être en danger
        val isScratched = health <= player.maxHealth - FLASK_HEALTH && !player.isPotionActive(Potion.regeneration)
        val isCalm = distance >= DRINK_DISTANCE
        when {
            isScratched && healing.has() && !healing.isHealing && canThrow(distance) -> begin { healing.start(player, opponent, 1) }
            isHurt && isCalm && now() >= retryAt && Potions.find(*HEALING, splash = false) >= 0 -> begin { drink(HEALING) }
            isHurt && now() >= retryAt && Inventory.has("appleGold") && isMealTime(opponent, distance) -> begin { eat(opponent, distance) }
            wantsBoost(player, distance) && boosting.has() && !boosting.isHealing -> begin { boosting.start(player, opponent, 1) }
            distance >= DRINK_BOOST_DISTANCE && now() >= retryAt && missingBoost(player) != null -> begin { drink(arrayOf(missingBoost(player)!!)) }
            now() >= throwAgainAt && isInThrowRange(player, opponent, distance) && Potions.find(*HARMFUL, splash = true) >= 0 -> begin { throwAtHim() }
            distance >= SETUP_DISTANCE && setup.isIncomplete() -> begin { setup.start { distanceToOpponent() < SETUP_CLOSE_DISTANCE } }
            distance in eggDistance && eggFailures < MAX_EGG_FAILURES && eggSlot() >= 0 -> begin { hatch() }
            now() >= retryAt && isSteakTime(player, distance) -> begin { eatSteak() }
            distance in BALL_DISTANCE && ballSlot() >= 0 && canShoot(player, opponent) -> begin { throwBalls() }
            else -> return false
        }
        return true
    }

    private inline fun begin(gesture: () -> Unit) {
        detour.stop()
        // Avant le geste : il reprend l'épée
        breach.stop()
        standDown()
        gesture()
    }

    /** Hors de portée seulement : au contact, se tourner pour jeter une potion coûte plus de vie qu'elle n'en rend. */
    private fun canThrow(distance: Float): Boolean = distance >= SAFE_DISTANCE

    /** Ces effets durent quelques secondes : ils ne servent qu'au contact, ou presque. */
    private fun wantsBoost(player: EntityPlayer, distance: Float): Boolean =
        distance in BOOST_DISTANCE && BOOSTS.any { !player.isPotionActive(it) && Potions.find(it, splash = true) >= 0 }

    private fun missingBoost(player: EntityPlayer): Potion? =
        BOOSTS.firstOrNull { !player.isPotionActive(it) && Potions.find(it, splash = false) >= 0 }

    private fun drink(effects: Array<Potion>) = action.run {
        val isDrunk = consume { Inventory.selectSlot(Potions.find(*effects, splash = false)) }
        retryAt = now() + if (isDrunk) EFFECT_DELAY_MS else RETRY_MS
    }

    /** Une pomme prend 1,6 s : il faut que l'adversaire soit loin, repoussé, ou qu'on puisse l'arrêter à la canne. */
    private fun isMealTime(opponent: EntityPlayer, distance: Float): Boolean =
        distance >= MEAL_DISTANCE || opponent.hurtTime >= JUST_HIT || isRodReady && distance in ROD_DISTANCE

    private fun eat(opponent: EntityPlayer, distance: Float) = action.run {
        if (isRodReady && distance in ROD_DISTANCE) {
            castRod(opponent, distance)
            waitUntil(ROD_TIMEOUT_MS) { !isBusy() }
        }
        Movement.stopForward()
        Movement.startBackward()
        val isEaten = consume { Inventory.select("appleGold") }
        retryAt = now() + if (isEaten) EFFECT_DELAY_MS else RETRY_MS
        Movement.stopBackward()
        Movement.startForward()
    }

    /** Vrai si la potion doit rencontrer l'adversaire avant de tomber, et assez loin pour épargner le bot. */
    private fun isInThrowRange(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        val velocity = opponent.getVelocity()
        val closing = ((player.posX - opponent.posX) * velocity.xCoord + (player.posZ - opponent.posZ) * velocity.zCoord) / distance.coerceAtLeast(0.1f)
        val pace = closing.coerceIn(0.0, FASTEST)
        val impact = FLASK_PACE * (distance - pace * FLASK_DELAY) / (FLASK_PACE + pace)
        return impact in FLASK_RADIUS..FLASK_REACH
    }

    /** Jette la potion sur le chemin de l'adversaire, sans avancer : de trop près, le bot la prendrait aussi. */
    private fun throwAtHim() = action.run {
        throwAgainAt = now() + harmfulMs()
        Mouse.stopClicking()
        Mouse.releaseRight()
        Movement.stopForward()
        Aim.projectile = null
        Movement.startBackward()
        Aim.heldPitch = THROW_PITCH
        val select = { Inventory.selectSlot(Potions.find(*HARMFUL, splash = true)) }
        val isPoison = Potions.find(Potion.poison, splash = true) >= 0
        val drains = isPoison || Potions.find(Potion.wither, splash = true) >= 0
        select()
        pause(60..100)
        select()
        val before = harmful()
        Mouse.rightClick(EGG_CLICK_MS)
        // Un poison ou un wither travaille seul : le bot s'en va sans attendre de voir s'il a pris
        if (waitUntil(EGG_CLICK_MS) { harmful() < before } && drains) {
            flaskLandsAt = now() + FLASK_ANSWER_MS
            if (isPoison) poisonedAt = now()
        }
        Mouse.releaseRight()
        Aim.heldPitch = null
        Inventory.select("sword")
        if (!drains) yield(STEP_BACK_MS)
        Movement.stopBackward()
        Movement.startForward()
    }

    /** Une potion jetée par-dessus une autre du même effet serait perdue : autant attendre qu'il passe. */
    private fun harmfulMs(): Long {
        val stack = mc.thePlayer?.inventory?.getStackInSlot(Potions.find(*HARMFUL, splash = true).coerceAtLeast(0))
        val ticks = (stack?.item as? ItemPotion)?.getEffects(stack).orEmpty().maxOfOrNull { it.duration } ?: 0
        return ticks * 50L * USUAL_SHARE_PERCENT / 100
    }

    private fun harmful(): Int = Potions.count(Inventory.HOTBAR, *HARMFUL)

    /** Case d'un œuf dont le monstre se bat. Les vaches, poules, chevaux et autres ne feraient que perdre du temps. */
    private fun eggSlot(): Int = Inventory.find { it.item is ItemMonsterPlacer && (it.metadata !in PEACEFUL || match.kit == BlitzKit.JOCKEY) }

    /**
     * Pose tous ses monstres devant lui dès le départ : ils s'en prennent à l'adversaire. Bouton tenu, le jeu en pose cinq
     * par seconde.
     */
    private fun hatch() = action.run {
        Mouse.stopClicking()
        Mouse.releaseRight()
        if (!Inventory.selectSlot(eggSlot())) return@run
        lookDown(EGG_PITCH)
        pause(110..160)
        Inventory.selectSlot(eggSlot())
        val before = Inventory.count(EGG)
        beasts.onHatch()
        Mouse.rightClick(HATCH_MS)
        waitUntil(HATCH_MS) { eggSlot() < 0 || Inventory.count(EGG) < before && distanceToOpponent() < EGG_DISTANCE.start }
        if (Inventory.count(EGG) >= before) eggFailures++
        Mouse.releaseRight()
        Aim.heldPitch = null
        Inventory.select("sword")
    }

    /** Un kit à arc tire d'abord : ses propres monstres gêneraient ses flèches. */
    private val eggDistance: ClosedFloatingPointRange<Float>
        get() = if (Inventory.count("arrow") > 0) LATE_EGG_DISTANCE else EGG_DISTANCE

    private fun ballSlot(): Int = Inventory.find { it.item === Items.snowball || it.item === Items.egg }

    /** Une boule de neige ou un œuf ne blesse pas, mais repousse comme la canne, cinq fois par seconde. */
    private fun throwBalls() = action.run {
        Mouse.stopClicking()
        Mouse.releaseRight()
        if (!Inventory.selectSlot(ballSlot())) return@run
        Aim.projectile = Projectile.SNOWBALL
        waitUntil(AIM_MS) { Aim.isSettled }
        Inventory.selectSlot(ballSlot())
        Mouse.rightClick(BALLS_MS)
        waitUntil(BALLS_MS) { ballSlot() < 0 || distanceToOpponent() !in BALL_DISTANCE }
        Mouse.releaseRight()
        Aim.projectile = null
        Inventory.select("sword")
    }

    private fun foodSlot(): Int = Inventory.find { isFood(it) }

    /** À moins de 18 points de faim, la vie ne remonte plus. À 6, le bot ne peut plus courir : il mange dès qu'il peut. */
    private fun isSteakTime(player: EntityPlayer, distance: Float): Boolean {
        val food = player.foodStats.foodLevel
        return (food <= CANNOT_RUN && distance >= MEAL_DISTANCE || food < HEALING_FOOD && player.health < player.maxHealth && distance >= STEAK_DISTANCE) && foodSlot() >= 0
    }

    private fun eatSteak() = action.run {
        Movement.stopForward()
        Movement.startBackward()
        val isEaten = consume { Inventory.selectSlot(foodSlot()) }
        retryAt = now() + if (isEaten) EFFECT_DELAY_MS else RETRY_MS
        Movement.stopBackward()
        Movement.startForward()
    }

    // --- Les planches de l'adversaire

    /** Une flèche dans ses planches est perdue. */
    override fun canShoot(player: EntityPlayer, opponent: EntityPlayer): Boolean = player.canEntityBeSeen(opponent)

    override fun canThrow(player: EntityPlayer, opponent: EntityPlayer): Boolean = player.canEntityBeSeen(opponent)

    /** Contourne son mur. Le bot le casse seulement s'il n'y a pas d'autre chemin : taper dessus à l'épée ne sert à rien. */
    override fun avoidHazards(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean =
        !isBusy() && !parry.isActive && !Mouse.isRightDown && detour.tick(player, opponent, distance)

    override val freeShotDistance: ClosedFloatingPointRange<Float>
        get() = when {
            Inventory.count("arrow") <= SPARE_ARROWS -> FREE_SHOT_DISTANCE
            opponentWatch.isStill -> STILL_SHOT_DISTANCE
            else -> EARLY_SHOT_DISTANCE
        }

    // --- Déplacements

    override fun updateJump(player: EntityPlayer, distance: Float) {
        if (distance > JUMP_DISTANCE && !bow.isDrawing) Movement.startJumping() else Movement.stopJumping()
    }

    override fun jumpToClose(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {}

    private companion object {
        /** Un aliment enchanté, comme un poisson, sert d'arme dans certains kits : le manger la ferait perdre. */
        fun isFood(stack: ItemStack): Boolean =
            stack.item is ItemFood && stack.item !is ItemAppleGold && stack.item !== Items.rotten_flesh && !stack.isItemEnchanted

        val HEALING = arrayOf(Potion.heal, Potion.regeneration)
        val BOOSTS = arrayOf(Potion.absorption, Potion.damageBoost, Potion.resistance, Potion.moveSpeed)
        val HARMFUL = arrayOf(Potion.poison, Potion.wither, Potion.harm, Potion.weakness, Potion.moveSlowdown)

        const val JUMP_DISTANCE = 9f
        const val CONTACT = 3.4f
        const val FASTEST = 0.35

        /** Potions de force d'un Démoniste, et temps laissé pour qu'il boive chacune avant d'aller quand même au combat. */
        const val WARLOCK_POTIONS = 3
        const val WARY_MS = 8000L
        const val WARY_DISTANCE = 16f

        /** Au-delà, les flèches ne se comptent plus : le bot tire dès qu'il a le temps de bander son arc. */
        const val SPARE_ARROWS = 5

        /** Celui qui pose ses planches ou mange n'avance pas. */
        val STILL_SHOT_DISTANCE = 9f..33f

        /** Distance où l'adversaire ne touchera pas avant que la potion éclate, et ticks rouges restants d'un coup tout juste reçu. */
        const val SAFE_DISTANCE = 4.3f
        const val JUST_HIT = 8

        /** Ce que rend une potion de soin I. */
        const val FLASK_HEALTH = 4f
        const val DRINK_DISTANCE = 8f

        /** Plus près, la potion éclaterait aussi sur l'adversaire ; plus loin, elle serait finie avant le contact. */
        val BOOST_DISTANCE = 8.5f..16f

        /** Boire prend 1,6 s : l'adversaire, qui avance pendant ce temps, ne doit pas arriver avant la fin. */
        const val DRINK_BOOST_DISTANCE = 14f
        const val MEAL_DISTANCE = 7f
        val ROD_DISTANCE = 3.5f..7f
        const val ROD_TIMEOUT_MS = 500

        const val THROW_PITCH = 0f

        /** Une potion parcourt [FLASK_PACE] bloc par tick et touche le sol au bout de [FLASK_REACH] blocs. Elle agit à quatre blocs. */
        const val FLASK_PACE = 0.47
        const val FLASK_REACH = 5.6
        const val FLASK_RADIUS = 4.3

        /** Ticks entre la décision et le départ de la potion, connexion comprise. */
        const val FLASK_DELAY = 8

        /** Le temps que la potion éclate et que le jeu montre son effet. */
        const val FLASK_ANSWER_MS = 900L
        const val POISON_MS = 6000L
        const val STEP_BACK_MS = 400L

        /** Un effet jeté dure rarement tout son temps : il dépend d'où la potion éclate. */
        const val USUAL_SHARE_PERCENT = 70

        /** Le nom interne des œufs qui font apparaître un monstre. */
        const val EGG = "monsterPlacer"

        /** Pendant l'approche : au contact, chaque œuf posé coûterait des coups. */
        val EGG_DISTANCE = 7f..60f
        val LATE_EGG_DISTANCE = 7f..18f
        const val HATCH_MS = 2000

        /** De plus près, l'épée ; de plus loin, trop de boules manqueraient. */
        val BALL_DISTANCE = 4.2f..13f
        const val AIM_MS = 250
        const val BALLS_MS = 1500

        const val CANNOT_RUN = 6
        const val HEALING_FOOD = 18
        const val STEAK_DISTANCE = 14f

        /** Le Train de la Hype a sa canne dans son inventaire, pas dans sa barre. */
        val NEEDED = listOf<(ItemStack) -> Boolean>(
            { it.item is ItemSword }, { it.item is ItemFishingRod }, { "hatchet" in it.unlocalizedName }, { isFood(it) }
        )
        const val SETUP_DISTANCE = 13f
        const val SETUP_CLOSE_DISTANCE = 8f

        /** Cochon, vache, poule, vache champignon, ocelot, cheval ou âne, lapin. */
        val PEACEFUL = setOf(90, 92, 93, 96, 98, 100, 101)
        val EGG_PITCH = 42..50
        const val EGG_CLICK_MS = 250

        /** Le serveur peut refuser les monstres : inutile d'insister. */
        const val MAX_EGG_FAILURES = 3
        const val RETRY_MS = 1500L
    }
}
