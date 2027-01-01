package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.FireAvoidance
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.RandomUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.Vec3

/**
 * Tire à l'arc en sautant de côté, là où l'adversaire a aussi une épée.
 *
 * Bander l'arc ralentit cinq fois, sauf en l'air, où l'élan reste : tirer sans s'être élancé d'abord laisse presque sur place.
 *
 * Le saut retarde la flèche : face à un adversaire qui accourt sans arc, il ne vaut le coup que de loin.
 *
 * @param calmDistance à partir de quelle distance il saute face à un adversaire qui n'a pas sorti son arc
 */
class SideShot(private val bow: BowShooter, private val watch: OpponentWatch, private val calmDistance: Float = CALM_DISTANCE) {

    private val dash = Dash()
    private var side = Side.random()
    private var shoot: () -> Unit = {}

    /** L'arc en cours se bande pendant un saut de côté. */
    private var isSideways = false

    /** Il s'élance, et bandera son arc en l'air : la stratégie ne doit toucher ni au regard, ni à la main, ni aux déplacements. */
    val isActive: Boolean
        get() = dash.isActive

    /** S'élance puis tire, ou tire tout de suite s'il n'a pas la place ou si l'adversaire est trop près. */
    fun start(player: EntityPlayer, opponent: EntityPlayer, distance: Float, shoot: () -> Unit) {
        val from = if (watch.usedBowWithin(ARCHER_MS)) ARCHER_DISTANCE else calmDistance
        val way = if (distance >= from) way(player, opponent) else null
        isSideways = way != null
        if (way == null) return shoot()
        this.shoot = shoot
        dash.start(player, way)
    }

    /** À appeler à chaque passage, avant les autres gestes. Vrai tant qu'il s'élance. */
    fun tick(player: EntityPlayer): Boolean {
        if (!dash.isActive) return false
        val isInAir = dash.hasTakenOff && !player.onGround
        if (!isInAir && !dash.hasLanded(player)) {
            dash.tick(player)
            return true
        }
        dash.stop()
        shoot()
        return true
    }

    /** Tant que l'arc se bande, continue du même côté. Vrai si la stratégie ne doit pas choisir ses pas. */
    fun keepsSide(): Boolean {
        if (!bow.isDrawing) isSideways = false
        if (isSideways) Strafe.towards(side)
        return isSideways
    }

    fun stop() {
        dash.stop()
        isSideways = false
    }

    /** De côté, un peu vers l'adversaire, ou null si rien n'est libre. */
    private fun way(player: EntityPlayer, opponent: EntityPlayer): Vec3? {
        if (FireAvoidance.isLavaNear(player)) return null
        if (RandomUtils.randomBool()) side = side.opposite
        val towards = Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).normalize()
        val angle = RandomUtils.randomDoubleInRange(MIN_ANGLE, MAX_ANGLE)
        for (choice in listOf(side, side.opposite)) {
            val direction = towards.rotateLeft(if (choice == Side.LEFT) angle else -angle)
            if (!Dash.hasRoom(player, direction)) continue
            side = choice
            return direction
        }
        return null
    }

    companion object {
        /** Face à un archer. De plus près, l'adversaire profiterait du regard tourné. */
        const val ARCHER_DISTANCE = 10f

        /** Face à un adversaire sans arc. Plus près, le saut ne fait que retarder la flèche. */
        const val CALM_DISTANCE = 20f
        private const val ARCHER_MS = 3000L
        private const val MIN_ANGLE = 65.0
        private const val MAX_ANGLE = 90.0
    }
}
