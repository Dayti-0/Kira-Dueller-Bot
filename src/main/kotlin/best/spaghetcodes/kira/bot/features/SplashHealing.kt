package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.Extensions.yaw
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemStack
import net.minecraft.potion.Potion
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Se soigne ou se renforce avec des potions jetables, sans s'arrêter de courir.
 *
 * Le bot tourne le dos à l'adversaire, jette la potion devant lui et court ou saute dedans, voir [SplashThrow] : il la
 * reçoit en entier, et loin de l'adversaire, qu'elle aiderait aussi.
 *
 * @param effects ce que doit faire la potion
 * @param isHasty jette dès que le regard est à peu près posé, sans saut ni détour : la potion rend un peu moins, mais le bot
 * tourne moins longtemps le dos. Avec les trois ou quatre petites potions d'un kit de Blitz, c'est ce qui compte le plus
 * @param far à partir de cette distance, l'adversaire n'arriverait pas à temps pour profiter de la potion : autant continuer vers lui
 * @param accepts laisse de côté les potions dont le bot ne veut pas maintenant, même si elles ont l'un de ces effets
 */
class SplashHealing(
    private vararg val effects: Potion = arrayOf(Potion.heal), private val isHasty: Boolean = false, private val far: Float = FAR,
    private val accepts: (ItemStack) -> Boolean = { true }
) {

    private val gesture = Script()
    private var thrownAt = 0L
    private var landsAt = 0L

    /** Le lancer que donnerait son regard actuel, calculé une fois par tick : la boucle passe bien plus souvent. */
    private var next = SplashThrow.best(SplashThrow.Run(0.0, 0.0))
    private var isReady = false
    private var seenTick = -1

    /** Vrai pendant le geste : la stratégie ne doit toucher ni au regard, ni à la main, ni aux déplacements. */
    val isActive: Boolean
        get() = gesture.isRunning

    /** Une potion vient de partir : la vie va remonter d'ici un instant. */
    val isHealing: Boolean
        get() = Clock.now() - thrownAt < ARRIVAL_MS + if (isHasty) Bot.serverDelayMs else 0

    fun has(): Boolean = findPotion() >= 0

    /** Nombre de ces potions dans la barre. */
    fun count(): Int = Potions.count(Inventory.HOTBAR, *effects, accepts = accepts)

    /** Jette [count] potions d'affilée, s'il y en a assez. [opponent] est null s'il n'est pas encore visible : le bot jette alors droit devant lui. */
    fun start(player: EntityPlayer, opponent: EntityPlayer?, count: Int) = gesture.run {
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
            seenTick = -1
            waitUntil(MAX_TURN_MS) { isReady(player, opponent, direction) && Clock.now() - thrownAt >= CLICK_GAP_MS }
            // Tourner encore l'éloignerait de sa potion
            if (!isHasty) Aim.heldYaw = player.prevRotationYaw
            // Le jeu impose un délai entre deux clics droits : tenir le bouton jusqu'à ce que la potion parte
            val before = count()
            Mouse.rightClick(MAX_CLICK_MS)
            if (next.isJumping) Movement.singleJump(JUMP_MS)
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

    private fun isReady(player: EntityPlayer, opponent: EntityPlayer?, direction: Vec3): Boolean {
        if (player.ticksExisted != seenTick) {
            seenTick = player.ticksExisted
            isReady = aim(player, opponent, direction) && isSteady(player)
        }
        return isReady
    }

    /** Vise le meilleur lancer. Vrai quand celui que donnerait le regard actuel le vaut presque. */
    private fun aim(player: EntityPlayer, opponent: EntityPlayer?, direction: Vec3): Boolean {
        val (way, best) = (if (isHasty) listOf(0.0) else TURNS).map { direction.rotateLeft(it) }.filter { WorldUtils.hasRoom(player, it, STEPS) }.ifEmpty { listOf(direction) }
            .map { it to SplashThrow.best(run(player, it), mayJump = !isHasty) }
            .maxByOrNull { (_, thrown) -> thrown.worth }!!
        Aim.heldYaw = way.yaw
        Aim.heldPitch = best.pitch
        if (isHasty) {
            next = best
            return hypot(MathHelper.wrapAngleTo180_float(way.yaw - player.rotationYaw), best.pitch - player.rotationPitch) <= HASTY_TOLERANCE
        }
        // Le serveur jettera avec le dernier regard qu'il a reçu : celui d'avant le demi-tick en cours
        val turned = Math.toRadians(player.prevRotationYaw.toDouble())
        val look = Vec3(-sin(turned), 0.0, cos(turned))
        next = SplashThrow.at(player.prevRotationPitch, run(player, look))
        val away = opponent?.let { Vec3(player.posX - it.posX, 0.0, player.posZ - it.posZ) }?.takeIf { it.lengthVector() <= far }
        // De loin, rien ne presse : autant attendre le lancer qui la donne en entier
        return if (away == null) next.share >= best.share - MISSED_SHARE_AFAR
        else look.dotProduct(away) > 0 && next.share >= best.share - MISSED_SHARE
    }

    /** Sa course, vue par quelqu'un qui regarde dans cette direction. */
    private fun run(player: EntityPlayer, direction: Vec3): SplashThrow.Run {
        val velocity = player.getVelocity()
        val height = (player.posY - WorldUtils.groundBelow(player)).coerceIn(0.0, MAX_HEIGHT)
        val pace = RUN * (1 + 0.2 * ((player.getActivePotionEffect(Potion.moveSpeed)?.amplifier ?: -1) + 1))
        return SplashThrow.Run(velocity.dotProduct(direction), pace, height, if (player.onGround) 0.0 else player.motionY,
            velocity.dotProduct(direction.rotateLeft(-90.0)))
    }

    /** Projeté en l'air par un coup, le bot irait plus loin que la potion : elle part quand il retombe. */
    private fun isSteady(player: EntityPlayer): Boolean = player.onGround || player.motionY < 0

    /** Dos à l'adversaire, sauf s'il y a un mur : là où il y a de la place, en se détournant le moins possible. */
    private fun wayOut(player: EntityPlayer, opponent: EntityPlayer?): Vec3 {
        if (opponent == null) return Math.toRadians(player.rotationYaw.toDouble()).let { Vec3(-sin(it), 0.0, cos(it)) }
        val away = Vec3(player.posX - opponent.posX, 0.0, player.posZ - opponent.posZ).normalize()
        if (EntityUtils.getDistanceNoY(player, opponent) > far) return away.rotateLeft(180.0)
        return ANGLES.maxByOrNull { WorldUtils.roomTowards(player, away.rotateLeft(it), ROOM) - abs(it) / DEGREES_PER_BLOCK }!!
            .let { away.rotateLeft(it) }
    }

    private fun findPotion(): Int = Potions.find(*effects, splash = true, accepts = accepts)

    private companion object {
        /** Vitesse de course au sol, en blocs par tick. */
        const val RUN = 0.28

        /** L'adversaire est si loin que la potion ne peut pas le soigner : autant continuer vers lui. */
        const val FAR = 11f

        /** Place cherchée devant soi, en blocs, et détour qu'un bloc de plus justifie. */
        const val ROOM = 10
        const val DEGREES_PER_BLOCK = 15.0
        val ANGLES = listOf(0.0, 30.0, -30.0, 60.0, -60.0, 90.0, -90.0, 120.0, -120.0)

        /** Détours essayés pour mieux recevoir la potion, en degrés, et place qu'il faut alors devant soi, en blocs. */
        val TURNS = listOf(0.0, 20.0, -20.0, 40.0, -40.0)
        const val STEPS = 4

        /** Part de potion que le bot accepte de perdre pour la jeter plus tôt. */
        const val MISSED_SHARE = 0.1
        const val MISSED_SHARE_AFAR = 0.02
        const val JUMP_MS = 60

        /** Écart accepté avec le bon regard, en degrés, quand il faut faire vite. */
        const val HASTY_TOLERANCE = 14f

        /** Le jeu refuse deux clics droits à moins de quatre ticks d'écart. */
        const val CLICK_GAP_MS = 225L
        const val MAX_TURN_MS = 550
        const val MAX_CLICK_MS = 350
        const val MAX_HEIGHT = 3.0

        /** Chute de la potion, et réponse du serveur. */
        const val ARRIVAL_MS = 450L
        const val LANDING_MARGIN_MS = 50L
    }
}
