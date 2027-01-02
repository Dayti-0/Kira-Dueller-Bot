package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.Extensions.scale
import best.spaghetcodes.kira.utils.Extensions.yaw
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Rattrape un adversaire qui refuse le contact : il court, ou il recule en lançant sa canne.
 *
 * Le suivre ne mène à rien, il garde son avance. Le bot reste donc entre lui et le centre de l'arène, et avance
 * vers lui : à chaque virage il a moins de chemin à faire, et finit par le coincer contre un mur puis dans un
 * coin. Face à une canne, il s'approche en zigzag.
 *
 * Tant que l'adversaire peut frapper, le bot le garde dans son viseur et se dirige avec les touches. Il ne regarde
 * où il court que derrière un adversaire qui fuit, ou qui recule sans arrêt : c'est là que courir compte le plus.
 *
 * @param rodPatienceMs temps sans contact ni progrès avant de poursuivre celui qui se sert de sa canne
 * @param patienceMs le même temps, face à celui qui n'en lance pas
 */
class Chase(private val rodPatienceMs: Long = PATIENCE_ROD_MS, private val patienceMs: Long = PATIENCE_MS) {

    private val hooks = HookWatch()
    private val flight = FleeWatch()

    /** Les deux joueurs arrivent chacun d'un bout de l'arène : le centre est au milieu. */
    private var center: Vec3? = null
    private var velocity = Vec3(0.0, 0.0, 0.0)

    /** Vitesse à laquelle l'adversaire s'éloigne du bot, en blocs par tick. */
    private var leaving = 0.0

    private var contactAt = 0L
    private var closest = 0f
    private var closestAt = 0L

    private var side = Side.random()
    private var turnAt = 0L

    /** La dernière fois que [sway] a décalé un chemin. */
    private var swayedAt = 0L

    /** L'adversaire fait face, mais recule depuis trop longtemps pour vouloir se battre. */
    private var isElusive = false

    /** L'adversaire garde ses distances depuis un moment. Reste vrai jusqu'à ce qu'il revienne ou se laisse approcher. */
    var isKeptAway = false
        private set

    /**
     * Vrai si sa propre canne peut ramener le bot au contact. Celui qui n'y vient plus depuis un moment ne veut pas se
     * battre : l'hameçon le repousserait encore plus loin, et mieux vaut le rattraper.
     */
    val letsRod: Boolean
        get() = !isKeptAway || Clock.now() - contactAt < ROD_MS

    /** La poursuite tient le regard et les touches de déplacement. */
    var isRunning = false
        private set

    /** À appeler à chaque passage, avant [tick]. */
    fun observe(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        if (center == null) center = Vec3((player.posX + opponent.posX) / 2, 0.0, (player.posZ + opponent.posZ) / 2)
        velocity = velocity.scale(1 - SMOOTHING).add(opponent.getVelocity().scale(SMOOTHING))
        val away = directionTo(player, opponent)
        leaving = velocity.dotProduct(away)
        flight.update(EntityUtils.get2dLookVec(opponent).dotProduct(away), leaving, distance)

        val now = Clock.now()
        if (distance < CONTACT_DISTANCE || flight.isBack || contactAt == 0L) {
            contactAt = now
            closest = distance
            closestAt = now
            isKeptAway = false
        }
        if (distance < closest - PROGRESS) {
            closest = distance
            closestAt = now
        }
        closest = maxOf(closest, distance - MAX_GAP)
        isElusive = now - contactAt > ELUSIVE_MS && distance > ELUSIVE_DISTANCE

        val hasCast = hooks.update(opponent.fishEntity, player.hurtTime >= JUST_HURT, isRunning || now - swayedAt < SWAY_MS)
        if (hasCast) turnAt = hooks.nextCastAt - weave().turnBeforeMs + RandomUtils.randomIntInRange(-25, 25)
        val usual = if (hooks.isActive) rodPatienceMs else patienceMs
        // Celui qui tourne le dos et court ne reviendra pas de lui-même
        val patience = if (flight.isFleeing) minOf(usual, PATIENCE_MS) else usual
        if (now - closestAt > patience && now - contactAt > patience) isKeptAway = true
    }

    /**
     * À appeler à chaque passage. Vrai pendant la poursuite : la stratégie ne doit alors toucher ni au regard ni
     * aux déplacements. [canRun] : le bot n'est pas en train de tirer, de lancer ou de manger.
     */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float, canRun: Boolean): Boolean {
        if (!isKeptAway || !canRun || distance <= STOP_DISTANCE) {
            stop()
            return false
        }
        isRunning = true
        Movement.startForward()
        Movement.startSprinting()
        val isDodging = hooks.isActive && !flight.isFleeing && distance < HOOK_RANGE
        if (flight.isFleeing || isElusive) runAfter(player, opponent, isDodging) else pressOn(player, opponent, distance, isDodging)
        return true
    }

    /** Il ne se battra pas : lui couper la route, en regardant où l'on court. */
    private fun runAfter(player: EntityPlayer, opponent: EntityPlayer, isDodging: Boolean) {
        val direction = wayTo(player, cutOff(player, opponent), isDodging)
        Aim.heldYaw = direction.yaw
        Strafe.stop()
        // Courir en sautant va plus vite, mais on ne change plus de direction une fois en l'air
        val isAligned = abs(MathHelper.wrapAngleTo180_float(direction.yaw - player.rotationYaw)) < JUMP_ANGLE
        if (isAligned && (flight.isFleeing || !hooks.isActive)) Movement.startJumping() else Movement.stopJumping()
    }

    /** Il peut frapper : avancer sur lui sans le quitter des yeux. */
    private fun pressOn(player: EntityPlayer, opponent: EntityPlayer, distance: Float, isDodging: Boolean) {
        val straight = directionTo(player, opponent)
        val direction = if (isWithinReach(distance, leaving)) straight else wayTo(player, cutOff(player, opponent), isDodging)
        val path = Path.at(MathHelper.wrapAngleTo180_float(straight.yaw - direction.yaw))
        Aim.heldYaw = if (path.look == 0f) null else straight.yaw - path.look
        path.side?.let { Strafe.towards(it) } ?: Strafe.stop()
        if (!isDodging && path.side == null && distance > JUMP_DISTANCE) Movement.startJumping() else Movement.stopJumping()
    }

    /** L'adversaire enchaîne les hameçons. */
    val isHooked: Boolean
        get() = hooks.isActive

    /**
     * Vrai si sa canne tient le bot à distance depuis un moment, sans que lui-même bouge beaucoup : une cible facile pour l'arc,
     * et les hameçons ne détendent pas la corde.
     */
    val isHeldOff: Boolean
        get() = hooks.isActive && Clock.now() - contactAt > HELD_OFF_MS && velocity.lengthVector() < CAMPER_SPEED

    /**
     * Un autre geste suit son propre chemin sous les hameçons : [towards], décalé d'un côté puis de l'autre. Tout droit,
     * presque tous touchent, et chacun repousse de trois blocs.
     */
    fun sway(player: EntityPlayer, towards: Vec3, distance: Float): Vec3 {
        if (!hooks.isActive || distance !in SWAY_RANGE) return towards
        swayedAt = Clock.now()
        return zigzag(player, towards.normalize())
    }

    /** Rend le regard et les touches à la stratégie. */
    fun stop() {
        if (!isRunning) return
        isRunning = false
        Aim.heldYaw = null
        Movement.stopJumping()
    }

    private fun cutOff(player: EntityPlayer, opponent: EntityPlayer): Vec3 {
        val center = center ?: player.positionVector
        val there = Vec3(opponent.posX, 0.0, opponent.posZ).add(velocity.scale(LOOK_AHEAD_TICKS))
        return cutOff(Vec3(player.posX, 0.0, player.posZ), there, Vec3(center.xCoord, 0.0, center.zCoord))
    }

    private fun wayTo(player: EntityPlayer, towards: Vec3, isDodging: Boolean): Vec3 =
        if (isDodging) zigzag(player, towards) else around(player, towards)

    private fun weave() = if (isElusive) Weave.BY_LOOK else Weave.BY_KEYS

    /** Change de côté juste avant chaque lancer, ou garde le même, selon ce qui évite le plus d'hameçons. */
    private fun zigzag(player: EntityPlayer, towards: Vec3): Vec3 {
        val now = Clock.now()
        if (now >= turnAt) {
            if (hooks.shouldTurn) side = side.opposite
            turnAt = now + RandomUtils.randomIntInRange(350, 500)
        }
        val angle = if (hooks.shouldTurn) weave().angle else STEADY_ANGLE
        fun way(side: Side) = towards.rotateLeft(if (side == Side.LEFT) angle else -angle)
        if (!hasRoom(player, way(side)) && hasRoom(player, way(side.opposite))) side = side.opposite
        return way(side)
    }

    /** S'écarte juste assez pour contourner un obstacle. */
    private fun around(player: EntityPlayer, towards: Vec3): Vec3 =
        DETOURS.asSequence().map { towards.rotateLeft(it) }.firstOrNull { hasRoom(player, it) } ?: towards

    private fun hasRoom(player: EntityPlayer, direction: Vec3) = WorldUtils.hasRoom(player, direction, 2)

    private fun directionTo(player: EntityPlayer, opponent: EntityPlayer) =
        Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).normalize()

    /**
     * Façon de changer de côté devant un hameçon.
     *
     * @property angle écart avec le chemin direct, en degrés
     * @property turnBeforeMs avance sur le lancer : assez pour que l'hameçon parte du mauvais côté malgré le délai de
     * la connexion, pas trop pour que l'adversaire ne le voie pas
     */
    private enum class Weave(val angle: Double, val turnBeforeMs: Long) {
        BY_KEYS(38.0, 250L),

        /** Tourner la tête prend un peu plus de temps. */
        BY_LOOK(45.0, 350L)
    }

    /**
     * Façon de suivre un chemin en gardant l'adversaire dans le viseur, ou tout près.
     *
     * @property side pas de côté à ajouter : avec « avancer », il mène à 45° du regard sans ralentir la course
     * @property look angle entre l'adversaire et le regard, en degrés, positif vers la gauche
     */
    internal class Path private constructor(val side: Side?, val look: Float) {
        companion object {
            private const val STRAFE_ANGLE = 45f

            /** Plus loin, l'adversaire sortirait du champ où un coup reste possible. */
            private const val MAX_LOOK = 20f
            private const val MIN_LOOK = 3f

            /** Le chemin qui part à [angle] degrés de l'adversaire, vers la gauche s'il est positif. */
            fun at(angle: Float): Path {
                val side = if (abs(angle) < STRAFE_ANGLE / 2) null else Side.left(angle > 0)
                val left = angle - when (side) {
                    Side.LEFT -> STRAFE_ANGLE
                    Side.RIGHT -> -STRAFE_ANGLE
                    null -> 0f
                }
                return Path(side, if (abs(left) < MIN_LOOK) 0f else left.coerceIn(-MAX_LOOK, MAX_LOOK))
            }
        }
    }

    companion object {
        private const val CONTACT_DISTANCE = 3.5f

        /** De plus près, le combat normal prend le relais. */
        private const val STOP_DISTANCE = 3.8f

        /** Terrain à gagner, en blocs, pour considérer que l'adversaire se laisse approcher. */
        private const val PROGRESS = 2f
        private const val MAX_GAP = 6f

        /** Temps sans contact ni progrès avant de poursuivre. Une canne ne laisse aucun doute. */
        private const val PATIENCE_MS = 2500L
        private const val PATIENCE_ROD_MS = 800L

        /** Temps sans contact après lequel l'adversaire ne cherche plus à frapper, tant qu'il reste assez loin. */
        private const val ELUSIVE_MS = 3000L
        private const val ELUSIVE_DISTANCE = 4.5f

        /** Temps sans contact pendant lequel la canne sert encore. */
        private const val ROD_MS = 4000L

        private const val HOOK_RANGE = 10f

        /** Plus près, il peut frapper : autant aller droit sur lui. */
        private val SWAY_RANGE = 4.5f..HOOK_RANGE
        private const val SWAY_MS = 100L

        /** Temps sans contact sous ses hameçons, et vitesse, en blocs par tick, de celui qui campe derrière son eau. */
        private const val HELD_OFF_MS = 2000L
        private const val CAMPER_SPEED = 0.15

        /** À cette distance, un pas de côté offre le premier coup à l'adversaire. */
        private const val CLOSE_DISTANCE = 5.5f

        /** En blocs par tick. Celui qui recule plus vite que cela n'est pas là pour frapper. */
        private const val BACKING_SPEED = 0.05

        /** Un saut fait gagner du terrain, mais arrive en l'air devant l'adversaire s'il est trop court. */
        private const val JUMP_DISTANCE = 7f

        /** [EntityPlayer.hurtTime] part de 10 et baisse d'un point par tick. */
        private const val JUST_HURT = 8

        private const val STEADY_ANGLE = 35.0

        private const val JUMP_ANGLE = 25f
        private val DETOURS = listOf(0.0, 30.0, -30.0, 60.0, -60.0, 90.0, -90.0)

        private const val SMOOTHING = 0.1
        private const val LOOK_AHEAD_TICKS = 10.0

        /** Chemin fait par le bot pendant ce temps. */
        private const val REACH = 3.4

        /**
         * Vrai si l'adversaire peut frapper dans l'instant : mieux vaut foncer sur lui que s'écarter de sa canne.
         * [leaving] : vitesse à laquelle il s'éloigne.
         */
        internal fun isWithinReach(distance: Float, leaving: Double): Boolean =
            distance < CLOSE_DISTANCE && leaving < BACKING_SPEED

        /**
         * Direction à suivre pour couper la route à [runner] : rejoint la ligne qui va de [center] à lui, puis la
         * remonte avec ce qu'il reste de vitesse. Toutes les hauteurs sont nulles.
         */
        internal fun cutOff(me: Vec3, runner: Vec3, center: Vec3): Vec3 {
            val line = runner.subtract(center)
            val length = line.lengthVector()
            if (length < 0.01) return runner.subtract(me).normalize()
            val outwards = line.normalize()
            val mine = me.subtract(center)
            val along = mine.dotProduct(outwards)
            val aside = mine.subtract(outwards.scale(along)).lengthVector()
            val gain = if (aside < REACH) sqrt(REACH * REACH - aside * aside) else 0.0
            val target = center.add(outwards.scale((along + gain).coerceIn(0.0, length)))
            return target.subtract(me).normalize()
        }
    }
}
