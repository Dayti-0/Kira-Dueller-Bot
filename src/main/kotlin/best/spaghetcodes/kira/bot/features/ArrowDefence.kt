package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.player.Walk
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.Vec3

/**
 * Se protège des flèches là où l'adversaire a aussi une épée.
 *
 * De loin, [ArrowDodge] court sur le côté. Plus près, tourner la tête donnerait l'avantage à l'adversaire : le bot
 * le garde dans son viseur, court en biais et change de côté avec les touches. La flèche qu'il n'a plus le temps
 * d'éviter, il la pare à l'épée.
 */
class ArrowDefence(private val bow: BowShooter, private val watch: OpponentWatch, private val parry: SwordParry) {

    private val dodge = ArrowDodge(bow, minDistance = FAR)
    private var side = Side.random()
    private var turnAt = 0L
    private var lastDrawnAt = 0L
    private var isMoving = false

    /**
     * À appeler à chaque passage, après [OpponentWatch.update]. Vrai quand la stratégie ne doit toucher ni au regard
     * ni aux déplacements.
     *
     * @param isRodOut la canne est lancée : le regard et la main sont pris, pas les jambes
     * @param keepsAway le bot se tient à l'écart de l'adversaire : il évite les flèches sans avancer
     */
    fun tick(player: EntityPlayer, distance: Float, isRodOut: Boolean, keepsAway: Boolean): Boolean {
        parry.update()
        if (!isRodOut && !parry.isActive && dodge.tick(player, distance)) {
            isMoving = false
            return true
        }
        val wasMoving = isMoving
        isMoving = distance >= MIN_DISTANCE && !bow.isDrawing && react(player, distance, isRodOut, keepsAway)
        if (wasMoving && !isMoving) Strafe.stop()
        return isMoving
    }

    private fun react(player: EntityPlayer, distance: Float, isRodOut: Boolean, keepsAway: Boolean): Boolean {
        val now = Clock.now()
        if (watch.isDrawingBow) lastDrawnAt = now
        val arrow = IncomingArrow.all(player).filter { it.gap(0.0) < NEAR }.minByOrNull { it.pass.ticks }
        return when {
            arrow != null -> evade(player, arrow, isRodOut, keepsAway)
            parry.isActive -> {
                if (watch.isDrawingBow && parry.lastsFor < MAX_GUARD_MS) parry.hold(ARROW_DELAY_MS + 50)
                Movement.startForward()
                true
            }
            watch.isDrawingBow -> awaitShot(player, distance, isRodOut, keepsAway)
            // La corde est lâchée, mais le jeu ne montre pas encore la flèche
            now - lastDrawnAt < ARROW_DELAY_MS -> run(keepsAway)
            else -> false
        }
    }

    // --- La flèche est partie

    private fun evade(player: EntityPlayer, arrow: IncomingArrow, isRodOut: Boolean, keepsAway: Boolean): Boolean {
        val arrivesIn = (arrow.pass.ticks * 50).toLong() + PARRY_MARGIN_MS
        if (parry.isActive) {
            parry.hold(arrivesIn)
            Movement.startForward()
            return true
        }
        val gaps = Side.values().filter { hasRoom(player, it, keepsAway) }.associateWith { gap(player, arrow, it, keepsAway) }
        val best = gaps.maxByOrNull { it.value }
        if (best != null) side = best.key
        val isHit = (best == null || best.value < SAFE_GAP) && arrow.isAtBodyHeight
        if (isHit && !isRodOut && arrow.pass.ticks <= PARRY_TICKS && parry.isPossible) {
            Movement.releaseJump()
            parry.hold(arrivesIn)
            return true
        }
        return run(keepsAway)
    }

    /** Place qui restera entre le corps et la flèche en courant de ce côté. */
    private fun gap(player: EntityPlayer, arrow: IncomingArrow, side: Side, keepsAway: Boolean): Double {
        val walk = Walk(player, WorldUtils.groundBelow(player))
        val keys = Walk.Input(if (keepsAway) 0 else 1, if (side == Side.LEFT) 1 else -1, false)
        repeat((arrow.pass.ticks - SERVER_LEAD).toInt().coerceIn(1, 12)) { walk.step(keys) }
        return arrow.gap(arrow.sideOf(Vec3(walk.x - player.posX, 0.0, walk.z - player.posZ)))
    }

    // --- Il bande son arc

    private fun awaitShot(player: EntityPlayer, distance: Float, isRodOut: Boolean, keepsAway: Boolean): Boolean {
        val now = Clock.now()
        val drawn = watch.drawnMs
        if (drawn < TURN_FROM_MS) turnAt = now + TURN_FROM_MS - drawn
        if (!keepsAway && drawn < SHOT_MS && distance - RUSH_SPEED * (FULL_DRAW_MS - drawn) / 50 < CONTACT) return rush()
        if (!keepsAway && drawn >= SHOT_MS && distance < POINT_BLANK && !isRodOut && parry.isPossible) return guard(player)
        if (drawn < WATCH_FROM_MS) return false
        if (now >= turnAt) {
            side = side.opposite
            turnAt = now + RandomUtils.randomIntInRange(TURN_MIN_MS, TURN_MAX_MS)
        }
        if (!hasRoom(player, side, keepsAway)) side = side.opposite
        return run(keepsAway)
    }

    /** Il n'aura pas le temps de tirer. */
    private fun rush(): Boolean {
        Aim.heldYaw = null
        Strafe.stop()
        Movement.startForward()
        Movement.startSprinting()
        Movement.startJumping()
        return true
    }

    /** Sa flèche arrivera trop vite pour être évitée. Bloquer en plein saut garde l'élan : le bot continue d'avancer. */
    private fun guard(player: EntityPlayer): Boolean {
        Strafe.stop()
        Movement.startForward()
        if (player.onGround) {
            Movement.startSprinting()
            Movement.singleJump(60)
        } else {
            parry.hold(ARROW_DELAY_MS)
        }
        return true
    }

    // --- Courir en biais

    private fun run(keepsAway: Boolean): Boolean {
        Aim.heldYaw = null
        Movement.stopBackward()
        if (keepsAway) {
            Movement.stopForward()
        } else {
            Movement.startForward()
            Movement.startSprinting()
        }
        // En l'air, on ne change presque plus de direction
        Movement.releaseJump()
        Strafe.towards(side)
        return true
    }

    private fun hasRoom(player: EntityPlayer, side: Side, keepsAway: Boolean): Boolean {
        val direction = Movement.direction(player, if (keepsAway) 0 else 1, if (side == Side.LEFT) 1 else -1) ?: return true
        return WorldUtils.hasRoom(player, direction, 1)
    }

    private companion object {
        const val FAR = 18f
        const val MIN_DISTANCE = 4.5f
        const val NEAR = 2.4
        const val SAFE_GAP = 0.05
        const val PARRY_TICKS = 5.0
        const val PARRY_MARGIN_MS = 50L
        const val SERVER_LEAD = 1.0
        const val ARROW_DELAY_MS = 150L
        const val MAX_GUARD_MS = 600L
        const val WATCH_FROM_MS = 400L
        const val TURN_FROM_MS = 800L
        const val TURN_MIN_MS = 200
        const val TURN_MAX_MS = 300
        const val SHOT_MS = 800L
        const val FULL_DRAW_MS = 1000L
        const val POINT_BLANK = 10f
        const val RUSH_SPEED = 0.33
        const val CONTACT = 5.0
    }
}
