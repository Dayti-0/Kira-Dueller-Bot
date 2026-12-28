package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.player.Walk
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.Extensions.yaw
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

    private val dodge = ArrowDodge(bow, minDistance = FAR, advance = 0.65)
    private val rhythm = GuardRhythm()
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
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float, isRodOut: Boolean, keepsAway: Boolean): Boolean {
        if (isMoving) Aim.heldYaw = null
        parry.update()
        if (!watch.isDrawingBow || isRodOut || distance !in MIN_DISTANCE..POINT_BLANK || keepsAway) rhythm.reset()
        if (distance < MIN_DISTANCE || isRodOut || bow.isBusy) parry.stop()
        if (isRodOut || keepsAway) dodge.stop()
        if (!isRodOut && !keepsAway && !parry.isActive && dodge.tick(player, distance)) {
            Movement.stopBackward()
            isMoving = false
            return true
        }
        val wasMoving = isMoving
        isMoving = distance >= MIN_DISTANCE && !bow.isDrawing && react(player, opponent, distance, isRodOut, keepsAway)
        if (wasMoving && !isMoving) Strafe.stop()
        return isMoving
    }

    private fun react(player: EntityPlayer, opponent: EntityPlayer, distance: Float, isRodOut: Boolean, keepsAway: Boolean): Boolean {
        val now = Clock.now()
        if (watch.isDrawingBow) lastDrawnAt = now else turnAt = 0L
        val arrow = IncomingArrow.all(player).filter { it.isAtBodyHeight && it.gap(0.0) < NEAR }.minByOrNull { it.pass.ticks }
        return when {
            arrow != null -> evade(player, arrow, isRodOut, keepsAway)
            watch.isDrawingBow -> awaitShot(player, opponent, distance, isRodOut, keepsAway)
            parry.isActive && now - lastDrawnAt < ARROW_DELAY_MS -> advance(keepsAway)
            parry.isActive -> {
                parry.stop()
                false
            }
            // La corde est lâchée, mais le jeu ne montre pas encore la flèche
            now - lastDrawnAt < ARROW_DELAY_MS -> run(keepsAway)
            else -> false
        }
    }

    // --- La flèche est partie

    private fun evade(player: EntityPlayer, arrow: IncomingArrow, isRodOut: Boolean, keepsAway: Boolean): Boolean {
        val arrivesIn = (arrow.pass.ticks * 50).toLong() + PARRY_MARGIN_MS
        val gaps = Side.values().filter { hasRoom(player, it, keepsAway) }.associateWith { gap(player, arrow, it, keepsAway) }
        val best = gaps.maxByOrNull { it.value }
        if (best != null) side = best.key
        val isHit = best == null || best.value < SAFE_GAP
        if (isHit && !isRodOut && arrow.pass.ticks <= PARRY_TICKS && (parry.isActive || parry.isPossible)) {
            parry.hold(arrivesIn)
            return advance(keepsAway)
        }
        parry.stop()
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

    private fun awaitShot(player: EntityPlayer, opponent: EntityPlayer, distance: Float, isRodOut: Boolean, keepsAway: Boolean): Boolean {
        val now = Clock.now()
        val drawn = watch.drawnMs
        if (!keepsAway && drawn < SHOT_MS && canReachBeforeShot(distance, drawn)) return rush()
        if (drawn < WATCH_FROM_MS) return false
        if (turnAt == 0L) turnAt = now - drawn + RandomUtils.randomIntInRange(600, 900)
        if (now >= turnAt) {
            if (RandomUtils.randomIntInRange(1, 4) != 1) side = side.opposite
            turnAt = now + RandomUtils.randomIntInRange(175, 375)
        }
        if (!hasRoom(player, side, keepsAway)) {
            if (!hasRoom(player, side.opposite, keepsAway)) return advance(keepsAway)
            side = side.opposite
        }
        if (!keepsAway && drawn >= SHOT_MS && distance <= POINT_BLANK && !isRodOut && (parry.isPossible || parry.isActive)) {
            val guard = rhythm.remaining(now)
            if (guard > 0) {
                parry.hold(guard)
                return advance(false)
            }
            parry.stop()
            run(false)
            // Petite impulsion oblique, sans jamais présenter le dos ni quitter la mêlée du regard.
            if (distance > 6f) {
                val towards = Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ)
                Aim.heldYaw = towards.yaw + if (side == Side.LEFT) -15f else 15f
            }
            return true
        }
        parry.stop()
        return run(keepsAway)
    }

    /** Il n'aura pas le temps de tirer. */
    private fun rush(): Boolean {
        parry.stop()
        Aim.heldYaw = null
        Movement.stopBackward()
        Strafe.stop()
        Movement.startForward()
        Movement.startSprinting()
        Movement.startJumping()
        return true
    }

    private fun run(keepsAway: Boolean): Boolean {
        advance(keepsAway)
        Strafe.towards(side)
        return true
    }

    private fun advance(keepsAway: Boolean): Boolean {
        Strafe.stop()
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
        return true
    }

    private fun hasRoom(player: EntityPlayer, side: Side, keepsAway: Boolean): Boolean {
        val direction = Movement.direction(player, if (keepsAway) 0 else 1, if (side == Side.LEFT) 1 else -1) ?: return true
        return WorldUtils.hasRoom(player, direction, 1)
    }

    internal companion object {
        /** Au-delà, [ArrowDodge] a le temps de se tourner et de sauter. */
        private const val FAR = 18f

        /** Plus près, c'est un combat à l'épée : autant frapper. */
        private const val MIN_DISTANCE = 4.5f

        /** Une flèche qui passera plus loin que ça, en blocs, ne menace pas. */
        private const val NEAR = 2.4

        /** Place, en blocs, qui doit rester entre le corps et la flèche pour la croire évitée. */
        private const val SAFE_GAP = 0.05

        /** Le serveur ne compte la parade qu'au bout d'un instant, mais bloquer plus tôt ralentirait pour rien. */
        private const val PARRY_TICKS = 5.0
        private const val PARRY_MARGIN_MS = 50L

        /** Sur le serveur, la flèche a un tick d'avance sur ce que le jeu montre. */
        private const val SERVER_LEAD = 1.0

        /** Temps entre le moment où il lâche la corde et celui où le jeu montre la flèche. */
        private const val ARROW_DELAY_MS = 150L

        /** Il se met à courir de côté quand l'arc est à moitié bandé, et ne change de côté qu'une fois le tir proche. */
        private const val WATCH_FROM_MS = 400L
        /** À partir de là, le tir peut partir à tout moment. À une seconde, il est au plus fort. */
        private const val SHOT_MS = 800L
        private const val FULL_DRAW_MS = 1000L

        /** De si près, la flèche arrive avant que le bot ait pu réagir : il pare avant même de la voir. */
        private const val POINT_BLANK = 10f

        /** Vitesse, en blocs par tick, en fonçant sur lui en sautant, et distance où il préfère ranger son arc. */
        private const val RUSH_SPEED = 0.33
        private const val CONTACT = 5.0

        /** Vrai si le bot sera sur lui avant que l'arc, bandé depuis [drawnMs], soit au plus fort. */
        fun canReachBeforeShot(distance: Float, drawnMs: Long): Boolean =
            distance - RUSH_SPEED * (FULL_DRAW_MS - drawnMs) / 50 < CONTACT
    }
}
