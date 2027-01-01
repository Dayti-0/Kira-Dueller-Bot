package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.Strategy
import best.spaghetcodes.kira.bot.features.DoubleJump
import best.spaghetcodes.kira.bot.features.IncomingArrow
import best.spaghetcodes.kira.bot.features.ServerDelay
import best.spaghetcodes.kira.bot.features.SpleefFloor
import best.spaghetcodes.kira.bot.features.SpleefLeap
import best.spaghetcodes.kira.bot.features.SpleefShot
import best.spaghetcodes.kira.bot.features.SpleefWalk
import best.spaghetcodes.kira.bot.features.isShotBy
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.ArrowFlight
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.player.Walk
import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.core.KiraLog
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.Extensions.yaw
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.projectile.EntityArrow
import net.minecraft.item.ItemBow
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Bow Spleef : le sol est en TNT, chaque flèche en enlève, et le premier qui tombe dans le vide a perdu.
 *
 * Kira tire au coin des blocs où l'adversaire va poser les pieds, le plus souvent possible, et court là où il reste du
 * sol. Il garde ses pouvoirs pour quand ils comptent : le triple tir (clic gauche) là où l'adversaire retombe, la
 * répulsion (s'accroupir) de tout près, et le double saut quand plus rien ne peut le rattraper.
 *
 * Les coups n'existent pas dans ce mode : il ne s'approche jamais pour frapper, et aucun de ses clics ne touche l'adversaire.
 */
class BowSpleef(match: Match, values: ParamValues) : Strategy(match) {

    private val walk = SpleefWalk(BowSpleefParams(values).spleefDistance.toDouble())
    private val doubleJump = DoubleJump()
    private val delay = ServerDelay()

    private var lastTick = -1

    /** Le regard tel que le serveur le connaît : celui du dernier tick, avant que le bot ne tourne encore. */
    private var sentYaw = 0f
    private var sentPitch = 0f

    /** La hauteur du dernier sol où il s'est posé. */
    private var level = 0.0

    private var drawn = 0
    private var mayDraw = false
    private var restUntil = 0
    private var whim = 0.0
    private var whimUntil = 0
    private var heading: Float? = null
    private var headingUntil = 0
    private var jumpedAt = -JUMP_PERIOD
    private var wasJumping = false

    private var triplesLeft = POWERS
    private var tripleAt = 0L
    private var repulsesLeft = POWERS
    private var repulseAt = 0L

    override fun onStart() {
        Aim.start()
        Movement.startSprinting()
        Inventory.select("bow")
    }

    override fun gestures() = ongoing("double-saut" to doubleJump.isActive)

    /** L'arc, la plume, le clic gauche et la touche pour s'accroupir servent tous : aucun autre geste ne doit s'y mêler. */
    override val areHandsFree: Boolean
        get() = false

    /** S'accroupir lance la répulsion. */
    override val maySneak: Boolean
        get() = false

    override fun onHitLanded() {}

    override fun onSprintLost() {}

    override fun onSearch(player: EntityPlayer) = act(player, null)

    override fun onTick(player: EntityPlayer, opponent: EntityPlayer, distance: Float) = act(player, opponent)

    private fun act(player: EntityPlayer, opponent: EntityPlayer?) {
        if (player.ticksExisted == lastTick) {
            // Début du tick : ce regard-là part au serveur
            sentYaw = player.rotationYaw
            sentPitch = player.rotationPitch
            return
        }
        lastTick = player.ticksExisted
        if (player.capabilities.isFlying && !doubleJump.isPending) return
        if (player.onGround) level = player.posY
        val floor = readFloor(player)
        delay.tick(floor)
        delay.doom(floor)
        Aim.isHurried = true
        Aim.isPitchHurried = true
        if (!doubleJump.isActive && !Inventory.isHolding("bow")) Inventory.select("bow")
        val way = move(player, opponent, floor)
        if (doubleJump.isActive || way.fallsIn != null && rescue(player, floor)) {
            // Le serveur lance le joueur vers là où il regarde : ne pas baisser les yeux avant d'être lancé
            Aim.heldYaw = doubleJump.yaw
            Aim.heldPitch = SpleefLeap(floor, level).pitch(fallOf(player), doubleJump.yaw, delay.ticks)
            // Sous le sol, avancer mènerait sous ses bords
            if (player.posY < level && player.motionY < 0) press(player, Walk.Input(0, 0, false))
            return stopDrawing(player)
        }
        if (opponent != null) fight(player, opponent, floor, isLeaving = heading != null)
    }

    // --- Le sol

    private fun readFloor(player: EntityPlayer): SpleefFloor {
        val floor = SpleefFloor(level, WorldUtils::isFloor)
        for (arrow in mc.theWorld.loadedEntityList) {
            if (arrow !is EntityArrow || !IncomingArrow.isFlying(arrow) || isShotBy(player, arrow)) continue
            val impact = ArrowFlight.of(arrow, arrow.shootingEntity).let {
                SpleefShot.impact(it.x, it.y, it.z, it.motionX, it.motionY, it.motionZ, floor)
            } ?: continue
            floor.doom(impact.x, impact.top, impact.z, impact.ticks.toInt())
        }
        return floor
    }

    // --- Courir

    private fun move(player: EntityPlayer, opponent: EntityPlayer?, floor: SpleefFloor): SpleefWalk.Way {
        val tick = player.ticksExisted
        if (tick >= whimUntil) {
            whim = RandomUtils.randomDoubleInRange(0.0, 2 * Math.PI)
            whimUntil = tick + RandomUtils.randomIntInRange(8, 24)
        }
        val start = Walk(player, SpleefFloor.NOTHING, isUsingItem = false)
        val mayJump = tick - jumpedAt >= JUMP_PERIOD
        val target = opponent?.positionVector ?: player.positionVector
        val free = walk.best(start, floor, target.xCoord, target.zCoord, whim, mayTurn = true, mayJump, level = level)
        // Bander l'arc empêche presque de se diriger, même en l'air
        val slow = walk.best(start, floor, target.xCoord, target.zCoord, whim, mayTurn = false, mayJump, BOW_TICKS, level)
        mayDraw = free.yaw == null && free.fallsIn == null && slow.cost < free.cost + BOW_COST
        val way = if (mayDraw && player.isUsingItem) slow else free
        if (way.yaw != null) {
            heading = way.yaw
            headingUntil = tick + HEADING_TICKS
        } else if (tick >= headingUntil || player.onGround) {
            heading = null
        }
        val isTurning = way.yaw != null && abs(SpleefWalk.wrap(way.yaw - player.rotationYaw)) > TURNING
        press(player, if (isTurning) Walk.Input(0, 0, false) else way.input)
        return way
    }

    private fun press(player: EntityPlayer, input: Walk.Input) {
        Movement.startSprinting()
        when {
            input.forward > 0 -> Movement.startForward()
            input.forward < 0 -> Movement.startBackward()
            else -> { Movement.stopForward(); Movement.stopBackward() }
        }
        if (input.left > 0) Movement.startLeft() else Movement.stopLeft()
        if (input.left < 0) Movement.startRight() else Movement.stopRight()
        if (doubleJump.isActive) return
        // Deux appuis trop proches demanderaient un double saut
        val jumps = input.jumps && player.onGround
        if (jumps && !wasJumping) jumpedAt = player.ticksExisted
        wasJumping = jumps
        if (jumps) Movement.startJumping() else Movement.releaseJump()
    }

    /**
     * Rien ne le rattrapera : saute dans le vide, et vrai si c'est parti. Pas avant d'arriver au niveau du sol : plus
     * haut, un double saut ne ferait que retarder la chute.
     */
    private fun rescue(player: EntityPlayer, floor: SpleefFloor): Boolean {
        if (player.onGround || player.motionY > FALLING || doubleJump.isPending) return false
        val fall = fallOf(player)
        // Même le plus long demi-tour n'y changerait rien : inutile de chercher par où sortir
        if (fall.after(delay.ticks + LONGEST_TURN_TICKS).second > level - TOO_LOW) return false
        val way = SpleefLeap(floor, level).best(fall, DoubleJump.turnSpeed, PRESS_TICKS, delay.ticks)
        if (fall.after(delay.ticks + way.ticks).second > level - TOO_LOW) return false
        doubleJump.start(player, way.yaw)
        return doubleJump.isActive
    }

    private fun fallOf(player: EntityPlayer) = SpleefLeap.Fall(
        player.posX, player.posY, player.posZ, player.motionX, player.motionY, player.motionZ, player.rotationYaw, player.rotationPitch
    )

    // --- Tirer

    private fun fight(player: EntityPlayer, opponent: EntityPlayer, floor: SpleefFloor, isLeaving: Boolean) {
        val isDrawing = player.isUsingItem && player.heldItem?.item is ItemBow
        drawn = if (isDrawing) drawn + 1 else 0
        val eyeY = player.posY + player.eyeHeight
        val seen = opponent.getVelocity().let {
            SpleefShot.Seen(opponent.posX, opponent.posY, opponent.posZ, it.xCoord, it.yCoord, it.zCoord, abs(it.yCoord) < STILL)
        }
        usePowers(player, opponent, seen, floor)
        val shot = SpleefShot.best(player.posX, eyeY, player.posZ, seen, floor, drawn, delay.ticks + SMOOTHING_TICKS)
        val look = heading
        Aim.heldYaw = look ?: shot?.yaw ?: Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).yaw
        Aim.heldPitch = shot?.pitch ?: 0f
        if (isLeaving && look != null) return stopDrawing(player)
        if (!mayDraw) return stopDrawing(player)
        if (shot == null) return
        if (!isDrawing) {
            // Au sol, bander l'arc couperait l'élan du saut
            if (player.ticksExisted >= restUntil && !player.onGround) Mouse.rightClick(MAX_DRAW_MS)
            return
        }
        if (drawn < SpleefShot.MIN_DRAW) return
        val impact = SpleefShot.impactOf(player.posX, eyeY, player.posZ, sentYaw, sentPitch, drawn, floor) ?: return
        if (!isOnTarget(player, impact, shot)) return
        release(player)
        delay.onShot(impact)
    }

    /** La flèche irait assez près du coin visé. Plus il est loin, ou plus l'arc attend, moins il faut être exact. */
    private fun isOnTarget(player: EntityPlayer, impact: SpleefShot.Impact, shot: SpleefShot.Shot): Boolean {
        if (abs(impact.top - shot.top) > 0.5) return false
        val gap = hypot(impact.x - shot.x, impact.z - shot.z)
        if (drawn < shot.draw && gap > TIGHT_GAP) return false
        val allowed = if (drawn > shot.draw + PATIENCE) LOOSE_GAP else GOOD_GAP
        return gap <= allowed + hypot(shot.x - player.posX, shot.z - player.posZ) * GAP_PER_BLOCK
    }

    private fun release(player: EntityPlayer) {
        Mouse.releaseRight()
        restUntil = player.ticksExisted + 1
    }

    /** Une flèche perdue ne coûte rien : l'arc a Infinité. */
    private fun stopDrawing(player: EntityPlayer) {
        if (player.isUsingItem) release(player)
    }

    // --- Pouvoirs

    private fun usePowers(player: EntityPlayer, opponent: EntityPlayer, seen: SpleefShot.Seen, floor: SpleefFloor) {
        val now = now()
        val distance = player.getDistanceToEntity(opponent)
        if (repulsesLeft > 0 && now - repulseAt >= POWER_PAUSE_MS && distance <= REPULSE_DISTANCE && isWorthPushing(player, seen, floor)) {
            repulseAt = now
            repulsesLeft--
            Movement.startSneaking()
            after(SNEAK_MS) { Movement.stopSneaking() }
        }
        if (triplesLeft <= 0 || now - tripleAt < POWER_PAUSE_MS || distance > TRIPLE_DISTANCE || player.isUsingItem) return
        if (seen.isOnGround || Aim.error > TRIPLE_ERROR) return
        // Ce clic deviendrait un coup si l'adversaire était à portée, ou s'il attendait qu'un menu se ferme
        if (!Mouse.isRightSeen || SpleefShot.couldPunch(player.posX, player.posY + player.eyeHeight, player.posZ, seen)) return
        tripleAt = now
        triplesLeft--
        Mouse.leftClick()
    }

    /** Poussé là, l'adversaire tomberait, ou il est déjà sous le sol et essaie d'y remonter. */
    private fun isWorthPushing(player: EntityPlayer, seen: SpleefShot.Seen, floor: SpleefFloor): Boolean {
        if (seen.y < player.posY - BELOW) return true
        val away = Vec3(seen.x - player.posX, 0.0, seen.z - player.posZ).normalize()
        return floor.roomAround(seen.x + away.xCoord * PUSH, floor.under(player.posX, player.posY, player.posZ), seen.z + away.zCoord * PUSH) < FEW_BLOCKS
    }

    override fun onEnd(won: Boolean?) {
        Movement.stopSneaking()
        KiraLog.info("Bow Spleef : ${doubleJump.used} doubles sauts, délai mesuré de ${delay.ticks} ticks")
    }

    private companion object {
        /** Deux appuis à moins de sept ticks l'un de l'autre valent un double saut. */
        const val JUMP_PERIOD = 9
        const val HEADING_TICKS = 14
        const val TURNING = 25f

        const val FALLING = 0.0

        /** Le temps d'appuyer deux fois, ou de prendre la plume et de cliquer. */
        const val PRESS_TICKS = 5
        const val LONGEST_TURN_TICKS = 20
        const val TOO_LOW = 1.0

        /** L'écran lisse les déplacements des autres sur trois ticks. */
        const val SMOOTHING_TICKS = 2
        const val STILL = 0.01

        /** Durée d'un tir ordinaire, et ce que perdre son élan peut coûter. */
        const val BOW_TICKS = 5
        const val BOW_COST = 3.0
        const val MAX_DRAW_MS = 3000
        const val PATIENCE = 3

        /** Écart accepté entre le coin visé et l'endroit où irait la flèche, en blocs. */
        const val TIGHT_GAP = 0.1
        const val GOOD_GAP = 0.2
        const val LOOSE_GAP = 0.5
        const val GAP_PER_BLOCK = 0.03

        /** Triples tirs, répulsions et doubles sauts : dix de chaque au moins sur Hypixel. */
        const val POWERS = 11
        const val POWER_PAUSE_MS = 1200L
        const val TRIPLE_DISTANCE = 8f
        const val TRIPLE_ERROR = 4f
        const val REPULSE_DISTANCE = 4.2f
        const val SNEAK_MS = 120
        const val PUSH = 5.0
        const val BELOW = 0.7
        const val FEW_BLOCKS = 8
    }
}
