package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.block.Block
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Évite le feu et la lave au sol : le contourne, saute par-dessus, ou en sort au plus vite.
 *
 * Essaie d'avance chaque façon de marcher sur une demi-seconde, et garde celle qui brûle le moins sans trop
 * s'écarter de là où la stratégie voulait aller. Le regard ne change pas : le bot continue de viser l'adversaire.
 */
object FireAvoidance {

    /** Passages d'affilée dans le feu, deux par tick. */
    private var stay = 0

    /**
     * À appeler à chaque demi-tick, une fois les touches choisies par la stratégie.
     *
     * @param lavaMargin place à garder avec la lave, en blocs, plutôt que de seulement ne pas y marcher
     * @param ticks durée de marche à prévoir
     */
    fun tick(player: EntityPlayer, opponent: EntityPlayer?, lavaMargin: Double = 0.0, ticks: Int = TICKS) {
        val fires = firesAround(player)
        stay = if (fires.any { isTouched(it, player.posX, player.posY, player.posZ) }) stay + 1 else 0
        if (fires.isEmpty()) return
        if (isInLava(player) && leaveLava(player, fires)) return
        val plan = Plan(player, opponent, fires, lavaMargin, ticks)
        if (plan.isSafe) return

        val best = plan.best()
        hold(best, best.jumps)
    }

    /** Gagne le bord le plus proche, même si l'adversaire est de l'autre côté. Faux s'il n'y a pas de sortie. */
    private fun leaveLava(player: EntityPlayer, fires: List<BlockPos>): Boolean {
        val ground = WorldUtils.groundBelow(player)
        val wanted = Walk.Input(
            (if (Keys.isHeld(Key.FORWARD)) 1 else 0) - (if (Keys.isHeld(Key.BACK)) 1 else 0),
            (if (Keys.isHeld(Key.LEFT)) 1 else 0) - (if (Keys.isHeld(Key.RIGHT)) 1 else 0), Keys.isHeld(Key.JUMP)
        )
        val best = LavaExit.find(
            wanted, { Walk(player, ground) },
            isInLava = { isInLava(it.x, it.y, it.z) },
            isOut = { walk -> fires.none { isTouched(it, walk.x, walk.y, walk.z) } },
            isOpen = { way, length ->
                val direction = Movement.direction(player, way.forward, way.left)
                val needed = length.coerceAtMost(ROOM.toDouble())
                direction != null && WorldUtils.roomTowards(player, direction, ROOM) >= floor(needed * 2) / 2
            }
        )?.input ?: return false
        hold(best, jumps = isLavaAt(player.posX, player.posY + 1, player.posZ))
        return true
    }

    private fun hold(way: Walk.Input, jumps: Boolean) {
        Keys.force(Key.FORWARD, way.forward > 0)
        Keys.force(Key.BACK, way.forward < 0)
        Keys.force(Key.LEFT, way.left > 0)
        Keys.force(Key.RIGHT, way.left < 0)
        Keys.force(Key.JUMP, jumps)
    }

    /** Vrai si le joueur a les pieds dans la lave : il y brûle, et n'y avance presque plus. */
    fun isInLava(player: EntityPlayer): Boolean = isInLava(player.posX, player.posY, player.posZ)

    /** Vrai s'il reste de la lave à moins de deux blocs : elle reviendrait dès l'eau reprise. */
    fun isLavaNear(player: EntityPlayer): Boolean {
        val feet = BlockPos(player.posX, player.posY + 0.01, player.posZ)
        return BlockPos.getAllInBox(feet.add(-NEAR, 0, -NEAR), feet.add(NEAR, 1, NEAR)).any { mc.theWorld.getBlockState(it).block in LAVAS }
    }

    private fun isInLava(x: Double, y: Double, z: Double): Boolean =
        listOf(x - BODY, x + BODY).any { side -> listOf(z - BODY, z + BODY).any { isLavaAt(side, y, it) } }

    private fun isLavaAt(x: Double, y: Double, z: Double): Boolean = mc.theWorld.getBlockState(BlockPos(x, y + 0.01, z)).block in LAVAS

    private fun firesAround(player: EntityPlayer): List<BlockPos> {
        val feet = BlockPos(player.posX, player.posY + 0.01, player.posZ)
        return BlockPos.getAllInBox(feet.add(-RADIUS, -1, -RADIUS), feet.add(RADIUS, 1, RADIUS))
            .filter { mc.theWorld.getBlockState(it).block in BURNING }
    }

    private fun isTouched(fire: BlockPos, x: Double, y: Double, z: Double): Boolean =
        abs(x - fire.x - 0.5) < REACH && abs(z - fire.z - 0.5) < REACH && y < fire.y + 1 && y + HEIGHT > fire.y

    private class Plan(
        private val player: EntityPlayer, opponent: EntityPlayer?, private val fires: List<BlockPos>,
        private val lavaMargin: Double, private val horizon: Int
    ) {

        private val ground = WorldUtils.groundBelow(player)

        private val lava = fires.filter { mc.theWorld.getBlockState(it).block !== Blocks.fire }

        private val wanted = Walk.Input(
            axis(Key.FORWARD, Key.BACK), axis(Key.LEFT, Key.RIGHT), Keys.isHeld(Key.JUMP)
        )

        /** Où la stratégie veut aller : les pas de côté ne comptent que si elle n'avance ni ne recule. */
        private val goal: Vec3? = Movement.direction(player, wanted.forward, if (wanted.forward == 0) wanted.left else 0)

        /** Avancer davantage ferait dépasser l'adversaire. */
        private val room = if (opponent == null || wanted.forward <= 0) Double.MAX_VALUE
        else (EntityUtils.getDistanceNoY(player, opponent) - CONTACT).coerceAtLeast(0.0)

        val isSafe: Boolean
            get() = Walk(player, ground).let { burn(it, wanted).ticks == 0 && exposure(it) == 0.0 }

        fun best(): Walk.Input = WAYS.filter(::hasRoom).minByOrNull(::cost) ?: wanted

        /** Direction où un coup de l'adversaire pousserait le joueur, s'il est assez près pour en donner un. */
        private val recoil: Vec3? = opponent?.takeIf { EntityUtils.getDistanceNoY(player, it) < RECOIL_RANGE }
            ?.let { Vec3(player.posX - it.posX, 0.0, player.posZ - it.posZ).normalize() }

        /** Ce qui manque à la place voulue avec la lave, là où mène [walk] et là où un coup l'enverrait. En blocs. */
        private fun exposure(walk: Walk): Double {
            if (lavaMargin == 0.0 || lava.isEmpty()) return 0.0
            val pushed = recoil?.let { lacking(walk.x + it.xCoord * RECOIL, walk.z + it.zCoord * RECOIL) } ?: 0.0
            return maxOf(lacking(walk.x, walk.z), pushed)
        }

        private fun lacking(x: Double, z: Double): Double = lava.maxOf {
            lavaMargin - hypot((abs(x - it.x - 0.5) - HALF_WIDTHS).coerceAtLeast(0.0), (abs(z - it.z - 0.5) - HALF_WIDTHS).coerceAtLeast(0.0))
        }.coerceAtLeast(0.0)

        private fun axis(positive: Key, negative: Key): Int =
            (if (Keys.isHeld(positive)) 1 else 0) - (if (Keys.isHeld(negative)) 1 else 0)

        private fun hasRoom(way: Walk.Input): Boolean {
            val direction = Movement.direction(player, way.forward, way.left) ?: return true
            return WorldUtils.hasRoom(player, direction, ROOM)
        }

        /** Marche une demi-seconde de cette façon, et dit ce que le feu y ferait. */
        private fun burn(walk: Walk, way: Walk.Input): Burn {
            var ticks = 0
            var inFire = stay / 2
            var ignites = false
            repeat(horizon) {
                walk.step(way)
                if (fires.any { isTouched(it, walk.x, walk.y, walk.z) }) {
                    ticks++
                    // La lave enflamme dès qu'on la touche
                    if (++inFire >= IGNITION_TICKS || lava.any { isTouched(it, walk.x, walk.y, walk.z) }) ignites = true
                } else {
                    inFire = 0
                }
            }
            return Burn(ticks, ignites, endsInFire = inFire > 0)
        }

        /** En blocs : le chemin perdu, plus le prix de chaque tick dans le feu. */
        private fun cost(way: Walk.Input): Double {
            val walk = Walk(player, ground)
            val burn = burn(walk, way)
            val dx = walk.x - player.posX
            val dz = walk.z - player.posZ
            val progress = if (goal == null) -hypot(dx, dz) / 2 else (dx * goal.xCoord + dz * goal.zCoord).let { if (it > room) 2 * room - it else it }
            val changes = abs(way.forward - wanted.forward) + abs(way.left - wanted.left)
            return burn.ticks * BURNING_COST + (if (burn.ignites) IGNITION_COST else 0.0) +
                (if (burn.endsInFire) STAY_COST else 0.0) - progress +
                exposure(walk) * EXPOSURE_COST + changes * CHANGE_COST + if (way.jumps && !wanted.jumps) JUMP_COST else 0.0
        }
    }

    /** Ce que coûte une façon de marcher : [ticks] dans le feu, si le joueur s'y enflamme, et s'il y est encore à la fin. */
    private class Burn(val ticks: Int, val ignites: Boolean, val endsInFire: Boolean)

    private val BURNING by lazy { setOf(Blocks.fire, Blocks.lava, Blocks.flowing_lava) }

    private val LAVAS by lazy { setOf<Block>(Blocks.lava, Blocks.flowing_lava) }

    /** La moitié du corps, telle que le jeu la compte pour la lave. */
    private const val BODY = 0.2

    private const val RADIUS = 4

    /** Rayon, en blocs, où la lave rejoint encore le joueur. */
    private const val NEAR = 2
    private const val TICKS = 12
    private const val ROOM = 2

    /** Distance à laquelle les deux joueurs se touchent presque. */
    private const val CONTACT = 1.5

    /** Chaque dégât du feu arrête net le joueur. */
    private const val BURNING_COST = 0.4

    /**
     * Le serveur compte le feu deux fois par tick : une demi-seconde d'affilée suffit pour s'enflammer pendant
     * huit secondes, soit quatre cœurs.
     */
    private const val IGNITION_TICKS = 9
    private const val IGNITION_COST = 4.0

    /**
     * Encore dans le feu à la fin de la marche : il restera à en sortir. Sans cela, y attendre reviendrait moins
     * cher que de traverser les flammes voisines, et le bot n'en bougerait plus.
     */
    private const val STAY_COST = 2.4

    /** En l'air, on ne se dirige presque plus. */
    private const val JUMP_COST = 0.5
    private const val CHANGE_COST = 0.05

    /** Un demi-bloc et la moitié du corps, avec un peu de marge. */
    private const val REACH = 0.85
    private const val HEIGHT = 1.8

    /** Un demi-bloc et la moitié du corps : en deçà, le joueur touche la lave. */
    private const val HALF_WIDTHS = 0.8

    /** Chemin que fait un joueur touché, et distance d'où l'adversaire peut frapper. */
    private const val RECOIL = 1.0
    private const val RECOIL_RANGE = 5f

    /** Prix, en blocs de chemin, de chaque bloc qui manque à cette place. */
    private const val EXPOSURE_COST = 1.0

    private val WAYS = (-1..1).flatMap { forward ->
        (-1..1).flatMap { left -> listOf(false, true).map { jumps -> Walk.Input(forward, left, jumps) } }
    }.filterNot { it.jumps && it.forward <= 0 }
}
