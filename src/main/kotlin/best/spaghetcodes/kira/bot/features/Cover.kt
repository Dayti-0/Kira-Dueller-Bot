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
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.Extensions.scale
import best.spaghetcodes.kira.utils.Extensions.yaw
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import net.minecraft.util.BlockPos
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * S'abrite derrière ses planches quand l'adversaire tire sans arrêt.
 *
 * Pose deux planches l'une sur l'autre pendant qu'il bande son arc, puis une troisième en sautant : par-dessus deux
 * planches, une flèche tirée en plein saut ou de haut touche encore la tête. Sans flèches pour répondre,
 * il attend plus longtemps, et ferme aussi les côtés. Il reste derrière tant que l'adversaire
 * tire : ses flèches sont comptées. Dès qu'il s'arrête, le bot sort de côté et court vers lui, jusqu'au prochain abri s'il le faut.
 */
class Cover(private val watch: OpponentWatch) {

    private val gesture = Script()

    /** Pied de l'abri, ou null. */
    private var wall: BlockPos? = null
    private var builtAt = 0L
    private var waitFrom = 0L
    private var raisedAt = 0L
    private var widenedAt = 0L

    private var isPerched = false
    private var isDrawing = false
    private var drawnFor = 0L
    private var shotAt = 0L
    private var runUntil = 0L
    private var isRunning = false
    private var side = Side.random()

    /** Il pose ses planches : la stratégie ne doit toucher ni au regard, ni à la main. */
    val isBuilding: Boolean
        get() = gesture.isRunning

    /** Il est derrière ses planches. */
    val isHiding: Boolean
        get() = wall != null

    /**
     * À appeler à chaque passage, après [OpponentWatch.update]. Vrai quand la stratégie ne doit rien faire d'autre.
     *
     * @param isPerched il tire de haut et l'épée ne l'atteint pas : le bot s'abrite dès sa première flèche, et ne court pas vers
     * lui entre deux
     */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float, isPerched: Boolean = false): Boolean {
        this.isPerched = isPerched
        if (isBuilding) return true
        val now = Clock.now()
        watchShots(now)
        val wall = wall
        if (wall != null) {
            if (stays(player, opponent, wall, distance, now)) {
                if (canRaise(player, wall, now)) {
                    raise(player, wall)
                } else {
                    val side = nextSide(player, opponent, wall, now)
                    if (side != null) widen(player, side) else hide(player, opponent, wall)
                }
                return true
            }
            leave(now)
        }
        if (!isPerched && now < runUntil && distance >= FIGHT_DISTANCE) return run(player, opponent)
        stopRunning()
        if (!needsCover(player, opponent, distance)) return false
        val spot = spot(player, opponent) ?: return false
        build(player, spot)
        return true
    }

    /** L'adversaire est redescendu : rend le regard et les touches. */
    fun stop() {
        if (isBuilding) return
        if (isHiding) leave(Clock.now())
        stopRunning()
    }

    private fun watchShots(now: Long) {
        if (watch.isDrawingBow) {
            drawnFor = watch.drawnMs
        } else if (isDrawing && drawnFor >= SHOT_MS) {
            shotAt = now
            waitFrom = now
        }
        isDrawing = watch.isDrawingBow
    }

    /** Une flèche isolée s'esquive : l'abri est pour celui qui les enchaîne. */
    private fun needsCover(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean =
        watch.isDrawingBow && watch.drawnMs in REACTION_MS..LATEST_MS && (isPerched || Clock.now() - shotAt < VOLLEY_MS) &&
            distance in MIN_DISTANCE..(if (Inventory.count("arrow") > 0) MAX_DISTANCE else FAR) &&
            player.onGround && plankSlot() >= 0 && player.canEntityBeSeen(opponent) && !ArrowDefence.canReachBeforeShot(distance, watch.drawnMs)

    private fun plankSlot(): Int = Inventory.find { isPlank(it) && it.stackSize >= HEIGHT }

    // --- Poser les planches

    /** La case devant le bot qui cache le mieux l'adversaire, ou null s'il n'y en a pas de libre. */
    private fun spot(player: EntityPlayer, opponent: EntityPlayer): BlockPos? {
        val slide = player.getVelocity()
        val x = player.posX + slide.xCoord * SLIDE_TICKS
        val z = player.posZ + slide.zCoord * SLIDE_TICKS
        val towards = Vec3(opponent.posX - x, 0.0, opponent.posZ - z).normalize()
        val feet = BlockPos(x, WorldUtils.groundBelow(player) + 0.01, z)
        return BlockPos.getAllInBox(feet.add(-3, 0, -3), feet.add(3, 0, 3))
            .filter { cell ->
                val dx = cell.x + 0.5 - x
                val dz = cell.z + 0.5 - z
                maxOf(abs(dx), abs(dz)) > BODY_ROOM && dx * towards.xCoord + dz * towards.zCoord in WALL_DISTANCE && isFree(player, cell)
            }
            .minByOrNull { abs((it.x + 0.5 - x) * towards.zCoord - (it.z + 0.5 - z) * towards.xCoord) }
    }

    private fun isFree(player: EntityPlayer, cell: BlockPos): Boolean =
        (0 until HEIGHT).all { mc.theWorld.isAirBlock(cell.add(0, it, 0)) } &&
            WorldUtils.floorAt(player, cell.x, cell.z, cell.y.toDouble(), 0.0, 0.0) != null

    private fun build(player: EntityPlayer, cell: BlockPos) = gesture.run {
        Strafe.stop()
        Movement.releaseJump()
        Movement.stopForward()
        Mouse.stopClicking()
        Aim.projectile = null
        Aim.isHurried = true
        Inventory.selectSlot(plankSlot())
        val isBuilt = (0 until HEIGHT).all { place(player, cell.add(0, it, 0)) }
        Mouse.releaseRight()
        Aim.heldYaw = null
        Aim.heldPitch = null
        Aim.isHurried = false
        Inventory.select("sword")
        if (isBuilt) {
            wall = cell
            builtAt = Clock.now()
            waitFrom = builtAt
        }
        Movement.startForward()
    }

    /** La troisième planche se pose en sautant, la tête dehors : pas quand une flèche part ou arrive. */
    private fun canRaise(player: EntityPlayer, wall: BlockPos, now: Long): Boolean =
        player.onGround && now - raisedAt > RAISE_PAUSE_MS && watch.drawnMs < RAISE_BEFORE_MS && (watch.isDrawingBow || now - shotAt > FLIGHT_MS) &&
            mc.theWorld.isAirBlock(wall.up(HEIGHT)) && !mc.theWorld.isAirBlock(wall.up(HEIGHT - 1)) && Inventory.find { isPlank(it) } >= 0

    private fun raise(player: EntityPlayer, wall: BlockPos) = gesture.run {
        val top = Vec3(wall.x + 0.5, (wall.y + HEIGHT).toDouble(), wall.z + 0.5)
        raisedAt = Clock.now()
        Strafe.stop()
        Movement.stopForward()
        Movement.stopBackward()
        Mouse.stopClicking()
        Aim.isHurried = true
        Inventory.selectSlot(Inventory.find { isPlank(it) })
        Movement.singleJump(JUMP_MS)
        val isAbove = waitUntil(MAX_JUMP_MS) { lookAt(player, top) <= TOLERANCE && player.posY + player.eyeHeight > top.yCoord + ABOVE_TOP }
        if (isAbove) {
            Mouse.rightClick(MAX_CLICK_MS)
            waitUntil(MAX_CLICK_MS) { !mc.theWorld.isAirBlock(wall.up(HEIGHT)) || player.onGround }
            Mouse.releaseRight()
        }
        Aim.heldYaw = null
        Aim.heldPitch = null
        Aim.isHurried = false
        Inventory.select("sword")
    }

    /**
     * La case à fermer à côté du mur, ou null. Un joueur est plus large qu'une planche : une flèche qui en rase le bord
     * le touche. Avec des flèches, le bot ne reste pas assez longtemps pour que cela en vaille la peine.
     */
    private fun nextSide(player: EntityPlayer, opponent: EntityPlayer, wall: BlockPos, now: Long): BlockPos? {
        if (now - widenedAt < WIDEN_PAUSE_MS || !player.onGround || Inventory.count("arrow") > 0 || Inventory.find { isPlank(it) } < 0) return null
        val isAlongX = abs(opponent.posX - wall.x) < abs(opponent.posZ - wall.z)
        val sides = if (isAlongX) listOf(wall.east(), wall.west()) else listOf(wall.south(), wall.north())
        return sides.sortedBy { player.getDistanceSq(it) }
            .mapNotNull { foot -> (0 until HEIGHT).map { foot.up(it) }.firstOrNull { mc.theWorld.isAirBlock(it) } }
            .firstOrNull { !mc.theWorld.isAirBlock(it.down()) && topOf(player, it) != null }
    }

    /** Un point visible du bloc sous cette case, le plus près possible du milieu : le mur en cache une partie. */
    private fun topOf(player: EntityPlayer, cell: BlockPos): Vec3? {
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        return POINTS.flatMap { x -> POINTS.map { z -> Vec3(cell.x + x, cell.y + ABOVE_GROUND, cell.z + z) } }
            .filter { eyes.distanceTo(it) <= REACH && WorldUtils.isClear(eyes, it) }
            .minByOrNull { hypot(it.xCoord - cell.x - 0.5, it.zCoord - cell.z - 0.5) }
    }

    private fun widen(player: EntityPlayer, cell: BlockPos) = gesture.run {
        widenedAt = Clock.now()
        Strafe.stop()
        Movement.stopForward()
        Movement.stopBackward()
        Mouse.stopClicking()
        Aim.isHurried = true
        Inventory.selectSlot(Inventory.find { isPlank(it) })
        topOf(player, cell)?.let { place(player, cell, it, EDGE_TOLERANCE) }
        Aim.heldYaw = null
        Aim.heldPitch = null
        Aim.isHurried = false
        Inventory.select("sword")
    }

    /** Pose une planche dans cette case, en cliquant sur le dessus du bloc d'en dessous. */
    private suspend fun ScriptScope.place(
        player: EntityPlayer, cell: BlockPos, top: Vec3 = Vec3(cell.x + 0.5, cell.y.toDouble(), cell.z + 0.5), tolerance: Float = TOLERANCE
    ): Boolean {
        // Le regard part au serveur une fois par tick : un clic envoyé avant compterait avec l'ancien
        var since = NEVER
        val isAimed = waitUntil(MAX_AIM_MS) {
            val isOn = lookAt(player, top) <= tolerance
            if (!isOn) since = NEVER else if (since == NEVER) since = player.ticksExisted
            isOn && player.ticksExisted > since
        }
        if (!isAimed) return false
        Mouse.rightClick(MAX_CLICK_MS)
        val isPlaced = waitUntil(MAX_CLICK_MS) { !mc.theWorld.isAirBlock(cell) }
        Mouse.releaseRight()
        return isPlaced
    }

    private fun lookAt(player: EntityPlayer, point: Vec3): Float {
        val dx = point.xCoord - player.posX
        val dz = point.zCoord - player.posZ
        val yaw = Math.toDegrees(atan2(dz, dx)).toFloat() - 90f
        val pitch = -Math.toDegrees(atan2(point.yCoord - player.posY - player.eyeHeight, hypot(dx, dz))).toFloat()
        Aim.heldYaw = yaw
        Aim.heldPitch = pitch
        return hypot(MathHelper.wrapAngleTo180_float(yaw - player.rotationYaw), pitch - player.rotationPitch)
    }

    // --- Derrière l'abri

    private fun stays(player: EntityPlayer, opponent: EntityPlayer, wall: BlockPos, distance: Float, now: Long): Boolean {
        val isAway = hypot(wall.x + 0.5 - player.posX, wall.z + 0.5 - player.posZ) > MAX_GAP
        if (isAway || distance < FIGHT_DISTANCE || now - waitFrom > MAX_WAIT_MS || isHidingTooLong(now) || mc.theWorld.isAirBlock(wall)) return false
        // Il a tourné autour de l'abri
        if (abs(offset(player, opponent, wall)) > MAX_OFFSET) return false
        return watch.isDrawingBow || watch.usedBowWithin(if (isPerched) PERCHED_BOW_AWAY_MS else BOW_AWAY_MS)
    }

    /**
     * Tant qu'il peut répondre avec son arc, rester là laisserait l'adversaire tirer et manger sans risque. Sans flèches,
     * attendre qu'il ait vidé son carquois gagne plus souvent.
     */
    private fun isHidingTooLong(now: Long): Boolean = now - builtAt > MAX_HIDE_MS && Inventory.count("arrow") > 0

    /** Écart entre le bot et l'ombre de l'abri, vers la gauche de l'adversaire. */
    private fun offset(player: EntityPlayer, opponent: EntityPlayer, wall: BlockPos): Double {
        val toWall = Vec3(wall.x + 0.5 - opponent.posX, 0.0, wall.z + 0.5 - opponent.posZ).normalize()
        return (player.posX - opponent.posX) * toWall.zCoord - (player.posZ - opponent.posZ) * toWall.xCoord
    }

    private fun hide(player: EntityPlayer, opponent: EntityPlayer, wall: BlockPos) {
        Aim.heldYaw = null
        // Un pas en arrière, un pas en avant : immobile trop longtemps, le serveur le croirait parti
        val step = (Clock.now() - builtAt) % SWAY_MS
        if (step in SWAY_MS / 2 until SWAY_MS / 2 + STEP_MS) Movement.startBackward() else Movement.stopBackward()
        if (step >= SWAY_MS - STEP_MS) Movement.startForward() else Movement.stopForward()
        Movement.releaseJump()
        val offset = offset(player, opponent, wall)
        // Face à l'adversaire, sa gauche est à la droite du bot : il faut aller de l'autre côté
        if (abs(offset) > CENTERED) Strafe.towards(Side.left(offset > 0)) else Strafe.stop()
    }

    private fun leave(now: Long) {
        val hasShot = shotAt > builtAt
        Movement.stopBackward()
        wall = null
        side = side.opposite
        runUntil = now + if (hasShot) RUN_MS else SHORT_RUN_MS
    }

    /** Sort de côté, puis court vers l'adversaire en sautant. */
    private fun run(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        isRunning = true
        val towards = Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).normalize()
        fun way(side: Side, angle: Double) = towards.rotateLeft(if (side == Side.LEFT) angle else -angle)
        // Derrière un mur élargi, il faut partir plus de côté
        val angle = RUN_ANGLES.firstOrNull { WorldUtils.hasRoom(player, way(side, it), 2) || WorldUtils.hasRoom(player, way(side.opposite, it), 2) } ?: RUN_ANGLES.first()
        if (!WorldUtils.hasRoom(player, way(side, angle), 2) && WorldUtils.hasRoom(player, way(side.opposite, angle), 2)) side = side.opposite
        val way = way(side, angle)
        Aim.heldYaw = way.yaw
        Strafe.stop()
        Movement.stopBackward()
        Movement.startForward()
        Movement.startSprinting()
        val isAligned = abs(MathHelper.wrapAngleTo180_float(way.yaw - player.rotationYaw)) < JUMP_ANGLE
        if (isAligned) Movement.startJumping() else Movement.stopJumping()
        return true
    }

    /** Rend le regard et les touches à la stratégie. */
    private fun stopRunning() {
        runUntil = 0L
        if (!isRunning) return
        isRunning = false
        Aim.heldYaw = null
        Movement.stopJumping()
    }

    companion object {
        private val PLANKS: Item? by lazy { Item.getItemFromBlock(Blocks.planks) }

        fun isPlank(stack: ItemStack): Boolean = stack.item === PLANKS

        /** Ce joueur se tient sur des planches, même tout au bord. */
        fun isUnder(player: EntityPlayer): Boolean {
            val box = player.entityBoundingBox
            return listOf(box.minX, box.maxX).any { x ->
                listOf(box.minZ, box.maxZ).any { z -> mc.theWorld.getBlockState(BlockPos(x, player.posY - 0.5, z)).block === Blocks.planks }
            }
        }

        /** Deux planches cachent tout le corps à un tireur au sol. */
        private const val HEIGHT = 2

        /** Au début du tir suivant, une fois la flèche d'avant tombée, il reste le temps de sauter et de redescendre. */
        private const val RAISE_BEFORE_MS = 350L
        private const val FLIGHT_MS = 600L
        private const val RAISE_PAUSE_MS = 1000L
        private const val JUMP_MS = 100
        private const val MAX_JUMP_MS = 500

        /** Une planche à la fois sur les côtés : entre deux, il se replace au milieu. */
        private const val WIDEN_PAUSE_MS = 400L
        private val POINTS = listOf(0.5, 0.3, 0.7, 0.15, 0.85)
        private const val ABOVE_GROUND = 0.02
        private const val EDGE_TOLERANCE = 2f
        private const val REACH = 4.3

        /** De plus bas, les yeux ne voient pas le dessus de la deuxième planche. */
        private const val ABOVE_TOP = 0.3

        /** Celui qui reprend l'arc si peu de temps après une flèche les enchaîne. */
        private const val VOLLEY_MS = 4000L

        /** Une flèche tirée plus tôt ne fait presque pas de dégâts. */
        private const val SHOT_MS = 400L

        /** Temps de réaction, puis moment à partir duquel l'abri serait fini trop tard. */
        private const val REACTION_MS = 150L
        private const val LATEST_MS = 700L

        /** De plus près, autant aller frapper. */
        private const val MIN_DISTANCE = 9f
        private const val FIGHT_DISTANCE = 7f

        /** Plus loin, il esquive mieux, et répond avec son arc. Sans flèches, il s'abrite aussi de très loin. */
        private const val MAX_DISTANCE = 18f
        private const val FAR = 45f

        /** Le temps de s'arrêter, et la place du corps. */
        private const val SLIDE_TICKS = 2.0
        private const val BODY_ROOM = 0.95
        private val WALL_DISTANCE = 0.9..2.4

        private const val TOLERANCE = 5f
        private const val NEVER = -1
        private const val MAX_AIM_MS = 400
        private const val MAX_CLICK_MS = 400

        /** Au-delà, l'abri ne cache plus rien. */
        private const val MAX_GAP = 3.0
        private const val MAX_OFFSET = 1.2
        private const val CENTERED = 0.12
        private const val SWAY_MS = 3000L
        private const val STEP_MS = 200L

        /** Il garde la corde tendue en attendant que le bot sorte : inutile d'attendre plus que lui. */
        private const val MAX_WAIT_MS = 4000L

        /** Celui qui tire sans arrêt le garderait là pendant des dizaines de secondes. */
        private const val MAX_HIDE_MS = 2000L
        private const val BOW_AWAY_MS = 300L

        /** Perché, il range souvent son arc entre deux flèches, et le bot n'a rien à gagner à sortir plus tôt. */
        private const val PERCHED_BOW_AWAY_MS = 3000L

        /** Une course assez longue pour gagner du terrain, assez courte pour s'abriter avant la flèche suivante. */
        private const val RUN_MS = 900L
        private const val SHORT_RUN_MS = 400L
        private val RUN_ANGLES = listOf(35.0, 60.0, 90.0)
        private const val JUMP_ANGLE = 25f
    }
}
