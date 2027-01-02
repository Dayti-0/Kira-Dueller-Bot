package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.features.BowTrust
import best.spaghetcodes.kira.bot.features.Breach
import best.spaghetcodes.kira.bot.features.Buckets
import best.spaghetcodes.kira.bot.features.Chase
import best.spaghetcodes.kira.bot.features.Corner
import best.spaghetcodes.kira.bot.features.Cover
import best.spaghetcodes.kira.bot.features.Detour
import best.spaghetcodes.kira.bot.features.EFFECT_DELAY_MS
import best.spaghetcodes.kira.bot.features.GoldenHeads
import best.spaghetcodes.kira.bot.features.HoleClimb
import best.spaghetcodes.kira.bot.features.HotbarSetup
import best.spaghetcodes.kira.bot.features.LegStrike
import best.spaghetcodes.kira.bot.features.LowGround
import best.spaghetcodes.kira.bot.features.OpponentSources
import best.spaghetcodes.kira.bot.features.SideShot
import best.spaghetcodes.kira.bot.features.Standoff
import best.spaghetcodes.kira.bot.features.WaterBridge
import best.spaghetcodes.kira.bot.features.consume
import best.spaghetcodes.kira.bot.player.FireAvoidance
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.ItemAppleGold
import net.minecraft.item.ItemBow
import net.minecraft.item.ItemFishingRod
import net.minecraft.item.ItemSword
import net.minecraft.potion.Potion

/**
 * UHC : épée, canne, arc, trois têtes en or, six pommes en or, lave et eau. La vie ne remonte pas toute seule.
 *
 * Se bat comme en Classic. Le duel se gagne surtout en mangeant bien : une pomme dès le départ, une tête d'un clic en
 * plein combat, et une pomme après un coup de canne. Le bot verse sa lave sous l'adversaire qui mange, éteint avec
 * son eau le feu qu'il a sur lui, et reprend ses seaux.
 */
class UHC(match: Match, values: ParamValues) : RodBowFighter(match, values, Chase(DODGE_ROD_AFTER_MS), SideShot.ARCHER_DISTANCE) {

    private val params = UhcParams(values)
    private val buckets = Buckets()
    private val sources = OpponentSources()
    private val breach = Breach(canBreak = { it === Blocks.planks })
    private val legs = LegStrike()
    private val detour = Detour()
    private val bridge = WaterBridge()
    private val hole = HoleClimb()
    private val standoff = Standoff(bow, rod, opponentWatch)
    private val cover = Cover(opponentWatch)
    private val lowGround = LowGround()
    private val trust = BowTrust()
    private val setup = HotbarSetup(NEEDED)
    private val meal = Script()
    private var hasEatenFirst = false
    private var retryAt = 0L
    private var coverAt = 0L

    /** Rien ne rend la vie en attendant : se tenir à l'écart ne sert à rien. */
    override val canWaitForHealth: Boolean
        get() = false

    /** Les flèches sont comptées : aucune ne part dans un mur, ni quand il faut d'abord sortir de la lave. */
    override fun canShoot(player: EntityPlayer, opponent: EntityPlayer): Boolean =
        player.canEntityBeSeen(opponent) && !FireAvoidance.isInLava(player) && !detour.isLeaping && (!isPerched || standoff.isInView(player, opponent))

    /** L'hameçon s'arrête sur ses planches : pendant ce temps, mieux vaut les casser. Arrêté dans un coin, mieux vaut garder les mains libres pour l'y enfermer. */
    override fun canThrow(player: EntityPlayer, opponent: EntityPlayer): Boolean =
        player.canEntityBeSeen(opponent) && !canTrap(player, opponent)

    /** Deux flèches ratées de suite : il les esquive, et bander l'arc le laisse prendre de l'écart. */
    override val isBowWorthIt: Boolean
        get() = trust.isWorthIt

    override fun onArrowShot() = trust.arrowShot()

    /** Il ne peut pas suivre son chemin et viser en même temps. */
    override fun onBowDrawn() = detour.stop()

    /**
     * Se cacher ou zigzaguer le laisse tirer sans rien risquer. Le bot bande son arc en même temps que lui : plus tard,
     * il serait touché avant d'avoir tiré, et mieux vaut esquiver.
     */
    override fun answersArcher(distance: Float): Boolean =
        distance in ANSWER_DISTANCE && opponentWatch.usedBowWithin(ARCHER_MS) && opponentWatch.drawnMs <= ANSWER_WITHIN_MS && !cover.isHiding

    override fun shootsCamper(distance: Float): Boolean = distance in CAMPER_DISTANCE && chase.isHeldOff

    override fun onStart() {
        super.onStart()
        startFight()
        Movement.startSprinting()
    }

    override fun onEnd(won: Boolean?) = setup.close()

    override fun onSearch(player: EntityPlayer) = updateJump(player, Float.MAX_VALUE)

    private val isUsingItems: Boolean
        get() = buckets.isActive || meal.isRunning || setup.isActive || cover.isBuilding || hole.isRunning

    override fun gestures() = super.gestures() + ongoing(
        "seau" to buckets.isActive, "attend-qu'il-descende" to (isPerched && !standoff.isBesieging), "assiège-sa-tour" to standoff.isBesieging, "casse-un-bloc" to breach.isActive, "frappe-les-jambes" to legs.isActive,
        "couvre-sa-source" to buckets.isCovering, "détour" to detour.isRunning, "planches-sur-l'eau" to bridge.isRunning,
        "saut-de-lave" to detour.isLeaping, "pose-un-mur" to cover.isBuilding, "derrière-son-mur" to cover.isHiding,
        "sort-du-trou" to hole.isRunning, "range-la-barre" to setup.isActive, "mange" to meal.isRunning
    )

    override val areHandsFree: Boolean
        get() = super.areHandsFree && !isUsingItems && !breach.isActive && !bridge.isRunning

    override fun onTick(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        trust.update(opponent.hurtTime)
        watchPerch(player, opponent)
        sources.update(opponent, buckets::isMine)
        if (isUsingItems) return
        val isFree = !isBusy() && !parry.isActive
        if (isFree && useItems(player, opponent, distance)) return
        if (isFree && hole.tick(player, opponent, distance, ::makeWay)) return
        if ((bridge.isRunning || isFree) && crossWater(player, opponent, distance)) return
        if (isFree && !isPerched) {
            if (strikeLegs(player, opponent)) return
            // Pris dans l'obsidienne, il ne peut plus sortir : casser ses planches le libérerait
            if (!Corner.isTrapped(opponent) && !cover.isHiding && !detour.isRunning && breach.tick(player, opponent)) return
        }
        super.onTick(player, opponent, distance)
    }

    /**
     * L'eau versée en plein milieu : la couvrir d'une planche. Sous ses flèches, il vaut mieux l'esquiver. Déjà en train
     * d'en faire le tour, le bot continue : le détour l'amène devant la source, et il s'y arrêterait pour rien.
     */
    private fun crossWater(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        // Entre les sources de celui qui campe derrière, il n'y a pas de tour à faire
        val isCamper = chase.isHeldOff
        val canStart = !cover.isHiding && !opponentWatch.isDrawingBow && !detour.isLeaping && (!detour.isRunning || isCamper)
        if (!bridge.tick(player, opponent, distance, canStart, isCamper)) return false
        breach.stop()
        detour.stop()
        return true
    }

    private fun strikeLegs(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        if (!legs.tick(player, opponent)) return false
        breach.stop()
        detour.stop()
        // Serré dans son abri, il ne peut pas s'écarter de la lave
        val floor = if (canUseLava(opponent)) legs.floorBehind(player, opponent) else null
        if (floor != null) begin { buckets.pourLava(player, floor) } else Mouse.startClicking()
        return true
    }

    /** L'urgence d'abord : le feu, la vie, puis seulement la lave en attaque. Vrai si le bot s'y met. */
    private fun useItems(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        val health = player.health + player.absorptionAmount
        val canEat = now() >= retryAt && canHeal(player, health)
        when {
            player.isBurning && buckets.hasWater -> begin { buckets.extinguish(player) }
            distance >= LAVA_TAKE_DISTANCE && FireAvoidance.isInLava(player) && buckets.canTakeLava(player) -> begin { buckets.takeLava(player) }
            !buckets.hasWater && (player.isBurning || isTakeBackTime(opponent, distance)) && buckets.canTakeWater(player) ->
                begin { buckets.takeWater(player) }
            distance >= SETUP_DISTANCE && !opponentWatch.isDrawingBow && setup.isIncomplete() ->
                begin { setup.start { distanceToOpponent() < SETUP_CLOSE_DISTANCE } }
            canEat && health <= headHealth && GoldenHeads.find() >= 0 -> begin { eatHead() }
            canEat && !isOutside(player) && Inventory.has("apple") && isAppleTime(opponent, distance, health) -> begin { eatApple(opponent, distance) }
            buckets.canTakeBack(player) && isTakeBackTime(opponent, distance) -> begin { buckets.takeBack(player) }
            canCoverSource(player, opponent, distance) -> begin {
                coverAt = now() + RETRY_MS
                sourceToCover(player, opponent, distance)?.let { buckets.cover(player, opponent, it) }
            }
            isTrapWorthIt(player, opponent, distance) -> {
                // Une lave versée de plus loin le ferait seulement sortir
                if (distance !in TRAP_DISTANCE) return false
                begin { Corner.around(opponent)?.let { buckets.trap(player, opponent, it) } }
            }
            canPourLava(player, opponent, distance) -> begin { buckets.pourLava(player, opponent) }
            canUseLava(opponent) && distance in LAVA_DISTANCE && buckets.wallBehind(player, opponent) != null ->
                begin { buckets.pourLavaOnWall(player, opponent) }
            else -> return false
        }
        return true
    }

    /** Repoussé hors de la bordure, il perd deux points par seconde : y rentrer passe avant une pomme, une source ou le détour d'une flaque. */
    private fun isOutside(player: EntityPlayer): Boolean = WorldUtils.safeZone(0.0).inside(player.posX, player.posZ) < 0

    /** Un seau que le geste n'a pas pu reprendre tout de suite attend que l'adversaire soit loin, ou repoussé. */
    private fun isTakeBackTime(opponent: EntityPlayer, distance: Float): Boolean =
        distance >= TAKE_BACK_DISTANCE || opponent.hurtTime >= JUST_HIT

    /** Les yeux baissés vers la source, il ne voit rien venir : seulement quand l'adversaire ne peut pas frapper. */
    private fun canCoverSource(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean =
        now() >= coverAt && !isOutside(player) && isTakeBackTime(opponent, distance) && !detour.isLeaping && sourceToCover(player, opponent, distance) != null

    private fun sourceToCover(player: EntityPlayer, opponent: EntityPlayer, distance: Float) =
        sources.toCover(player, opponent, distance, keepsWater = !buckets.hasWater)

    private inline fun begin(gesture: () -> Unit) {
        makeWay()
        gesture()
    }

    private fun makeWay() {
        detour.stop()
        legs.stop()
        bridge.stop()
        // Avant le geste : il reprend l'épée
        breach.stop()
        standDown()
    }

    // --- Manger

    /**
     * Manger pendant qu'une régénération agit efface ce qu'il en reste, jusqu'à quatre cœurs : mieux vaut la laisser finir,
     * sauf à deux coups de mourir. Plus haut, ce seuil fait perdre plus de duels simulés.
     */
    private fun canHeal(player: EntityPlayer, health: Float): Boolean {
        val left = player.getActivePotionEffect(Potion.regeneration)?.duration ?: 0
        return left <= ENDING_TICKS || health <= LAST_HEALTH && player.absorptionAmount == 0f
    }

    /**
     * Les têtes passent toujours avant les pommes. Dans les duels enregistrés, une tête coûte 0,4 point de vie à manger, une
     * pomme 2. Quand l'apprentissage mettait le seuil des pommes plus haut, les têtes restaient en réserve jusqu'à la fin.
     */
    private val headHealth = maxOf(params.headHealth, params.appleHealth)

    /** Une tête se mange d'un clic : pas besoin de s'écarter. Si le clic s'est perdu, sa régénération manque, et le bot recommence. */
    private fun eatHead() = meal.run {
        consume { Inventory.selectSlot(GoldenHeads.find()) }
        retryAt = now() + RETRY_MS
    }

    /**
     * Une pomme prend 1,6 s : il faut que l'adversaire soit loin, repoussé, ou qu'on puisse l'arrêter. Quand il s'éloigne
     * pour se soigner, une vie déjà un peu entamée suffit : courir après lui sans manger fait perdre l'avance du bot.
     */
    private fun isAppleTime(opponent: EntityPlayer, distance: Float, health: Float): Boolean {
        if (!hasEatenFirst && distance >= OPENING_DISTANCE) return true
        if (health <= CALM_HEALTH && distance >= CALM_DISTANCE) return true
        return health <= params.appleHealth && (distance >= params.appleDistance || opponent.hurtTime >= JUST_HIT + 2)
    }

    private fun eatApple(opponent: EntityPlayer, distance: Float) = meal.run {
        if (isRodReady && distance in ROD_DISTANCE) {
            castRod(opponent, distance)
            waitUntil(ROD_TIMEOUT_MS) { !isBusy() }
        }
        Movement.stopForward()
        Movement.startBackward()
        val isEaten = consume { Inventory.select("apple") }
        if (isEaten) hasEatenFirst = true
        retryAt = now() + if (isEaten) EFFECT_DELAY_MS else RETRY_MS
        Movement.stopBackward()
        Movement.startForward()
    }

    // --- La lave en attaque

    /** Celui qui mange ne bouge presque plus : la lave ne peut pas le manquer, et l'oblige à s'occuper du feu. */
    private fun canPourLava(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean =
        canUseLava(opponent) && distance in LAVA_DISTANCE && opponent.isUsingItem && opponent.heldItem?.item is ItemAppleGold && buckets.canReach(player, opponent)

    /** L'adversaire est immobile dans un coin, et le bot a de quoi l'y enfermer. */
    private fun isTrapWorthIt(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean =
        distance <= LAVA_DISTANCE.endInclusive && canTrap(player, opponent)

    private fun canTrap(player: EntityPlayer, opponent: EntityPlayer): Boolean =
        canUseLava(opponent) && buckets.hasWater && Inventory.find { Cover.isPlank(it) && it.stackSize >= TRAP_PLANKS } >= 0 &&
            Corner.around(opponent) != null && opponent.posY - player.posY in -LEVEL..LEVEL

    private fun canUseLava(opponent: EntityPlayer): Boolean =
        buckets.hasLava && buckets.sinceLavaMs >= LAVA_PAUSE_MS && !opponent.isBurning

    // --- L'adversaire est monté sur ses blocs

    private var perchedSince = 0L

    /** Vrai s'il est là-haut depuis un moment : celui qu'un coup a projeté en l'air retombe tout de suite. */
    private val isPerched: Boolean
        get() = perchedSince != 0L && now() - perchedSince >= PERCH_MS

    private fun watchPerch(player: EntityPlayer, opponent: EntityPlayer) {
        val wasPerched = isPerched
        // Plus haut sur le terrain lui-même, il y a un chemin pour le rejoindre
        val isUp = opponent.posY - player.posY >= PERCH_HEIGHT && (!opponent.onGround || Cover.isUnder(opponent))
        if (!isUp) perchedSince = 0L else if (perchedSince == 0L) perchedSince = now()
        if (!isPerched) standoff.stop()
        else if (!wasPerched) {
            standDown()
            breach.stop()
            legs.stop()
            detour.stop()
        }
    }

    /** L'épée ne l'atteint pas : le bot lui tire dessus, le fait tomber à la canne, ou attend qu'il redescende. */
    override fun waitsForOpponent(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        if (!isPerched) return false
        standoff.tick(player, opponent, distance)
        return true
    }

    // --- La lave au sol

    override fun avoidHazards(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        val isWaterFine = bridge.isDrying || bridge.isAhead || isOutside(player)
        // S'arrêter de contourner le temps de l'hameçon le laisserait contre les planches
        if (rod.isBusy && !bow.isBusy && detour.watches(distance)) return detour.tick(player, opponent, distance, isWaterFine, chase.isHooked) { chase.sway(player, it, distance) }
        if (isBusy() || parry.isActive || Mouse.isRightDown) return false
        if (cover.tick(player, opponent, distance)) {
            detour.stop()
            return true
        }
        // Le chemin mènerait à ses pieds, là où l'épée ne l'atteint pas
        if (isPerched) return false
        if (!detour.tick(player, opponent, distance, isWaterFine, chase.isHooked) { chase.sway(player, it, distance) }) return false
        // L'adversaire attend à la sortie des planches, souvent canne en main : lancer la sienne dès qu'il dépasse
        if (detour.watches(distance)) tryRod(player, opponent, distance)
        return true
    }

    /** Un coup reçu, ou un pas de trop, et le bot serait dedans : il s'en écarte, sauf quand il suit déjà un chemin sûr. */
    override fun avoidFire(player: EntityPlayer, opponent: EntityPlayer?) {
        when {
            detour.isLeaping || buckets.isStandingStill -> return
            // Son chemin tourne avant la lave : regarder trop loin devant l'arrêterait
            detour.isRunning -> FireAvoidance.tick(player, opponent, ticks = BRAKING_TICKS)
            else -> FireAvoidance.tick(player, opponent, if (buckets.isActive) 0.0 else LAVA_MARGIN)
        }
    }

    // --- Déplacements

    override fun mayClimb(player: EntityPlayer, opponent: EntityPlayer, top: Double): Boolean =
        detour.isClimbing || lowGround.mayClimb(player, opponent, top, canDig = breach.isActive || breach.canDig(player, opponent))

    override fun updateJump(player: EntityPlayer, distance: Float) {
        if (distance > JUMP_DISTANCE) Movement.startJumping() else Movement.stopJumping()
    }

    override fun jumpToClose(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {}

    private companion object {
        /**
         * Un joueur à la canne la relance deux fois par seconde. Courir droit sur lui offre une cible facile, et chaque
         * hameçon qui touche lui laisse le coup suivant : autant zigzaguer dès le premier lancer.
         */
        private const val DODGE_ROD_AFTER_MS = 50L

        /** Ce qu'il faut avoir sous la main : le kit range le reste dans l'inventaire. */
        val NEEDED = listOf<(net.minecraft.item.ItemStack) -> Boolean>(
            { it.item is ItemSword },
            GoldenHeads::isHead,
            { it.item is ItemAppleGold && !GoldenHeads.isHead(it) },
            { it.item === Items.water_bucket },
            // Sans eau, un seau vide en reprendra : la sienne restée au sol, ou celle de l'adversaire
            { it.item === Items.bucket && Inventory.count("bucketWater") == 0 },
            { it.item === Items.lava_bucket },
            { it.item is ItemFishingRod },
            { it.item is ItemBow },
            { it.item === Items.diamond_axe },
            Cover::isPlank
        )

        /**
         * Le temps de prendre un objet dans l'inventaire, comme le deuxième seau d'eau si le premier est resté derrière.
         * Attendre d'être plus loin le laisserait sans eau presque tout le duel.
         */
        const val SETUP_DISTANCE = 6f
        const val SETUP_CLOSE_DISTANCE = 3.5f

        const val JUMP_DISTANCE = 9f

        /** Distances où répondre à un archer, temps depuis lequel il a sorti son arc, et retard permis sur son tir. */
        val ANSWER_DISTANCE = 9f..32f
        const val ARCHER_MS = 1000L
        const val ANSWER_WITHIN_MS = 300L

        /** À portée de sa canne, mais trop loin pour son épée. */
        val CAMPER_DISTANCE = 5f..12f

        /** Pris dans la lave, mieux vaut l'assécher que d'y patauger. De plus près, le coup reçu les yeux baissés coûterait plus cher. */
        const val LAVA_TAKE_DISTANCE = 6f

        /** Assez loin pour manger une pomme avant le premier contact. */
        const val OPENING_DISTANCE = 22f

        /** Vie et distance où manger tranquille. En simulation, 16 points ou 8 blocs font gagner moins de duels. */
        const val CALM_HEALTH = 18f
        const val CALM_DISTANCE = 7f

        /** Ticks rouges restants chez un adversaire tout juste touché : il recule et ne peut pas frapper. */
        const val JUST_HIT = 6

        const val MIN_ROD_DISTANCE = 3.5f
        val ROD_DISTANCE = MIN_ROD_DISTANCE..7f
        const val ROD_TIMEOUT_MS = 500

        val LAVA_DISTANCE = 2f..4.2f

        /** Assez près pour atteindre le fond du coin, assez loin pour poser les planches devant soi. */
        val TRAP_DISTANCE = 1.8f..3.8f
        const val TRAP_PLANKS = 3
        const val LEVEL = 0.6
        const val LAVA_PAUSE_MS = 3000L
        const val TAKE_BACK_DISTANCE = 5f

        /** Le temps de s'arrêter en pleine course. */
        const val BRAKING_TICKS = 5

        /** Place à garder avec la lave, en blocs. */
        const val LAVA_MARGIN = 1.5

        const val PERCH_HEIGHT = 2.4
        const val PERCH_MS = 600L

        /** Une régénération presque finie n'empêche pas de manger. */
        const val ENDING_TICKS = 10

        /** Deux coups d'épée, et il serait mort. */
        const val LAST_HEALTH = 4f
        const val RETRY_MS = 1000L
    }
}
