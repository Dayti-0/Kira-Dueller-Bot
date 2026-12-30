package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.Extensions.yaw
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.potion.Potion
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Se soigne ou se renforce avec des potions jetables, sans s'arrêter de courir.
 *
 * Le bot tourne le dos à l'adversaire et jette la potion juste devant ses pas, voir [SplashThrow] : elle éclate sur
 * lui, et loin de l'adversaire, qu'elle aiderait aussi.
 *
 * @param effects ce que doit faire la potion
 */
class SplashHealing(private vararg val effects: Potion = arrayOf(Potion.heal)) {

    private val gesture = Script()
    private var thrownAt = 0L
    private var landsAt = 0L
    private var next = SplashThrow.best(0.0, 0.0)

    /** Vrai pendant le geste : la stratégie ne doit toucher ni au regard, ni à la main, ni aux déplacements. */
    val isActive: Boolean
        get() = gesture.isRunning

    /** Une potion vient de partir : la vie va remonter d'ici un instant. */
    val isHealing: Boolean
        get() = Clock.now() - thrownAt < ARRIVAL_MS

    fun has(): Boolean = findPotion() >= 0

    /** Nombre de ces potions dans la barre. */
    fun count(): Int = Potions.count(Inventory.HOTBAR, *effects)

    /** Jette [count] potions d'affilée, s'il y en a assez. */
    fun start(player: EntityPlayer, opponent: EntityPlayer, count: Int) = gesture.run {
        val direction = wayOut(player, opponent)
        Mouse.stopClicking()
        Mouse.releaseRight()
        Strafe.stop()
        Movement.stopBackward()
        Movement.stopJumping()
        Movement.startForward()
        Movement.startSprinting()
        Aim.heldYaw = direction.yaw
        for (i in 1..count) {
            if (!Inventory.selectSlot(findPotion())) break
            waitUntil(MAX_TURN_MS) { aim(player, direction) <= AIM_TOLERANCE && isSteady(player) }
            // Le jeu impose un délai entre deux clics droits : tenir le bouton jusqu'à ce que la potion parte
            val before = count()
            Mouse.rightClick(MAX_CLICK_MS)
            if (!waitUntil(MAX_CLICK_MS) { count() < before }) break
            Mouse.releaseRight()
            thrownAt = Clock.now()
            landsAt = Clock.now() + next.ticks * 50L + LANDING_MARGIN_MS
        }
        Aim.heldPitch = null
        Inventory.select("sword")
        yield(landsAt - Clock.now())
        Aim.heldYaw = null
        Inventory.select("sword")
    }

    /** Vise ses propres pas. Renvoie l'écart entre le regard et le bon lancer, en degrés. */
    private fun aim(player: EntityPlayer, direction: Vec3): Float {
        val speed = player.getVelocity().dotProduct(direction).coerceAtLeast(0.0)
        val height = (player.posY - WorldUtils.groundBelow(player)).coerceIn(0.0, MAX_HEIGHT)
        val pace = RUN * (1 + 0.2 * ((player.getActivePotionEffect(Potion.moveSpeed)?.amplifier ?: -1) + 1))
        next = SplashThrow.best(speed, pace, height, if (player.onGround) 0.0 else player.motionY)
        Aim.heldPitch = next.pitch
        return hypot(MathHelper.wrapAngleTo180_float(direction.yaw - player.rotationYaw), next.pitch - player.rotationPitch)
    }

    /** Projeté en l'air par un coup, le bot irait plus loin que la potion : elle part quand il retombe. */
    private fun isSteady(player: EntityPlayer): Boolean = player.onGround || player.motionY < 0

    /** Dos à l'adversaire, sauf s'il y a un mur : là où il y a de la place, en se détournant le moins possible. */
    private fun wayOut(player: EntityPlayer, opponent: EntityPlayer): Vec3 {
        val away = Vec3(player.posX - opponent.posX, 0.0, player.posZ - opponent.posZ).normalize()
        if (EntityUtils.getDistanceNoY(player, opponent) > FAR) return away.rotateLeft(180.0)
        return ANGLES.maxByOrNull { WorldUtils.roomTowards(player, away.rotateLeft(it), ROOM) - abs(it) / DEGREES_PER_BLOCK }!!
            .let { away.rotateLeft(it) }
    }

    private fun findPotion(): Int = Potions.find(*effects, splash = true)

    private companion object {
        /** Vitesse de course au sol, en blocs par tick. */
        const val RUN = 0.28

        /** L'adversaire est si loin que la potion ne peut pas le soigner : autant continuer vers lui. */
        const val FAR = 11f

        /** Place cherchée devant soi, en blocs, et détour qu'un bloc de plus justifie. */
        const val ROOM = 10
        const val DEGREES_PER_BLOCK = 15.0
        val ANGLES = listOf(0.0, 30.0, -30.0, 60.0, -60.0, 90.0, -90.0, 120.0, -120.0)

        const val AIM_TOLERANCE = 14f
        const val MAX_TURN_MS = 550
        const val MAX_CLICK_MS = 350
        const val MAX_HEIGHT = 3.0

        /** Chute de la potion, et réponse du serveur. */
        const val ARRIVAL_MS = 450L
        const val LANDING_MARGIN_MS = 50L
    }
}
