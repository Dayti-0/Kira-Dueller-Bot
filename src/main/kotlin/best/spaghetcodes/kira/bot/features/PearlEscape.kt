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

/** S'éloigne d'un coup avec une perle, lancée là où il y a le plus de place, plutôt dos à l'adversaire. */
class PearlEscape {

    private val gesture = Script()
    private var retryAt = 0L

    /** Vrai pendant le lancer : la stratégie ne doit toucher ni au regard, ni à la main, ni aux déplacements. */
    val isActive: Boolean
        get() = gesture.isRunning

    /** Direction où lancer la perle, ou rien si le bot n'en a pas, est trop blessé ou n'a pas la place. */
    fun findWay(player: EntityPlayer, opponent: EntityPlayer): Vec3? {
        if (isActive || Clock.now() < retryAt || player.health < MIN_HEALTH || !Inventory.has("pearl")) return null
        retryAt = Clock.now() + RETRY_MS
        val away = Vec3(player.posX - opponent.posX, 0.0, player.posZ - opponent.posZ).normalize()
        return widest(player, away, BEHIND) ?: widest(player, away, PAST_HIM)
    }

    private fun widest(player: EntityPlayer, away: Vec3, angles: List<Double>): Vec3? = angles.map { away.rotateLeft(it) }
        .map { it to WorldUtils.roomTowards(player, it, RANGE) }
        .filter { (_, room) -> room >= MIN_ROOM }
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
        Inventory.select("bow")
    }

    private companion object {
        /** Une perle coûte 5 points de vie : blessé, le bot n'aurait plus de quoi profiter de la distance gagnée. */
        const val MIN_HEALTH = 10f

        /** Angles comptés dos à l'adversaire. Dos au mur, la perle passe à côté de lui. */
        val BEHIND = listOf(0.0, 30.0, -30.0, 60.0, -60.0, 90.0, -90.0)
        val PAST_HIM = listOf(120.0, -120.0, 150.0, -150.0)

        /** Portée d'une perle, en blocs, et place en dessous de laquelle elle ne ferait pas gagner assez de terrain. */
        const val RANGE = 30
        const val MIN_ROOM = 20.0

        /** À peine vers le haut : lancée plus haut, elle vole plus longtemps et tombe trop loin pour tirer. */
        val PITCH = 6..11
        const val AIM_TOLERANCE = 8f
        const val TURN_MS = 50L
        const val MAX_TURN_MS = 700
        const val RETRY_MS = 500L
    }
}
