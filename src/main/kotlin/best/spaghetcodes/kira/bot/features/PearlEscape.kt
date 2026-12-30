package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.pause
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.Extensions.yaw
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.Vec3

/**
 * S'éloigne d'un coup avec une perle, lancée là où il y a le plus de place, plutôt dos à l'adversaire.
 *
 * Sur le serveur, une perle ne blesse pas : elle sert donc même presque mort.
 *
 * @param weapon ce que le bot reprend en main ensuite
 * @param minRoom place qu'il faut devant soi, en blocs : avec moins, il ne gagnerait pas assez de terrain
 */
class PearlEscape(private val weapon: String, private val minRoom: Double) {

    private val gesture = Script()
    private var retryAt = 0L

    /** Vrai pendant le lancer : la stratégie ne doit toucher ni au regard, ni à la main, ni aux déplacements. */
    val isActive: Boolean
        get() = gesture.isRunning

    /** Direction où lancer la perle, ou rien si le bot n'en a pas ou n'a pas la place. */
    fun findWay(player: EntityPlayer, opponent: EntityPlayer): Vec3? {
        if (isActive || Clock.now() < retryAt || !Inventory.has("pearl")) return null
        retryAt = Clock.now() + RETRY_MS
        val away = Vec3(player.posX - opponent.posX, 0.0, player.posZ - opponent.posZ).normalize()
        return widest(player, away, BEHIND) ?: widest(player, away, PAST_HIM)
    }

    private fun widest(player: EntityPlayer, away: Vec3, angles: List<Double>): Vec3? = angles.map { away.rotateLeft(it) }
        .map { it to WorldUtils.roomTowards(player, it, RANGE) }
        .filter { (_, room) -> room >= minRoom }
        .maxByOrNull { (_, room) -> room }?.first

    fun start(direction: Vec3) = gesture.run {
        Inventory.select("pearl")
        Aim.heldYaw = direction.yaw
        Aim.heldPitch = -RandomUtils.randomIntInRange(PITCH).toFloat()
        Movement.startForward()
        yield(TURN_MS)
        waitUntil(MAX_TURN_MS) { Aim.error <= AIM_TOLERANCE }
        Mouse.rightClick(RandomUtils.randomIntInRange(95, 125))
        pause(150..220)
        Aim.heldYaw = null
        Aim.heldPitch = null
        Movement.stopForward()
        Inventory.select(weapon)
    }

    private companion object {
        /** Angles comptés dos à l'adversaire. Dos au mur, la perle passe à côté de lui. */
        val BEHIND = listOf(0.0, 30.0, -30.0, 60.0, -60.0, 90.0, -90.0)
        val PAST_HIM = listOf(120.0, -120.0, 150.0, -150.0)

        /** Portée d'une perle, en blocs. */
        const val RANGE = 30

        /** À peine vers le haut : lancée plus haut, elle vole plus longtemps et tombe trop loin pour tirer. */
        val PITCH = 6..11
        const val AIM_TOLERANCE = 8f
        const val TURN_MS = 50L
        const val MAX_TURN_MS = 700
        const val RETRY_MS = 500L
    }
}
