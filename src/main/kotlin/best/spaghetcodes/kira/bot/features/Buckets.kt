package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.ScriptScope
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.block.Block
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.util.BlockPos
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Se sert des seaux : la lave sous les pieds de l'adversaire, l'eau sous les siens quand il brûle.
 *
 * Dans les deux cas, le liquide est repris aussitôt : le même seau sert tout le duel, et la lave ne reste pas en
 * travers du chemin.
 */
class Buckets {

    private val gesture = Script()
    private var lavaAt = 0L

    /** Vrai pendant le geste : la stratégie ne doit toucher ni au regard, ni à la main. */
    val isActive: Boolean
        get() = gesture.isRunning

    val hasLava: Boolean
        get() = Inventory.has(LAVA)

    val hasWater: Boolean
        get() = Inventory.has(WATER)

    /** Temps passé depuis la dernière lave posée. */
    val sinceLavaMs: Long
        get() = Clock.now() - lavaAt

    // --- La lave

    /** Vrai si la case où sera l'adversaire est à portée du seau. */
    fun canReach(player: EntityPlayer, opponent: EntityPlayer): Boolean = isInReach(player, spotUnder(opponent))

    /** Verse la lave là où l'adversaire va passer. Elle est reprise plus tard, voir [takeBack]. */
    fun pourLava(player: EntityPlayer, opponent: EntityPlayer) = pour(player) { spotUnder(opponent) }

    /** Verse la lave entre les deux joueurs : l'adversaire doit la contourner, ou brûler. */
    fun pourBetween(player: EntityPlayer, opponent: EntityPlayer) = pour(player) {
        val distance = EntityUtils.getDistanceNoY(player, opponent).toDouble().coerceAtLeast(0.1)
        val share = minOf(MOAT_DISTANCE, distance - 0.5) / distance
        Vec3(
            player.posX + (opponent.posX - player.posX) * share, WorldUtils.groundBelow(player),
            player.posZ + (opponent.posZ - player.posZ) * share
        )
    }

    private fun pour(player: EntityPlayer, spot: () -> Vec3) = gesture.run {
        val slot = Inventory.find { it.item === Items.lava_bucket }
        takeInHand(slot)
        Movement.stopForward()
        lavaAt = Clock.now()
        if (holdAim(MAX_AIM_MS) { spot() } && isInReach(player, spot())) {
            val target = spot()
            if (click(slot)) remember(LAVAS, target, LAVA_STAY_MS)
        }
        release()
    }

    // --- Reprendre ce qui est versé

    private class Poured(val liquid: Set<Block>, val near: BlockPos, val takeBackAt: Long, val expiresAt: Long)

    private var poured: Poured? = null

    private fun remember(liquid: Set<Block>, point: Vec3, stayMs: Int) {
        poured = Poured(liquid, BlockPos(point.xCoord, point.yCoord + 0.01, point.zCoord), Clock.now() + stayMs, Clock.now() + FORGET_MS)
    }

    /** Vrai s'il est temps de reprendre le liquide, et qu'il est à portée. */
    fun canTakeBack(player: EntityPlayer): Boolean {
        val poured = poured ?: return false
        if (Inventory.find { it.item === Items.bucket } < 0) return false
        if (Clock.now() > poured.expiresAt) this.poured = null
        return Clock.now() >= poured.takeBackAt && source(poured)?.let { isInReach(player, it) } == true
    }

    fun takeBack(player: EntityPlayer) = gesture.run {
        poured?.let { scoop(player, it) }
        release()
    }

    private suspend fun ScriptScope.scoop(player: EntityPlayer, liquid: Poured) {
        val slot = Inventory.find { it.item === Items.bucket }
        if (slot < 0) return
        takeInHand(slot)
        val isAimed = holdAim(MAX_AIM_MS) { source(liquid) ?: player.positionVector }
        if (!isAimed || source(liquid) == null || !click(slot)) return
        // Le serveur a pu refuser le seau : si la source est encore là un peu plus tard, il y reviendra
        poured = Poured(liquid.liquid, liquid.near, Clock.now() + RETRY_MS, liquid.expiresAt)
    }

    /**
     * Là où le liquide est vraiment : le joueur a pu glisser d'un bloc entre le regard et le clic. Seule la case de
     * la source remplit un seau, pas l'eau qui en coule.
     */
    private fun source(poured: Poured): Vec3? =
        BlockPos.getAllInBox(poured.near.add(-SPREAD, -1, -SPREAD), poured.near.add(SPREAD, 1, SPREAD))
            .filter { block -> mc.theWorld.getBlockState(block).let { it.block in poured.liquid && it.block.getMetaFromState(it) == 0 } }
            .minByOrNull { it.distanceSq(poured.near) }
            ?.let { Vec3(it.x + 0.5, it.y + SURFACE, it.z + 0.5) }

    /** Là où seront les pieds de l'adversaire quand le serveur recevra le clic. */
    private fun spotUnder(opponent: EntityPlayer): Vec3 {
        val step = opponent.getVelocity()
        return Vec3(opponent.posX + step.xCoord * LEAD_TICKS, WorldUtils.groundBelow(opponent), opponent.posZ + step.zCoord * LEAD_TICKS)
    }

    // --- L'eau

    /** Verse l'eau à ses pieds, attend d'être éteint, puis la reprend. */
    fun extinguish(player: EntityPlayer) = gesture.run {
        val slot = Inventory.find { it.item === Items.water_bucket }
        takeInHand(slot)
        Strafe.stop()
        Movement.releaseJump()
        Movement.stopForward()
        Movement.stopBackward()
        lookDown(88..90)
        yield(SERVER_TICK_MS)
        if (click(slot)) {
            remember(WATERS, player.positionVector, 0)
            waitUntil(MAX_SOAK_MS) { !player.isBurning }
            if (canTakeBack(player)) poured?.let { scoop(player, it) }
        }
        release()
    }

    // --- Les gestes

    private fun takeInHand(slot: Int) {
        Mouse.stopClicking()
        Mouse.releaseRight()
        Aim.projectile = null
        Inventory.selectSlot(slot)
    }

    private fun release() {
        Mouse.releaseRight()
        Aim.heldYaw = null
        Aim.heldPitch = null
        Inventory.select("sword")
        Movement.startForward()
        Movement.startSprinting()
    }

    /** Tient le bouton jusqu'à ce que le seau se vide ou se remplisse : un clic trop court se perdrait entre deux ticks. */
    private suspend fun ScriptScope.click(slot: Int): Boolean {
        val before = itemIn(slot)
        Mouse.rightClick(MAX_CLICK_MS)
        val isDone = waitUntil(MAX_CLICK_MS) { itemIn(slot) !== before }
        Mouse.releaseRight()
        return isDone
    }

    private fun itemIn(slot: Int) = mc.thePlayer?.inventory?.getStackInSlot(slot)?.item

    /** Suit [point] des yeux jusqu'à le tenir depuis un tick : le serveur se sert du dernier regard reçu. */
    private suspend fun ScriptScope.holdAim(maxMs: Int, point: () -> Vec3): Boolean {
        val player = mc.thePlayer ?: return false
        var since = 0L
        return waitUntil(maxMs) {
            val isOn = lookAt(player, point()) <= TOLERANCE
            if (!isOn) since = 0L else if (since == 0L) since = Clock.now()
            isOn && Clock.now() - since >= SERVER_TICK_MS
        }
    }

    /** Tourne le regard vers [point]. Renvoie l'écart qui reste, en degrés. */
    private fun lookAt(player: EntityPlayer, point: Vec3): Float {
        val dx = point.xCoord - player.posX
        val dz = point.zCoord - player.posZ
        val yaw = Math.toDegrees(atan2(dz, dx)).toFloat() - 90f
        val pitch = -Math.toDegrees(atan2(point.yCoord - player.posY - player.eyeHeight, hypot(dx, dz))).toFloat()
        Aim.heldYaw = yaw
        Aim.heldPitch = pitch
        return hypot(MathHelper.wrapAngleTo180_float(yaw - player.rotationYaw), pitch - player.rotationPitch)
    }

    private fun isInReach(player: EntityPlayer, point: Vec3): Boolean =
        player.getDistance(point.xCoord, point.yCoord - player.eyeHeight, point.zCoord) <= REACH

    private companion object {
        const val LAVA = "bucketLava"
        const val WATER = "bucketWater"

        val LAVAS by lazy { setOf<Block>(Blocks.lava, Blocks.flowing_lava) }
        val WATERS by lazy { setOf<Block>(Blocks.water, Blocks.flowing_water) }

        /** Écart possible, en blocs, entre la case visée et celle où le liquide est tombé. */
        const val SPREAD = 2

        /** Portée d'un seau, avec une petite marge : cinq blocs depuis les yeux. */
        const val REACH = 4.7


        /** Retard de l'affichage, puis temps que met le clic à compter. */
        const val LEAD_TICKS = 5.0

        /** Distance, devant soi, de la lave qui protège un repas. */
        const val MOAT_DISTANCE = 3.0

        /** Temps laissé à l'adversaire pour marcher dans la lave. */
        const val LAVA_STAY_MS = 250

        /** Hauteur visée pour reprendre un liquide. */
        const val SURFACE = 0.5

        const val TOLERANCE = 4f
        const val SERVER_TICK_MS = 50L
        const val MAX_AIM_MS = 350
        const val MAX_CLICK_MS = 400
        const val MAX_SOAK_MS = 400

        /** Le temps que le serveur montre si le liquide est repris. */
        const val RETRY_MS = 1000L

        /** Passé ce temps, le liquide est loin derrière. */
        const val FORGET_MS = 60_000L
    }
}
