package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.BlitzKit
import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.features.Breach
import best.spaghetcodes.kira.bot.features.Detour
import best.spaghetcodes.kira.bot.features.EFFECT_DELAY_MS
import best.spaghetcodes.kira.bot.features.Potions
import best.spaghetcodes.kira.bot.features.SplashHealing
import best.spaghetcodes.kira.bot.features.consume
import best.spaghetcodes.kira.bot.features.lookDown
import best.spaghetcodes.kira.bot.pause
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.bot.waitUntil
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemMonsterPlacer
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

    /** Boire, manger, jeter ou poser : une seule chose à la fois, et sans frapper pendant ce temps. */
    private val action = Script()
    private var retryAt = 0L
    private var thrownAt = 0L
    private var eggFailures = 0

    override fun onStart() {
        super.onStart()
        startFight()
        Movement.startSprinting()
    }

    override fun onSearch(player: EntityPlayer) = updateJump(player, Float.MAX_VALUE)

    private val isUsingItems: Boolean
        get() = action.isRunning || healing.isActive || boosting.isActive

    override fun gestures() = super.gestures() + ongoing(
        "soin" to healing.isActive, "renfort" to boosting.isActive, "objet" to action.isRunning,
        "détour" to detour.isRunning, "saut-de-lave" to detour.isLeaping, "casse-un-bloc" to breach.isActive
    )

    override val areHandsFree: Boolean
        get() = super.areHandsFree && !isUsingItems && !breach.isActive

    override fun onTick(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        if (isUsingItems) return
        if (!isBusy() && !parry.isActive) {
            if (useItems(player, opponent, distance)) return
            if (!detour.isRunning && breach.tick(player, opponent)) return
        }
        super.onTick(player, opponent, distance)
    }

    // --- Objets du kit

    /** Vrai si un geste commence. */
    private fun useItems(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        val health = player.health + player.absorptionAmount
        val isHurt = health <= params.healHealth && !player.isPotionActive(Potion.regeneration)
        val isCalm = distance >= DRINK_DISTANCE
        when {
            isHurt && healing.has() && !healing.isHealing && canThrow(player, distance) -> begin { healing.start(player, opponent, 1) }
            isHurt && isCalm && now() >= retryAt && Potions.find(*HEALING, splash = false) >= 0 -> begin { drink(HEALING) }
            isHurt && now() >= retryAt && Inventory.has("appleGold") && isMealTime(opponent, distance) -> begin { eat(opponent, distance) }
            wantsBoost(player, distance) && boosting.has() && !boosting.isHealing -> begin { boosting.start(player, opponent, 1) }
            distance >= DRINK_BOOST_DISTANCE && now() >= retryAt && missingBoost(player) != null -> begin { drink(arrayOf(missingBoost(player)!!)) }
            distance in THROW_DISTANCE && now() - thrownAt >= THROW_PAUSE_MS && Potions.find(*HARMFUL, splash = true) >= 0 -> begin { throwAtHim() }
            distance in EGG_DISTANCE && eggFailures < MAX_EGG_FAILURES && eggSlot() >= 0 -> begin { hatch() }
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

    /** Hors de portée, ou juste après un coup : l'adversaire ne peut plus blesser avant une demi-seconde. */
    private fun canThrow(player: EntityPlayer, distance: Float): Boolean =
        distance >= SAFE_DISTANCE || player.hurtTime >= JUST_HURT || player.health <= params.dangerHealth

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

    /** Jette la potion sur le chemin de l'adversaire, sans avancer : de trop près, le bot la prendrait aussi. */
    private fun throwAtHim() = action.run {
        thrownAt = now()
        Mouse.stopClicking()
        Mouse.releaseRight()
        Movement.stopForward()
        Aim.projectile = null
        Aim.heldPitch = THROW_PITCH
        val select = { Inventory.selectSlot(Potions.find(*HARMFUL, splash = true)) }
        select()
        pause(60..100)
        select()
        val before = harmful()
        Mouse.rightClick(EGG_CLICK_MS)
        waitUntil(EGG_CLICK_MS) { harmful() < before }
        Mouse.releaseRight()
        Aim.heldPitch = null
        Inventory.select("sword")
        yield(STEP_BACK_MS)
        Movement.startForward()
    }

    private fun harmful(): Int = Potions.count(Inventory.HOTBAR, *HARMFUL)

    /** Case d'un œuf dont le monstre se bat. Les vaches, poules, chevaux et autres ne feraient que perdre du temps. */
    private fun eggSlot(): Int = Inventory.find { it.item is ItemMonsterPlacer && (it.metadata !in PEACEFUL || match.kit == BlitzKit.JOCKEY) }

    /** Pose le monstre entre les deux joueurs : il s'en prend à l'adversaire. */
    private fun hatch() = action.run {
        Mouse.stopClicking()
        Mouse.releaseRight()
        if (!Inventory.selectSlot(eggSlot())) return@run
        lookDown(EGG_PITCH)
        pause(110..160)
        Inventory.selectSlot(eggSlot())
        val before = Inventory.count(EGG)
        Mouse.rightClick(EGG_CLICK_MS)
        if (!waitUntil(EGG_CLICK_MS) { Inventory.count(EGG) < before }) eggFailures++
        Mouse.releaseRight()
        Aim.heldPitch = null
        Inventory.select("sword")
    }

    // --- Les planches de l'adversaire

    /** Une flèche dans ses planches est perdue. */
    override fun canShoot(player: EntityPlayer, opponent: EntityPlayer): Boolean = player.canEntityBeSeen(opponent)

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
        val HEALING = arrayOf(Potion.heal, Potion.regeneration, Potion.absorption)
        val BOOSTS = arrayOf(Potion.damageBoost, Potion.resistance, Potion.moveSpeed)
        val HARMFUL = arrayOf(Potion.poison, Potion.wither, Potion.harm, Potion.weakness, Potion.moveSlowdown)

        const val JUMP_DISTANCE = 9f

        /** Au-delà, les flèches ne se comptent plus : le bot tire dès qu'il a le temps de bander son arc. */
        const val SPARE_ARROWS = 5

        /** Celui qui pose ses planches ou mange n'avance pas. */
        val STILL_SHOT_DISTANCE = 9f..33f

        /** Distance où l'adversaire ne touchera pas avant que la potion éclate, et ticks rouges restants d'un coup tout juste reçu. */
        const val SAFE_DISTANCE = 5.5f
        const val JUST_HURT = 8
        const val JUST_HIT = 8
        const val DRINK_DISTANCE = 8f

        /** Plus près, la potion éclaterait aussi sur l'adversaire ; plus loin, elle serait finie avant le contact. */
        val BOOST_DISTANCE = 8.5f..16f

        /** Boire prend 1,6 s : l'adversaire, qui avance pendant ce temps, ne doit pas arriver avant la fin. */
        const val DRINK_BOOST_DISTANCE = 14f
        const val MEAL_DISTANCE = 7f
        val ROD_DISTANCE = 3.5f..7f
        const val ROD_TIMEOUT_MS = 500

        val THROW_DISTANCE = 6.5f..10f
        const val THROW_PITCH = 0f
        const val STEP_BACK_MS = 150L
        const val THROW_PAUSE_MS = 5000L

        /** Le nom interne des œufs qui font apparaître un monstre. */
        const val EGG = "monsterPlacer"

        /** Pendant l'approche : au contact, chaque œuf posé coûterait des coups. */
        val EGG_DISTANCE = 8f..16f

        /** Cochon, vache, poule, vache champignon, ocelot, cheval ou âne, lapin. */
        val PEACEFUL = setOf(90, 92, 93, 96, 98, 100, 101)
        val EGG_PITCH = 42..50
        const val EGG_CLICK_MS = 250

        /** Le serveur peut refuser les monstres : inutile d'insister. */
        const val MAX_EGG_FAILURES = 3
        const val RETRY_MS = 1500L
    }
}
