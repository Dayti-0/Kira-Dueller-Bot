package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.bot.tuning.ArrowShot
import best.spaghetcodes.kira.bot.tuning.BowCorrection
import best.spaghetcodes.kira.bot.tuning.Learning
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.RandomUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MathHelper
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot

/** Oriente le regard vers l'adversaire, en tournant progressivement. */
object Aim {

    private var tracking = false

    /** Projectile qui va partir : le regard vise là où sera l'adversaire quand il arrivera. */
    var projectile: Projectile? = null
        set(value) {
            if (value === field) return
            field = value
            error = Float.MAX_VALUE
            settledFor = 0
            fullTurn.cancel()
            wantsFullTurn = false
        }

    /** Angle qui sépare encore le regard du point visé, en degrés. */
    var error = Float.MAX_VALUE
        private set

    /** Passages d'affilée avec le regard sur le point visé. */
    private var settledFor = 0

    /** Le regard est en place depuis un tick entier : le serveur l'a vu tourné de ce côté. */
    val isSettled: Boolean
        get() = settledFor >= PASSES_PER_TICK

    /** Durée du vol de [projectile] jusqu'à l'adversaire, en millisecondes. */
    var flightMs = 0
        private set

    private var arrowAim: ArrowShot? = null

    /** De quoi la dernière flèche tirée a été visée : un nouvel objet pour chaque flèche. */
    var lastArrow: ArrowShot? = null
        private set

    private val feetHeight = AverageHeight()
    private val slowTurn = SlowTurn()
    private val fullTurn = FullTurn()
    private var wantsFullTurn = false
    private var pace = FullTurn.Pace.CALM

    /**
     * Là où le bot regarderait sans le tour complet qu'il fait en courant, ou null hors d'un tel tour. Celui qu'il fait
     * en bandant son arc ne compte pas.
     */
    var courseWhileTurning: Float? = null
        private set

    /** Hauteur du regard imposée, en degrés (0 à l'horizontale, 90 vers le sol), le temps de jeter une potion. */
    var heldPitch: Float? = null

    /** Comme [heldPitch], mais pour un salut : le regard y va vite, même de loin, et tout autre geste passe avant. */
    var nodPitch: Float? = null

    /** Lancer imposé, à la place de celui calculé pour [projectile] : il passe par-dessus un bloc que le regard ne voit pas. */
    var heldShot: Projectile.Shot? = null

    /** Cap imposé, comme l'angle de Minecraft : le temps de courir ailleurs que vers l'adversaire. */
    var heldYaw: Float? = null

    /** Le regard doit être en place tout de suite, même si l'adversaire est loin : le temps de poser un bloc. */
    var isHurried = false

    /** Le regard monte et descend aussi vite qu'il tourne : le temps de se rattraper d'une chute. */
    var isPitchHurried = false

    /** Tourne le dos à l'adversaire et garde ce cap. */
    var isFleeing = false
        set(value) {
            field = value
            fleeRotation = null
        }

    private var fleeRotation: FloatArray? = null

    fun start() {
        tracking = true
    }

    fun stop() {
        tracking = false
    }

    /**
     * Fait un tour complet. Au rythme [FullTurn.Pace.CALM], c'est avant de viser avec [projectile], à condition que
     * l'adversaire soit assez loin. Aux autres, celui qui le demande a déjà vérifié que c'était le moment.
     */
    fun turnAround(pace: FullTurn.Pace = FullTurn.Pace.CALM) {
        wantsFullTurn = true
        this.pace = pace
    }

    /** À appeler quand le bot lâche la corde : cette flèche-là servira à corriger les suivantes. */
    fun arrowShot() {
        lastArrow = arrowAim
    }

    /** Remet la visée à zéro entre deux parties. */
    fun reset() {
        tracking = false
        projectile = null
        fullTurn.cancel()
        wantsFullTurn = false
        courseWhileTurning = null
        arrowAim = null
        lastArrow = null
        feetHeight.clear()
        slowTurn.reset()
        heldPitch = null
        nodPitch = null
        heldShot = null
        heldYaw = null
        isHurried = false
        isPitchHurried = false
        isFleeing = false
    }

    /** Appelé à chaque demi-tick. */
    fun tick(player: EntityPlayer, target: EntityPlayer?) {
        courseWhileTurning = null
        if (!tracking || target == null) return slowTurn.reset()
        feetHeight.add(target.posY)
        slowTurn.see(target.posX, target.posZ)
        val settings = Kira.settings
        val distance = EntityUtils.getDistanceNoY(player, target)
        if (distance > settings.maxDistanceLook) return

        val wanted = wantedRotation(player, target)

        val noise = settings.lookRand.toDouble()
        val yaw = ((wanted[0] - player.rotationYaw) + RandomUtils.randomDoubleInRange(-noise, noise)).toFloat()
        val pitch = ((wanted[1] - player.rotationPitch) + RandomUtils.randomDoubleInRange(-noise, noise)).toFloat()

        val slowdown = when {
            isHurried || distance <= 10f || abs(yaw) > LARGE_TURN -> 1.0f
            distance <= 20f -> 0.6f
            distance <= 30f -> 0.4f
            else -> 0.2f
        }
        val usualYaw = settings.lookSpeedHorizontal * slowdown
        // Un cap imposé sert à courir ou à esquiver : il n'attend pas
        if (heldYaw != null || isFleeing) slowTurn.cancel()
        val maxYaw = slowTurn.limit(yaw)?.coerceAtMost(usualYaw) ?: usualYaw
        val nod = nodPitch?.takeIf { heldPitch == null }
        val pitchSpeed = if (isPitchHurried) maxOf(settings.lookSpeedVertical, settings.lookSpeedHorizontal) else settings.lookSpeedVertical
        val maxPitch = if (nod == null) pitchSpeed * slowdown else NOD_SPEED
        player.rotationYaw += showOff(yaw, distance) ?: yaw.coerceIn(-maxYaw, maxYaw)
        if (fullTurn.isActive && pace != FullTurn.Pace.CALM) courseWhileTurning = wanted[0]
        player.rotationPitch += pitch.coerceIn(-maxPitch, maxPitch)
        error = hypot(wanted[0] - player.rotationYaw, wanted[1] - player.rotationPitch)
        settledFor = if (error <= SETTLED_ERROR) settledFor + 1 else 0
    }

    /** De combien tourner pour le tour complet demandé par [turnAround], ou null s'il n'y en a pas. */
    private fun showOff(gap: Float, distance: Float): Float? {
        val isBusy = if (pace == FullTurn.Pace.CALM) heldYaw != null || distance < FULL_TURN_DISTANCE
        else heldPitch != null || nodPitch != null || Movement.isDashing
        if (isBusy || isFleeing) {
            fullTurn.cancel()
            wantsFullTurn = false
        }
        if (wantsFullTurn && (pace != FullTurn.Pace.CALM || distance >= FULL_TURN_START_DISTANCE)) fullTurn.start(gap, pace)
        wantsFullTurn = false
        return fullTurn.step(gap)
    }

    private fun wantedRotation(player: EntityPlayer, target: EntityPlayer): FloatArray {
        val lead = projectile.takeUnless { isFleeing }?.let { leadRotation(player, target, it) }
        var rotation = lead ?: rotationTo(player, target)
        if (isFleeing) {
            rotation = fleeRotation ?: rotation.also {
                it[0] += 180 + RandomUtils.randomDoubleInRange(-5.0, 5.0).toFloat()
                fleeRotation = it
            }
        }
        (heldPitch ?: nodPitch)?.let { rotation[1] = it }
        heldYaw?.let { rotation[0] = player.rotationYaw + MathHelper.wrapAngleTo180_float(it - player.rotationYaw) }
        return rotation
    }

    /**
     * Yaw et pitch à prendre pour regarder [target].
     *
     * De loin, quand le viseur est déjà à moins de 6°, renvoie l'orientation actuelle : inutile de trembler
     * autour de la cible. À portée d'échange, 6° suffisent à frapper à côté.
     */
    fun rotationTo(player: EntityPlayer, target: EntityPlayer): FloatArray {
        val point = hitboxPoint(player, target)

        val dx = point[0] - player.posX
        val dy = point[1] - (player.posY + player.getEyeHeight())
        val dz = point[2] - player.posZ
        val distance = MathHelper.sqrt_double(dx * dx + dz * dz).toDouble()
        val yaw = (atan2(dz, dx) * 180.0 / Math.PI).toFloat() - 90.0f
        val pitch = (-(atan2(dy, distance) * 180.0 / Math.PI)).toFloat()

        val onTarget = EntityUtils.crossHairDistance(yaw, pitch, player) <= if (distance > CLOSE) FAR_TOLERANCE else CLOSE_TOLERANCE
        if (onTarget && heldPitch == null) return floatArrayOf(player.rotationYaw, player.rotationPitch)

        return floatArrayOf(
            player.rotationYaw + MathHelper.wrapAngleTo180_float(yaw - player.rotationYaw),
            player.rotationPitch + MathHelper.wrapAngleTo180_float(pitch - player.rotationPitch)
        )
    }

    /**
     * Le point du corps le plus proche, à une hauteur qui dépend de la différence de niveau. Pas tout au bord, d'où
     * le moindre écart ferait sortir le viseur, et là où l'adversaire sera au prochain tick : le clic part après lui.
     */
    private fun hitboxPoint(player: EntityPlayer, target: EntityPlayer): DoubleArray {
        val headHeight = target.posY + target.eyeHeight
        val y = when {
            !player.onGround -> headHeight
            abs(target.posY - player.posY) > player.eyeHeight -> target.posY + target.eyeHeight / 2f
            player.posY - target.posY > 0.3 -> headHeight
            else -> player.posY + player.eyeHeight
        }
        val body = target.entityBoundingBox.contract(EDGE, 0.0, EDGE)
        val (x, z) = nearestOnOutline(body, player.posX, player.posZ)
        val step = target.getVelocity()
        // Après une téléportation, ce n'est pas une course : rien à anticiper
        if (hypot(step.xCoord, step.zCoord) > FASTEST_RUN) return doubleArrayOf(x, y, z)
        return doubleArrayOf(x + step.xCoord, y, z + step.zCoord)
    }

    private fun nearestOnOutline(box: AxisAlignedBB, x: Double, z: Double): Pair<Double, Double> {
        val nearX = x.coerceIn(box.minX, box.maxX)
        val nearZ = z.coerceIn(box.minZ, box.maxZ)
        if (nearX != x || nearZ != z) return nearX to nearZ

        // Les deux joueurs se chevauchent : on vise le côté le plus proche
        val sideX = if (x - box.minX < box.maxX - x) box.minX else box.maxX
        val sideZ = if (z - box.minZ < box.maxZ - z) box.minZ else box.maxZ
        return if (abs(x - sideX) < abs(z - sideZ)) sideX to z else x to sideZ
    }

    /**
     * Orientation pour que [projectile] rencontre [target], d'après sa vitesse actuelle. Null s'il
     * est hors de portée.
     */
    private fun leadRotation(player: EntityPlayer, target: EntityPlayer, projectile: Projectile): FloatArray? {
        val velocity = target.getVelocity()
        // Celui qui saute aura monté ou redescendu quand l'hameçon arrivera : viser entre sa place et sa hauteur moyenne
        val hitHeight = if (projectile.isArrow) feetHeight.average + ArrowFlight.BODY_CENTER
        else (target.posY + feetHeight.average) / 2 + HIT_HEIGHT
        val height = hitHeight - (player.posY + player.getEyeHeight() - LAUNCH_DROP)
        // Le délai des flèches fait partie de ce que le bot apprend en tirant
        // Celui qui vient d'être touché est projeté : cette vitesse-là ne dure pas
        val delay = if (projectile.isArrow || target.hurtTime > 0) SIGHT_DELAY_TICKS
        else SMOOTHING_TICKS + DELAY_SHARE * Bot.serverDelayMs / 50
        var correction = BowCorrection.NONE
        var ticks = 0.0
        var distance = 0.0
        var rotation: FloatArray? = null
        // La durée du vol dépend du point visé, et le point visé de la durée du vol
        repeat(3) {
            val lead = ticks + delay + correction.lead
            val dx = target.posX + velocity.xCoord * lead - player.posX
            val dz = target.posZ + velocity.zCoord * lead - player.posZ
            distance = hypot(dx, dz)
            if (projectile.isArrow && Kira.settings.enableTuner) correction = Learning.bow.at(distance)
            val shot = heldShot ?: projectile.aimAt(distance, height + correction.height) ?: return null
            ticks = shot.ticks
            flightMs = (ticks * 50).toInt()
            val offset = asin((LAUNCH_SIDE / distance).coerceAtMost(1.0))
            val yaw = Math.toDegrees(atan2(dz, dx) - offset).toFloat() - 90.0f
            rotation = floatArrayOf(
                player.rotationYaw + MathHelper.wrapAngleTo180_float(yaw - player.rotationYaw), shot.pitch
            )
        }
        if (projectile.isArrow) arrowAim = ArrowShot(distance, correction, velocity.xCoord, velocity.zCoord)
        return rotation
    }

    /**
     * Hauteur moyenne des pieds de l'adversaire sur la durée d'un saut. Impossible de savoir où il en sera de
     * son saut quand la flèche arrivera : viser au milieu le touche presque toujours.
     */
    private class AverageHeight {
        private val heights = DoubleArray(JUMP_HALF_TICKS)
        private var count = 0

        val average: Double
            get() = heights.take(count).average()

        fun add(y: Double) {
            if (count < heights.size) {
                heights[count++] = y
            } else {
                heights.copyInto(heights, 0, 1)
                heights[heights.lastIndex] = y
            }
        }

        fun clear() {
            count = 0
        }

        private companion object {
            /** Un saut sur place dure douze ticks. */
            const val JUMP_HALF_TICKS = 24
        }
    }

    /** [tick] est appelé au début et à la fin de chaque tick. */
    private const val PASSES_PER_TICK = 2

    /** À six blocs, un demi-bloc : la largeur d'un joueur en laisse un peu plus. */
    private const val SETTLED_ERROR = 4f

    /** Au-delà, il ne s'agit plus de suivre l'adversaire mais de se retourner : autant le faire vite. */
    private const val LARGE_TURN = 30f

    /** En degrés par demi-tick : baisser la tête prend un cinquième de seconde. */
    private const val NOD_SPEED = 7f

    /** De plus près, ne plus voir l'adversaire pendant une demi-seconde serait risqué. */
    private const val FULL_TURN_DISTANCE = 15f

    /** Pour commencer un tour à l'arc : l'adversaire a le temps de se rapprocher avant la fin. */
    private const val FULL_TURN_START_DISTANCE = 25f

    /** Jusqu'à cette distance, le regard suit l'adversaire de près. Écarts tolérés, en degrés. */
    private const val CLOSE = 6.0
    private const val CLOSE_TOLERANCE = 1f
    private const val FAR_TOLERANCE = 6f

    /** Marge gardée à l'intérieur du corps, large de 60 cm. */
    private const val EDGE = 0.15

    /** En blocs par tick, bien plus qu'un joueur qui court et saute avec une potion de vitesse. */
    private const val FASTEST_RUN = 1.2

    /** L'adversaire est affiché en retard : trois ticks pour lisser ses déplacements, et un de latence. */
    private const val SIGHT_DELAY_TICKS = 4.0
    private const val SMOOTHING_TICKS = 3.0

    /** Part du délai mesuré à prévoir pour la canne : tout prévoir raterait celui qui change souvent de direction. */
    private const val DELAY_SHARE = 0.5

    /** Hauteur visée au-dessus des pieds avec la canne ou une perle. */
    private const val HIT_HEIGHT = 0.75

    /** Un projectile part 10 cm sous les yeux, et 16 cm à droite. */
    const val LAUNCH_DROP = 0.1
    private const val LAUNCH_SIDE = 0.16
}
