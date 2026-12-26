package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.utils.Clock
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

    private var contactAt = 0L
    private var closest = 0f
    private var closestAt = 0L

    private var side = Side.random()
    private var turnAt = 0L

    /** L'adversaire garde ses distances depuis un moment. Reste vrai jusqu'au prochain contact. */
    var isKeptAway = false
        private set

    /** La poursuite tient le regard et les touches de déplacement. */
    var isRunning = false
        private set

    /** À appeler à chaque passage, avant [tick]. */
    fun observe(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        if (center == null) center = Vec3((player.posX + opponent.posX) / 2, 0.0, (player.posZ + opponent.posZ) / 2)
        velocity = velocity.scale(1 - SMOOTHING).add(opponent.getVelocity().scale(SMOOTHING))
        val hasCast = hooks.update(opponent.fishEntity, player.hurtTime >= JUST_HURT, isRunning)
        if (hasCast) turnAt = hooks.nextCastAt - TURN_BEFORE_MS + RandomUtils.randomIntInRange(-25, 25)

        val now = Clock.now()
        if (distance < CONTACT_DISTANCE || contactAt == 0L) {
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
        val patience = if (hooks.isActive) PATIENCE_ROD_MS else PATIENCE_MS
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
        val isUnderHooks = hooks.isActive && distance < HOOK_RANGE
        val towards = cutOff(player, opponent)
        val direction = if (isUnderHooks) zigzag(player, towards) else around(player, towards)
        Aim.heldYaw = direction.yaw
        Movement.startForward()
        Movement.startSprinting()
        Strafe.stop()
        // Courir en sautant va plus vite, mais on ne change plus de direction une fois en l'air
        val isAligned = abs(MathHelper.wrapAngleTo180_float(direction.yaw - player.rotationYaw)) < JUMP_ANGLE
        if (isAligned && !hooks.isActive) Movement.startJumping() else Movement.stopJumping()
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
    private fun zigzag(player: EntityPlayer, towards: Vec3): Vec3 {
        val now = Clock.now()
        if (now >= turnAt) {
            if (hooks.shouldTurn) side = side.opposite
            turnAt = now + RandomUtils.randomIntInRange(350, 500)
        }
        val angle = if (hooks.shouldTurn) TURNING_ANGLE else STEADY_ANGLE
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

        private const val HOOK_RANGE = 10f

        /** [EntityPlayer.hurtTime] part de 10 et baisse d'un point par tick. */
        private const val JUST_HURT = 8

        /** Assez tôt pour que l'hameçon parte du mauvais côté, assez tard pour que l'adversaire ne le voie pas. */
        private const val TURN_BEFORE_MS = 300L
        private const val TURNING_ANGLE = 45.0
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
