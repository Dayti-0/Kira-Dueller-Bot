package best.spaghetcodes.kira.gametest

import net.minecraft.entity.EntityLivingBase
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.player.EntityPlayerMP
import net.minecraft.entity.projectile.EntityArrow
import net.minecraft.init.Blocks
import net.minecraft.item.ItemBow
import net.minecraft.network.play.server.S12PacketEntityVelocity
import net.minecraft.util.BlockPos
import net.minecraft.world.World
import net.minecraft.world.WorldServer
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Ce qu'Hypixel ajoute au jeu en Bow Spleef : le double saut, le triple tir et la répulsion.
 *
 * Le jeu d'origine fait le reste : une flèche enflammée allume la TNT qu'elle touche, et [FakeHypixel] empêche l'explosion.
 */
class SpleefGame(private val world: WorldServer, private val player: EntityPlayerMP, private val rival: Rival, private val scene: Scene?) {

    /** Blocs enlevés par le joueur, et par l'adversaire. */
    @Volatile var broken = 0
        private set
    @Volatile var rivalBroken = 0
        private set

    /** Pouvoirs dont le joueur s'est servi. */
    @Volatile var jumps = 0
        private set
    @Volatile var triples = 0
        private set
    @Volatile var repulses = 0
        private set

    /** Coups donnés à l'adversaire : Hypixel n'en permet aucun. */
    @Volatile var punches = 0
        private set

    /** Fois où le sol a disparu sous le joueur. */
    @Volatile var chasms = 0
        private set

    private val isFeatherOnly = scene == Scene.CHASM_FEATHER
    private var ticks = 0
    private var jumpedAt = -PAUSE
    private var tripledAt = -PAUSE
    private var repulsedAt = -PAUSE
    private var wasSneaking = false
    private var wasSwinging = false

    private val canJump: Boolean
        get() = jumps < POWERS && ticks - jumpedAt >= PAUSE

    fun onBroken(shooter: EntityLivingBase?) {
        if (shooter === rival) rivalBroken++ else broken++
    }

    fun onPunch(attacker: EntityPlayer) {
        if (attacker === player) punches++
    }

    fun tick(fightTicks: Int) {
        ticks = fightTicks
        if (scene == Scene.CHASM || scene == Scene.CHASM_FEATHER) openChasm()
        // Demander à voler, c'est demander un double saut
        if (player.capabilities.isFlying) jump()
        allowFlight(canJump && !isFeatherOnly)
        if (player.isSwingInProgress && !wasSwinging && player.heldItem?.item is ItemBow) triple()
        wasSwinging = player.isSwingInProgress
        if (player.isSneaking && !wasSneaking) repulse()
        wasSneaking = player.isSneaking
    }

    fun onFeather() = jump()

    /** Rend le joueur comme il était avant le duel. */
    fun stop() {
        player.capabilities.isFlying = false
        allowFlight(false)
        player.sendPlayerAbilities()
    }

    private fun allowFlight(isAllowed: Boolean) {
        if (player.capabilities.allowFlying == isAllowed) return
        player.capabilities.allowFlying = isAllowed
        player.sendPlayerAbilities()
    }

    private fun jump() {
        player.capabilities.isFlying = false
        player.sendPlayerAbilities()
        if (!canJump) return
        jumps++
        jumpedAt = ticks
        val yaw = Math.toRadians(player.rotationYaw.toDouble())
        val pitch = Math.toRadians(player.rotationPitch.toDouble())
        push(player, -sin(yaw) * cos(pitch) * LAUNCH, maxOf(0.5, -sin(pitch) * LAUNCH), cos(yaw) * cos(pitch) * LAUNCH)
    }

    private fun triple() {
        if (triples >= POWERS || ticks - tripledAt < PAUSE) return
        triples++
        tripledAt = ticks
        for (side in listOf(-8f, 0f, 8f)) world.spawnEntityInWorld(flamingArrow(world, player, TRIPLE_SPEED, side))
    }

    private fun repulse() {
        if (repulses >= POWERS || ticks - repulsedAt < PAUSE) return
        repulses++
        repulsedAt = ticks
        val distance = player.getDistanceToEntity(rival).toDouble()
        if (distance > REPULSE_DISTANCE || distance < 0.1) return
        push(rival, (rival.posX - player.posX) / distance * 1.1, 0.5, (rival.posZ - player.posZ) / distance * 1.1)
    }

    private fun push(target: EntityPlayerMP, x: Double, y: Double, z: Double) =
        target.playerNetServerHandler.sendPacket(S12PacketEntityVelocity(target.entityId, x, y, z))

    private fun openChasm() {
        when (ticks % CHASM_PERIOD) {
            // Le trou se referme avant le suivant : ce n'est pas la chute qui compte, mais la façon d'en sortir
            CHASM_PERIOD - 30 -> {
                Rules.BOW_SPLEEF.build(world)
            }
            0 -> {
                val y = floor(Rules.BOW_SPLEEF.center.y - 0.5).toInt()
                val feet = BlockPos(floor(player.posX), y.toDouble(), floor(player.posZ))
                for (x in -HOLE..HOLE) for (z in -HOLE..HOLE) {
                    val place = feet.add(x, 0, z)
                    if (x * x + z * z <= HOLE * HOLE && world.getBlockState(place).block === Blocks.tnt) world.setBlockToAir(place)
                }
                chasms++
            }
        }
    }

    private companion object {
        const val POWERS = 10
        const val PAUSE = 15
        const val LAUNCH = 1.6
        const val TRIPLE_SPEED = 2.0
        const val REPULSE_DISTANCE = 4.5
        const val CHASM_PERIOD = 100

        /** Assez large pour qu'un saut ordinaire n'en sorte pas. */
        const val HOLE = 6
    }
}

/** Une flèche en feu, partie à [speed] blocs par tick, tournée de [side] degrés par rapport au regard. */
fun flamingArrow(world: World, shooter: EntityLivingBase, speed: Double, side: Float = 0f): EntityArrow {
    val yaw = shooter.rotationYaw
    shooter.rotationYaw = yaw + side
    // Le jeu multiplie cette force par 1,5
    val arrow = EntityArrow(world, shooter, (speed / 1.5).toFloat())
    shooter.rotationYaw = yaw
    arrow.setFire(100)
    return arrow
}
