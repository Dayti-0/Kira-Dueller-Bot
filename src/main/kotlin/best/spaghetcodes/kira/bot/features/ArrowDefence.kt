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
 * Tant que l'arc se bande, [SideJump] enchaîne les sauts de côté et les parades. De loin, [ArrowDodge] évite la
 * flèche partie. Plus près, tourner la tête donnerait l'avantage à l'adversaire : le bot le garde dans son viseur et
 * court en biais. La flèche qu'il n'a plus le temps d'éviter, il la pare à l'épée.
 */
class ArrowDefence(private val bow: BowShooter, private val watch: OpponentWatch, private val parry: SwordParry) {

    private val dodge = ArrowDodge(bow, minDistance = FAR)
    private val sideJump = SideJump(parry)
    private var side = Side.random()
    private var turnAt = 0L
    private var lastDrawnAt = 0L
    private var isMoving = false

    /** Il évite ou pare une flèche en ce moment. */
    val isActive: Boolean
        get() = isMoving || dodge.isActive

    /**
     * À appeler à chaque passage, après [OpponentWatch.update]. Vrai quand la stratégie ne doit toucher ni au regard
     * ni aux déplacements.
     *
     * @param isRodOut la canne est lancée : le regard et la main sont pris, pas les jambes
     * @param keepsAway le bot se tient à l'écart de l'adversaire : il évite les flèches sans avancer
     */
    fun tick(player: EntityPlayer, distance: Float, isRodOut: Boolean, keepsAway: Boolean): Boolean {
        parry.update()
        // De loin, la flèche partie s'évite mieux qu'elle ne se pare
        if (sideJump.isActive && distance >= FAR && player.onGround && IncomingArrow.all(player).isNotEmpty()) {
            sideJump.stop()
            parry.stop()
        }
        if (!isRodOut && !parry.isActive && dodge.tick(player, distance)) {
            isMoving = false
            return true
        }
        val wasMoving = isMoving
        isMoving = distance >= MIN_DISTANCE && !bow.isDrawing && react(player, distance, isRodOut, keepsAway)
        if (wasMoving && !isMoving) {
            Strafe.stop()
            sideJump.stop()
        }
        return isMoving
    }

    private fun react(player: EntityPlayer, distance: Float, isRodOut: Boolean, keepsAway: Boolean): Boolean {
        val now = Clock.now()
        if (watch.isDrawingBow) lastDrawnAt = now
        val arrow = IncomingArrow.all(player).filter { it.gap(0.0) < NEAR }.minByOrNull { it.pass.ticks }
        return when {
            arrow != null -> evade(player, arrow, isRodOut, keepsAway)
            // En sautant de côté, la parade s'arrête au sol pour repartir
            parry.isActive && !(sideJump.isActive && watch.isDrawingBow && player.onGround) -> {
                Aim.heldYaw = null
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
        sideJump.stop()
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
        if (!keepsAway && distance < FAR && watch.usualDrawMs < SHOT_MS) return zigzag(player)
        if (drawn < TURN_FROM_MS) turnAt = now + TURN_FROM_MS - drawn
        if (!keepsAway && drawn < SHOT_MS && canReachBeforeShot(distance, drawn)) return rush()
        if (!keepsAway && drawn >= SHOT_MS && distance < POINT_BLANK && !isRodOut && parry.isPossible) return guard(player)
        if (drawn < WATCH_FROM_MS) return false
        if (!keepsAway && !isRodOut && sideJump.isPossible && (player.onGround || sideJump.isActive)) {
            sideJump.tick(player) { hasRoom(player, it, keepsAway = true, blocks = JUMP_LENGTH) }
            return true
        }
        sideJump.stop()
        if (now >= turnAt) {
            side = side.opposite
            turnAt = now + RandomUtils.randomIntInRange(TURN_MIN_MS, TURN_MAX_MS)
        }
        if (!hasRoom(player, side, keepsAway)) side = side.opposite
        return run(keepsAway)
    }

    /**
     * Il enchaîne des flèches à peine bandées : la parade arriverait trop tard, et le saut de côté finit toujours au même
     * moment. Avancer en changeant de côté sans cesse le fait viser à côté une fois sur deux.
     */
    private fun zigzag(player: EntityPlayer): Boolean {
        val now = Clock.now()
        sideJump.stop()
        if (now >= turnAt || !hasRoom(player, side, keepsAway = false)) {
            side = side.opposite
            turnAt = now + RandomUtils.randomIntInRange(ZIGZAG_MIN_MS, ZIGZAG_MAX_MS)
        }
        return run(keepsAway = false)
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

    private fun hasRoom(player: EntityPlayer, side: Side, keepsAway: Boolean, blocks: Int = 1): Boolean {
        val direction = Movement.direction(player, if (keepsAway) 0 else 1, if (side == Side.LEFT) 1 else -1) ?: return true
        return WorldUtils.hasRoom(player, direction, blocks)
    }

    internal companion object {
        /** Au-delà, [ArrowDodge] a le temps de se tourner et de sauter. */
        private const val FAR = 14f

        /** Plus près, c'est un combat à l'épée : autant frapper. */
        private const val MIN_DISTANCE = 4.5f

        /** Un saut de côté couvre un peu plus de trois blocs. */
        private const val JUMP_LENGTH = 4

        /** Une flèche qui passera plus loin que ça, en blocs, ne menace pas. */
        private const val NEAR = 2.4

        /** Place, en blocs, qui doit rester entre le corps et la flèche pour la croire évitée. */
        private const val SAFE_GAP = 0.05

        /** Le serveur ne compte la parade qu'au bout d'un instant, mais bloquer plus tôt ralentirait pour rien. */
        private const val PARRY_TICKS = 5.0
        private const val PARRY_MARGIN_MS = 50L
        private const val MAX_GUARD_MS = 600L

        /** Sur le serveur, la flèche a un tick d'avance sur ce que le jeu montre. */
        private const val SERVER_LEAD = 1.0

        /** Temps entre le moment où il lâche la corde et celui où le jeu montre la flèche. */
        private const val ARROW_DELAY_MS = 150L

        /** Il se met à courir de côté quand l'arc est à moitié bandé, et ne change de côté qu'une fois le tir proche. */
        private const val WATCH_FROM_MS = 400L
        private const val TURN_FROM_MS = 800L
        private const val TURN_MIN_MS = 200
        private const val TURN_MAX_MS = 300

        /** Temps passé du même côté face à celui qui enchaîne les flèches. */
        private const val ZIGZAG_MIN_MS = 400
        private const val ZIGZAG_MAX_MS = 800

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
