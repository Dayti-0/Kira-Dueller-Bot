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
 */
class Chase {

    private val hooks = HookWatch()

    /** Les deux joueurs arrivent chacun d'un bout de l'arène : le centre est au milieu. */
    private var center: Vec3? = null
    private var velocity = Vec3(0.0, 0.0, 0.0)
    private var leaving = 0.0

    private var contactAt = 0L
    private var closest = 0f
    private var closestAt = 0L

    private var side = Side.random()
    private var turnAt = 0L

    /** L'adversaire garde ses distances depuis un moment. Reste vrai jusqu'au prochain contact. */
    var isKeptAway = false
        private set

    /** Il tourne le dos et s'éloigne : il ne peut pas frapper, et le bot peut regarder où il court. */
    var isFleeing = false
        private set

    private var backTurnedAt = 0L
    private var facedAt = 0L
    private var awayAt = 0L

    /** La poursuite tient le regard et les touches de déplacement. */
    var isRunning = false
        private set

    /** À appeler à chaque passage, avant [tick]. */
    fun observe(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        if (center == null) center = Vec3((player.posX + opponent.posX) / 2, 0.0, (player.posZ + opponent.posZ) / 2)
        velocity = velocity.scale(1 - SMOOTHING).add(opponent.getVelocity().scale(SMOOTHING))
        val hasCast = hooks.update(opponent.fishEntity, player.hurtTime >= JUST_HURT, isRunning)
        val looksAhead = distance >= AIM_DISTANCE
        if (hasCast) turnAt = hooks.nextCastAt - (if (looksAhead) TURN_LOOK_BEFORE_MS else TURN_BEFORE_MS) + RandomUtils.randomIntInRange(-25, 25)

        val now = Clock.now()
        val away = Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).normalize()
        leaving = velocity.dotProduct(away)
        val turned = EntityUtils.get2dLookVec(opponent).dotProduct(away)
        if (turned < BACK_TURNED) backTurnedAt = now
        if (turned > FACING) facedAt = now
        if (now - backTurnedAt >= FLEE_AFTER_MS && leaving > FLEE_SPEED) isFleeing = true
        if (now - facedAt >= FACED_AFTER_MS) isFleeing = false
        // Il revient se battre : de face, et en avançant
        if (turned > RETURN_FACING || leaving > -RETURN_SPEED || distance > RETURN_DISTANCE) awayAt = now
        val isBack = now - awayAt >= RETURN_AFTER_MS

        if (distance < CONTACT_DISTANCE || isBack || contactAt == 0L) {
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
        val patience = if (hooks.isActive) PATIENCE_ROD_MS else if (isFleeing) PATIENCE_FLEE_MS else PATIENCE_MS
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
        val towards = cutOff(player, opponent)
        if (!isFleeing && distance < AIM_DISTANCE) return pressOn(player, opponent, distance, towards)
        isRunning = true
        val isUnderHooks = hooks.isActive && distance < HOOK_RANGE
        val direction = if (isUnderHooks) zigzag(player, towards, TURNING_LOOK_ANGLE) else around(player, towards)
        Aim.heldYaw = direction.yaw
        Movement.startForward()
        Movement.startSprinting()
        Strafe.stop()
        // Courir en sautant va plus vite, mais on ne change plus de direction une fois en l'air
        val isAligned = abs(MathHelper.wrapAngleTo180_float(direction.yaw - player.rotationYaw)) < JUMP_ANGLE
        if (isAligned && !hooks.isActive) Movement.startJumping() else Movement.stopJumping()
        return true
    }

    /** Il fait face : avance vers lui sans le quitter des yeux. */
    private fun pressOn(player: EntityPlayer, opponent: EntityPlayer, distance: Float, towards: Vec3): Boolean {
        isRunning = true
        val straight = Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).normalize()
        // Tout près, un pas de côté lui offre le premier coup : seulement s'il recule
        val isClose = distance < CLOSE_DISTANCE && leaving < BACKING_SPEED
        val isUnderHooks = hooks.isActive && distance < HOOK_RANGE && !isClose
        val direction = if (isClose) straight else if (isUnderHooks) zigzag(player, towards, TURNING_ANGLE) else around(player, towards)
        // Angle du chemin voulu, depuis l'adversaire et vers la gauche
        val angle = MathHelper.wrapAngleTo180_float(straight.yaw - direction.yaw)
        val lane = if (angle > LANE_ANGLE) 1 else if (angle < -LANE_ANGLE) -1 else 0
        val offset = (angle - lane * 45f).coerceIn(-MAX_OFFSET, MAX_OFFSET)
        Aim.heldYaw = if (abs(offset) < 3f) null else straight.yaw - offset
        Movement.startForward()
        Movement.startSprinting()
        if (lane == 0) Strafe.stop() else Strafe.towards(Side.left(lane > 0))
        if (!isUnderHooks && lane == 0 && distance > PRESS_JUMP) Movement.startJumping() else Movement.stopJumping()
        return true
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

    /** Change de côté juste avant chaque lancer, ou garde le même, selon ce qui évite le plus d'hameçons. */
    private fun zigzag(player: EntityPlayer, towards: Vec3, turningAngle: Double): Vec3 {
        val now = Clock.now()
        if (now >= turnAt) {
            if (hooks.shouldTurn) side = side.opposite
            turnAt = now + RandomUtils.randomIntInRange(350, 500)
        }
        val angle = if (hooks.shouldTurn) turningAngle else STEADY_ANGLE
        fun way(side: Side) = towards.rotateLeft(if (side == Side.LEFT) angle else -angle)
        if (!hasRoom(player, way(side)) && hasRoom(player, way(side.opposite))) side = side.opposite
        return way(side)
    }

    /** S'écarte juste assez pour contourner un obstacle. */
    private fun around(player: EntityPlayer, towards: Vec3): Vec3 =
        DETOURS.asSequence().map { towards.rotateLeft(it) }.firstOrNull { hasRoom(player, it) } ?: towards

    private fun hasRoom(player: EntityPlayer, direction: Vec3) = WorldUtils.hasRoom(player, direction, 2)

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
        private const val PATIENCE_FLEE_MS = 2500L

        private const val HOOK_RANGE = 10f

        private const val PRESS_JUMP = 7f
        private const val LANE_ANGLE = 22f
        private const val MAX_OFFSET = 20f
        private const val BACK_TURNED = 0.1
        private const val FACING = -0.6
        private const val FLEE_AFTER_MS = 250L
        private const val FLEE_SPEED = 0.05
        private const val FACED_AFTER_MS = 100L
        private const val RETURN_FACING = -0.85
        private const val RETURN_DISTANCE = 8f
        private const val RETURN_SPEED = 0.1
        private const val RETURN_AFTER_MS = 200L

        /** [EntityPlayer.hurtTime] part de 10 et baisse d'un point par tick. */
        private const val JUST_HURT = 8

        /** Assez tôt pour que l'hameçon parte du mauvais côté, assez tard pour que l'adversaire ne le voie pas. */
        private const val TURN_BEFORE_MS = 200L
        private const val TURNING_ANGLE = 38.0
        private const val TURNING_LOOK_ANGLE = 45.0
        private const val TURN_LOOK_BEFORE_MS = 300L
        private const val AIM_DISTANCE = 99f
        private const val CLOSE_DISTANCE = 0f
        private const val BACKING_SPEED = 0.05
        private const val STEADY_ANGLE = 35.0

        private const val JUMP_ANGLE = 25f
        private val DETOURS = listOf(0.0, 30.0, -30.0, 60.0, -60.0, 90.0, -90.0)

        private const val SMOOTHING = 0.1
        private const val LOOK_AHEAD_TICKS = 10.0

        /** Chemin fait par le bot pendant ce temps. */
        private const val REACH = 3.4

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
