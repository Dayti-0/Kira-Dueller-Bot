package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Ground
import best.spaghetcodes.kira.bot.player.LavaMap
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.player.Walk
import best.spaghetcodes.kira.bot.player.WaterHop
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.Extensions.yaw
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.block.Block
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.util.BlockPos
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Rejoint l'adversaire quand il y a de la lave, de l'eau ou un mur entre les deux : en fait le tour, ou saute la lave là
 * où elle est mince.
 *
 * [best.spaghetcodes.kira.bot.player.FireAvoidance] ne voit qu'à une demi-seconde de marche : devant une barrière, il
 * ne saurait que s'arrêter.
 */
class Detour {

    private var path: List<LavaMap.Step> = emptyList()
    private var map: LavaMap? = null
    private var searchedAt = 0L
    private var blockedSince = 0L
    private var isBackingUp = false
    private var waterCost = LavaMap.WATER_COST

    /** Le saut en cours, et l'heure où l'abandonner. */
    private var jumping: LavaMap.Step? = null
    private var jumpUntil = 0L

    /** Le bot suit son chemin : la stratégie ne doit toucher ni au regard ni aux déplacements. */
    var isRunning = false
        private set

    /** Il s'élance au-dessus de la lave : rien ne doit le freiner. */
    var isLeaping = false
        private set

    /** Son chemin monte sur le terrain, d'un bloc au plus, pour éviter ce qui est trop haut. */
    var isClimbing = false
        get() = field && isRunning
        private set

    /**
     * À appeler à chaque passage. Vrai tant qu'il y a de la lave à passer.
     *
     * @param isWaterFine l'eau se retire, ou le bot est pressé : autant aller tout droit
     * @param isHooked l'adversaire enchaîne les hameçons : éviter l'eau autant que possible
     * @param sway décale la direction à suivre pour éviter un hameçon. Gardé seulement là où le terrain est libre
     */
    fun tick(
        player: EntityPlayer, opponent: EntityPlayer, distance: Float,
        isWaterFine: Boolean = false, isHooked: Boolean = false, sway: (Vec3) -> Vec3 = { it }
    ): Boolean {
        waterCost = if (isHooked) LavaMap.HOOKED_WATER_COST else LavaMap.WATER_COST
        jumping?.let { if (Clock.now() < jumpUntil && !isAcross(player, it)) return true }
        jumping = null
        isLeaping = false
        // En l'air, il ne peut plus que finir son saut : changer d'avis le ferait retomber dans la lave
        val canTurn = player.onGround || WaterHop.isAfloat(player)
        if (isRunning && !canTurn) return true
        if (Clock.now() - searchedAt >= SEARCH_MS && canTurn) search(player, opponent, distance, isWaterFine)
        if (path.isEmpty()) {
            stop()
            return false
        }
        isRunning = true
        Movement.startForward()
        Movement.startSprinting()
        Movement.releaseJump()
        follow(player, opponent, distance, sway)
        return true
    }

    /** Il suit son chemin sans quitter l'adversaire des yeux : il peut lancer sa canne en marchant. */
    fun watches(distance: Float): Boolean = isRunning && !isLeaping && distance <= WATCH_DISTANCE

    fun stop() {
        jumping = null
        isLeaping = false
        isBackingUp = false
        if (!isRunning) return
        isRunning = false
        path = emptyList()
        Aim.heldYaw = null
        Strafe.stop()
        Movement.stopBackward()
        Movement.startForward()
    }

    // --- Le chemin

    private fun search(player: EntityPlayer, opponent: EntityPlayer, distance: Float, isWaterFine: Boolean) {
        searchedAt = Clock.now()
        path = emptyList()
        isClimbing = false
        if (distance > MAX_DISTANCE) return hold()
        // Tout près mais derrière un mur, il resterait à pousser dessus
        val isClose = distance <= LavaMap.REACHED + 0.5
        if (isClose && player.canEntityBeSeen(opponent)) return hold()
        val ground = WorldUtils.groundBelow(player)
        if (searchAroundWall(player, opponent, distance, isClose, mapAround(player, ground, STEP))) return
        // Un bloc posé sur une marche : monter à côté plutôt que de rester devant
        if (searchAroundWall(player, opponent, distance, isClose, mapAround(player, ground, CLIMB, climbsPlanks = false))) {
            isClimbing = true
            return
        }
        if (isClose) return hold()
        val map = mapAround(player, ground, CLIMB)
        this.map = map
        if (!map.isLavaOnWay(player.posX, player.posZ, opponent.posX, opponent.posZ, 0.0)) {
            if (!isWaterFine) searchAroundWater(player, opponent, distance, map)
            return hold()
        }
        // De près, l'adversaire viendra tout seul : lui tourner autour offrirait des coups gratuits
        if (blockedSince == 0L) blockedSince = searchedAt
        if (!isRunning && distance < FAR && searchedAt - blockedSince < PATIENCE_MS) return
        path = map.path(player.posX, player.posZ, opponent.posX, opponent.posZ) { landing ->
            val gap = hypot(landing.centerX - opponent.posX, landing.centerZ - opponent.posZ)
            LEAP_COST + if (gap < GUARDED) GUARDED_COST else 0.0
        }.orEmpty()
    }

    /**
     * Un mur ou un escalier barre la ligne droite : en fait le tour, si ce n'est pas trop long. Casser le
     * mur ou sauter dessus laisserait frapper l'adversaire. Même quand il le voit déjà : foncer droit sur lui le ferait
     * buter contre le coin.
     */
    private fun searchAroundWall(player: EntityPlayer, opponent: EntityPlayer, distance: Float, isClose: Boolean, map: LavaMap): Boolean {
        // Le mur auquel l'adversaire est adossé ne barre rien
        val share = (1 - BEHIND / distance).coerceAtLeast(0.0)
        val nearX = player.posX + (opponent.posX - player.posX) * share
        val nearZ = player.posZ + (opponent.posZ - player.posZ) * share
        if (!isClose && !map.isWallOnWay(player.posX, player.posZ, nearX, nearZ, 0.0)) return false
        // Là où il le touchera ou, s'il est enfermé, au pied de son mur
        val around = (if (isClose) listOf(true) else listOf(true, false)).firstNotNullOfOrNull { isInSight ->
            map.path(player.posX, player.posZ, opponent.posX, opponent.posZ, isInSight) { LEAP_COST }
                ?.takeIf { it.isNotEmpty() && lengthOf(it) <= distance * MAX_STRETCH + MAX_EXTRA }
        } ?: return false
        this.map = map
        path = around
        return true
    }

    private fun lengthOf(path: List<LavaMap.Step>): Double =
        path.sumOf { hypot(it.to.centerX - it.from.centerX, it.to.centerZ - it.from.centerZ) }

    /**
     * L'eau versée par l'adversaire : contre le courant, le bot n'avance presque plus. Il en sort au plus court, ou la
     * contourne si c'est plus rapide que de la traverser.
     */
    private fun searchAroundWater(player: EntityPlayer, opponent: EntityPlayer, distance: Float, map: LavaMap) {
        if (distance <= FIGHT_DISTANCE && player.canEntityBeSeen(opponent)) return
        val share = (WATER_AHEAD / distance).coerceAtMost(1.0)
        val aheadX = player.posX + (opponent.posX - player.posX) * share
        val aheadZ = player.posZ + (opponent.posZ - player.posZ) * share
        if (!map.isWaterOnWay(player.posX, player.posZ, aheadX, aheadZ, WATER_BESIDE)) return
        path = map.path(player.posX, player.posZ, opponent.posX, opponent.posZ) { LEAP_COST }.orEmpty()
    }

    /**
     * @param climb hauteur que le bot accepte de monter
     * @param climbsPlanks faux si les planches comptent toutes comme des murs : en haut, l'adversaire serait dessous
     */
    private fun mapAround(player: EntityPlayer, ground: Double, climb: Double, climbsPlanks: Boolean = true): LavaMap {
        val reaches = HashMap<BlockPos, Int>()
        val border = WorldUtils.safeZone(0.0)
        // Déjà dehors, il peut au moins revenir
        val farthest = minOf(0.0, border.inside(player.posX, player.posZ) - 1)
        return LavaMap(waterCost) { x, z ->
            if (border.inside(x + 0.5, z + 0.5) < farthest) return@LavaMap Ground.WALL
            val isPlanks = !climbsPlanks && mc.theWorld.getBlockState(BlockPos(x.toDouble(), ground + 0.01, z.toDouble())).block === Blocks.planks
            if (isPlanks) Ground.WALL else groundAt(player, x, z, ground, climb, reaches)
        }
    }

    /** Rien à contourner. */
    private fun hold() {
        blockedSince = 0L
    }

    /** @param reaches les cases de lave déjà regardées, voir [reachAt] */
    private fun groundAt(player: EntityPlayer, x: Int, z: Int, ground: Double, climb: Double, reaches: MutableMap<BlockPos, Int>): Ground {
        val feet = floor(ground + 0.01).toInt()
        return when {
            willBeLava(x, z) { cellX, cellZ -> reaches.getOrPut(BlockPos(cellX, 0, cellZ)) { reachAt(cellX, feet, cellZ) } } -> Ground.LAVA
            // Une planche posée au-dessus de l'eau barre le passage
            (0..1).any { mc.theWorld.getBlockState(BlockPos(x, feet + it, z)).block in WATERS } && !WorldUtils.isFloor(x, feet + 1, z) -> Ground.WATER
            WorldUtils.floorAt(player, x, z, ground, climb, MAX_DROP) == null -> Ground.WALL
            else -> Ground.FREE
        }
    }

    /** Vrai s'il y a de la lave là, ou si celle d'à côté va s'y étaler : elle avance d'un bloc par seconde et demie. */
    private inline fun willBeLava(x: Int, z: Int, reach: (Int, Int) -> Int): Boolean {
        for (dx in -SPREAD..SPREAD) {
            val left = SPREAD - abs(dx)
            for (dz in -left..left) if (reach(x + dx, z + dz) >= abs(dx) + abs(dz)) return true
        }
        return false
    }

    /** De combien de blocs la lave de cette colonne peut encore s'étaler, ou -1 s'il n'y en a pas. */
    private fun reachAt(x: Int, feet: Int, z: Int): Int {
        for (y in feet - 1..feet + 1) {
            val state = mc.theWorld.getBlockState(BlockPos(x, y, z))
            if (state.block !in LAVAS) continue
            val level = state.block.getMetaFromState(state)
            // Celle qui tombe repart comme une source
            return if (level >= FALLING) SPREAD else SPREAD - level / LEVELS_PER_BLOCK
        }
        return -1
    }

    // --- Le suivre

    private fun follow(player: EntityPlayer, opponent: EntityPlayer, distance: Float, sway: (Vec3) -> Vec3) {
        val leap = path.indexOfFirst { it.leap > 0 }
        val walked = if (leap < 0) path else path.subList(0, leap)
        val map = map ?: return
        // Couper au plus court tant que la ligne droite reste loin de la lave, au sec, et ne frotte aucun mur
        val corner = walked.lastOrNull {
            !map.isLavaOnWay(player.posX, player.posZ, it.to.centerX, it.to.centerZ, CLEARANCE) &&
                !map.isWallOnWay(player.posX, player.posZ, it.to.centerX, it.to.centerZ, WALL_CLEARANCE) &&
                !map.isWaterOnWay(player.posX, player.posZ, it.to.centerX, it.to.centerZ, 0.0)
        }
        if (leap < 0) isBackingUp = false
        else if (corner === walked.lastOrNull() || isBackingUp || isRunUp(player, path[leap])) return approachLeap(player, path[leap])
        val next = (corner ?: walked.firstOrNull { !isNear(player, it.to) } ?: return).to
        val target = if (corner == null) offTheWall(map, player, next) else next
        val straight = Vec3(target.centerX - player.posX, 0.0, target.centerZ - player.posZ)
        head(player, opponent, sway(straight).takeIf { isFree(map, player, it) } ?: straight, distance)
    }

    /**
     * Le courant plaque le bot contre le coin d'une planche : viser la case suivante l'y laisserait. Il se recentre
     * d'abord sur sa case, d'où le passage est libre.
     */
    private fun offTheWall(map: LavaMap, player: EntityPlayer, next: LavaMap.Cell): LavaMap.Cell {
        if (!player.isInWater || !map.isWallOnWay(player.posX, player.posZ, next.centerX, next.centerZ, 0.0)) return next
        val own = LavaMap.Cell(floor(player.posX).toInt(), floor(player.posZ).toInt())
        return if (hypot(own.centerX - player.posX, own.centerZ - player.posZ) < CENTERED) next else own
    }

    /** Rien à éviter sur les premiers pas dans cette direction, de longueur 1. */
    private fun isFree(map: LavaMap, player: EntityPlayer, direction: Vec3): Boolean {
        val x = player.posX + direction.xCoord * SWAY_ROOM
        val z = player.posZ + direction.zCoord * SWAY_ROOM
        return !map.isLavaOnWay(player.posX, player.posZ, x, z, CLEARANCE) && !map.isWallOnWay(player.posX, player.posZ, x, z, WALL_CLEARANCE) &&
            !map.isWaterOnWay(player.posX, player.posZ, x, z, 0.0)
    }

    private fun isNear(player: EntityPlayer, cell: LavaMap.Cell) = hypot(cell.centerX - player.posX, cell.centerZ - player.posZ) < 1.0

    /** Vrai s'il est au pied du saut, ou dans l'axe avec juste la place de prendre son élan. */
    private fun isRunUp(player: EntityPlayer, leap: LavaMap.Step): Boolean {
        val along = abs((player.posX - leap.from.centerX) * (leap.to.x - leap.from.x) + (player.posZ - leap.from.centerZ) * (leap.to.z - leap.from.z)) / (leap.leap + 1.0)
        val far = hypot(player.posX - leap.from.centerX, player.posZ - leap.from.centerZ)
        return far < 1.0 || far <= RUN_UP + 1.0 && far - along < IN_LINE / 10
    }

    /** Court dans cette direction : en la regardant s'il en a le temps, sinon sans quitter l'adversaire des yeux. */
    private fun head(player: EntityPlayer, opponent: EntityPlayer, direction: Vec3, distance: Float) {
        if (distance > WATCH_DISTANCE) {
            Aim.heldYaw = direction.yaw
            Strafe.stop()
            Movement.stopBackward()
            return
        }
        Aim.heldYaw = null
        // Accroché au coin d'un mur, avancer seulement l'y laisserait : le moindre pas de côté l'en libère
        val sideShare = if (player.isCollidedHorizontally) HOOKED_SHARE else KEY_SHARE
        steer(direction, Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).yaw, sideShare)
    }

    /** Va dans cette direction avec les touches seules, en regardant vers [facing]. */
    private fun steer(direction: Vec3, facing: Float, sideShare: Double = KEY_SHARE) {
        val turn = Math.toRadians(MathHelper.wrapAngleTo180_float(direction.yaw - facing).toDouble())
        when {
            cos(turn) > KEY_SHARE -> { Movement.stopBackward(); Movement.startForward() }
            cos(turn) < -KEY_SHARE -> { Movement.stopForward(); Movement.startBackward() }
            else -> { Movement.stopForward(); Movement.stopBackward() }
        }
        if (abs(sin(turn)) > sideShare) Strafe.towards(Side.left(turn < 0)) else Strafe.stop()
    }

    // --- Le saut

    /** Se place dans l'axe, prend son élan, et saute au dernier moment. */
    private fun approachLeap(player: EntityPlayer, leap: LavaMap.Step) {
        val length = leap.leap + 1.0
        val dirX = (leap.to.x - leap.from.x) / length
        val dirZ = (leap.to.z - leap.from.z) / length
        val dx = player.posX - leap.from.centerX
        val dz = player.posZ - leap.from.centerZ
        val along = dx * dirX + dz * dirZ
        val aside = abs(dx * dirZ - dz * dirX)
        if (along <= -RUN_UP) isBackingUp = false
        Strafe.stop()
        Movement.stopBackward()
        if (!isBackingUp && aside < IN_LINE) {
            Aim.heldYaw = Vec3(leap.to.centerX - player.posX, 0.0, leap.to.centerZ - player.posZ).yaw
            val ticks = ticksToTakeOff(player, leap)
            if (ticks != null) {
                isLeaping = true
                if (ticks == 0) takeOff(leap)
                return
            }
            if (along < -RUN_UP) return
            isBackingUp = true
        }
        // Sans se retourner : en faire le tour en courant le ferait passer dans la lave
        Aim.heldYaw = Vec3(dirX, 0.0, dirZ).yaw
        steer(Vec3(-dx - dirX * (RUN_UP + 0.5), 0.0, -dz - dirZ * (RUN_UP + 0.5)), player.rotationYaw)
    }

    private fun takeOff(leap: LavaMap.Step) {
        Movement.singleJump(TAKE_OFF_MS)
        jumping = leap
        jumpUntil = Clock.now() + MAX_LEAP_MS
    }

    private fun isAcross(player: EntityPlayer, leap: LavaMap.Step): Boolean = player.onGround && isPast(leap, player.posX, player.posZ)

    /** Vrai une fois sur la case d'arrivée, ou plus loin. */
    private fun isPast(leap: LavaMap.Step, x: Double, z: Double): Boolean {
        val length = leap.leap + 1.0
        val along = ((x - leap.from.centerX) * (leap.to.x - leap.from.x) + (z - leap.from.centerZ) * (leap.to.z - leap.from.z)) / length
        return along >= length - LANDING
    }

    /** Ticks à courir encore avant de sauter pour retomber de l'autre côté sans toucher la lave, ou null si c'est impossible. */
    private fun ticksToTakeOff(player: EntityPlayer, leap: LavaMap.Step): Int? =
        // L'eau casse l'élan
        if (player.isInWater) null else ticksToTakeOff(player, leap, LAVA_TOP) ?: ticksToTakeOff(player, leap, LAVA_HEIGHT)

    /** @param clear hauteur des pieds à partir de laquelle la lave ne compte plus */
    private fun ticksToTakeOff(player: EntityPlayer, leap: LavaMap.Step, clear: Double): Int? {
        val map = map ?: return null
        val run = Walk(player, WorldUtils.groundBelow(player))
        for (ticks in 0..MAX_RUN_TICKS) {
            if (isBurnt(map, run, leap, clear)) return null
            if (run.isOnGround && lands(map, run.copy(), leap, clear)) return ticks
            run.step(RUN)
        }
        return null
    }

    private fun lands(map: LavaMap, walk: Walk, leap: LavaMap.Step, clear: Double): Boolean {
        walk.step(JUMP)
        // La fin du passage, s'il est étroit, se fait en courant
        repeat(MAX_LEAP_TICKS) {
            if (isBurnt(map, walk, leap, clear)) return false
            if (walk.isOnGround && isPast(leap, walk.x, walk.z)) return true
            walk.step(RUN)
        }
        return false
    }

    private fun isBurnt(map: LavaMap, walk: Walk, leap: LavaMap.Step, clear: Double): Boolean {
        if (walk.y - walk.ground >= clear) return false
        for (x in floor(walk.x - BODY).toInt()..floor(walk.x + BODY).toInt()) {
            for (z in floor(walk.z - BODY).toInt()..floor(walk.z + BODY).toInt()) if (map.isLava(x, z) || isMiddle(leap, x, z)) return true
        }
        return false
    }

    /** Le milieu d'un passage étroit compte comme de la lave même s'il est encore libre : elle peut s'y refermer pendant le saut. */
    private fun isMiddle(leap: LavaMap.Step, x: Int, z: Int): Boolean =
        x * 2 == leap.from.x + leap.to.x && z * 2 == leap.from.z + leap.to.z

    private companion object {
        val LAVAS by lazy { setOf<Block>(Blocks.lava, Blocks.flowing_lava) }
        val WATERS by lazy { setOf<Block>(Blocks.water, Blocks.flowing_water) }

        val RUN = Walk.Input(1, 0, false)
        val JUMP = Walk.Input(1, 0, true)

        /** Une source de lave s'étale de trois blocs, et son niveau monte de deux à chaque bloc. */
        const val SPREAD = 3
        const val LEVELS_PER_BLOCK = 2
        const val FALLING = 8

        /** Une marche ordinaire se monte sans sauter, un bloc en sautant. */
        const val STEP = 0.6
        const val CLIMB = 1.0
        const val MAX_DROP = 3.0

        /** De plus près, s'il voit l'adversaire, il se bat au lieu de contourner l'eau. */
        const val FIGHT_DISTANCE = 4f

        /** Tour le plus long qu'il accepte de faire pour éviter un mur : au-delà, mieux vaut le casser ou monter dessus. */
        const val MAX_STRETCH = 1.4f
        const val MAX_EXTRA = 8f

        /** Derniers blocs de la ligne droite où un mur est forcément à côté de l'adversaire, pas devant lui. */
        const val BEHIND = 0.5

        /** Plus loin, l'eau aura le temps d'être reprise, et l'arc sert encore. */
        const val WATER_AHEAD = 7.0

        /** Sinon, à peine l'eau passée, l'approche en biais y ramène. */
        const val WATER_BESIDE = 2.5

        const val SEARCH_MS = 200L
        const val MAX_DISTANCE = 40f

        /** Plus loin, contourner la lave ne coûte rien. De près, il attend un peu que l'adversaire vienne. */
        const val FAR = 10f
        const val PATIENCE_MS = 2000L

        /** Prix d'un saut, en blocs de détour : un coup reçu en l'air ferait tomber dans la lave. */
        const val LEAP_COST = 3.0

        /** L'adversaire attend juste derrière : mieux vaut faire le tour. */
        const val GUARDED = 4.0
        const val GUARDED_COST = 6.0

        /** Place à garder avec la lave en coupant au plus court. */
        const val CLEARANCE = 0.6
        const val WALL_CLEARANCE = 0.1

        /** Blocs libres qu'il faut pour s'écarter du chemin. */
        const val SWAY_ROOM = 1.5

        /** À moins de ce nombre de blocs du milieu de sa case, il est au milieu. */
        const val CENTERED = 0.15

        /** De plus près, l'adversaire peut frapper : le garder dans le viseur. */
        const val WATCH_DISTANCE = 6f

        /** Part d'une direction à partir de laquelle une touche y aide : sinus de 22,5°. */
        const val KEY_SHARE = 0.38
        const val HOOKED_SHARE = 0.05

        /** Élan à prendre, en blocs, et écart permis avec l'axe du saut. */
        const val RUN_UP = 1.5
        const val IN_LINE = 0.25
        const val MAX_RUN_TICKS = 12
        const val TAKE_OFF_MS = 100
        const val MAX_LEAP_MS = 1500L
        const val MAX_LEAP_TICKS = 24
        const val LANDING = 0.3

        /** La moitié du corps, un peu élargie. */
        const val BODY = 0.32

        /** Les pieds au-dessus du bloc de lave, il ne l'effleure même pas : possible s'il n'y en a qu'un à passer. Sinon, juste au-dessus du liquide. */
        const val LAVA_TOP = 1.0
        const val LAVA_HEIGHT = 0.75
    }
}
