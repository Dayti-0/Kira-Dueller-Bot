package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.ScriptScope
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.FireAvoidance
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.block.Block
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.util.BlockPos
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Se sert des seaux : la lave sous les pieds de l'adversaire, l'eau sous les siens quand il brûle.
 *
 * L'eau est reprise aussitôt, et la lave quelques secondes plus tard : le même seau sert tout le duel.
 */
class Buckets {

    private val gesture = Script()
    private var lavaAt = 0L

    /** Pas de nouvel essai avant, pour les liquides qu'il n'a pas versés lui-même. */
    private var retryAt = 0L

    /** Vrai pendant le geste : la stratégie ne doit toucher ni au regard, ni à la main. */
    val isActive: Boolean
        get() = gesture.isRunning

    /** Vrai quand il ne doit pas bouger du tout, même pour sortir de la lave : il est en train de la reprendre. */
    var isStandingStill = false
        get() = field && isActive
        private set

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

    /**
     * Verse la lave là où l'adversaire va passer, et l'y laisse un moment. La reprendre aussitôt lui laissait les yeux baissés
     * une demi-seconde, juste quand l'adversaire se débat : en simulation, reprendre l'épée à la place fait gagner quatre
     * duels de plus sur cent, même si l'adversaire contourne la lave ou la vole.
     */
    fun pourLava(player: EntityPlayer, opponent: EntityPlayer) = pour(player, LAVA_LEFT_MS) { spotUnder(opponent) }

    /** Verse la lave en un point précis, comme par un trou dans ses planches, et la reprend dans le même geste : elle coulerait jusqu'à lui. */
    fun pourLava(player: EntityPlayer, point: Vec3) = pour(player, 0) { point }

    /**
     * Le point du mur, derrière la tête de l'adversaire collé contre lui, où la lave coulera sur lui : le seau vise les
     * blocs à travers les joueurs. Null s'il n'est pas collé, ou s'il s'éloigne.
     */
    fun wallBehind(player: EntityPlayer, opponent: EntityPlayer): Vec3? {
        val speed = opponent.getVelocity()
        if (hypot(speed.xCoord, speed.zCoord) > PINNED_SPEED) return null
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        val dx = opponent.posX - player.posX
        val dz = opponent.posZ - player.posZ
        val further = 1 + BEHIND / hypot(dx, dz).coerceAtLeast(BEHIND)
        val head = floor(opponent.posY + 0.01) + HEAD_HEIGHT
        val hit = mc.theWorld.rayTraceBlocks(eyes, Vec3(player.posX + dx * further, head, player.posZ + dz * further), false, true, false) ?: return null
        val cell = hit.blockPos.offset(hit.sideHit)
        val isOnHim = cell.x == floor(opponent.posX).toInt() && cell.z == floor(opponent.posZ).toInt() && cell.y == floor(head).toInt()
        return hit.hitVec.takeIf { isOnHim && isInReach(player, it) }
    }

    /** Verse la lave sur l'adversaire collé à un mur, à hauteur de ses yeux, et l'y laisse un moment. */
    fun pourLavaOnWall(player: EntityPlayer, opponent: EntityPlayer) = pour(player, LAVA_LEFT_MS) { wallBehind(player, opponent) }

    /** @param stayMs temps que la lave reste au sol, ou 0 pour la reprendre dans le même geste */
    private fun pour(player: EntityPlayer, stayMs: Int, spot: () -> Vec3?) = gesture.run {
        val slot = Inventory.find { it.item === Items.lava_bucket }
        takeInHand(slot)
        Movement.stopForward()
        lavaAt = Clock.now()
        val target = if (holdAim(MAX_AIM_MS, point = spot)) spot() else null
        if (target != null && isInReach(player, target)) {
            if (click(slot)) {
                val lava = remember(LAVAS, target, stayMs)
                if (stayMs == 0) {
                    yield(LAVA_STAY_MS)
                    scoop(player, lava)
                }
            }
        }
        release()
    }

    /**
     * Enferme l'adversaire dans son coin : une planche du côté le plus loin, la lave sur sa tête, qui le ralentit, la
     * dernière planche, puis l'eau par-dessus, qui change la lave en obsidienne, et une planche à la place de l'eau.
     * S'il en sort avant la fin, la lave est reprise.
     */
    fun trap(player: EntityPlayer, opponent: EntityPlayer, corner: Corner) = gesture.run {
        takeInHand(Inventory.find { Cover.isPlank(it) })
        Strafe.stop()
        Movement.stopForward()
        Movement.stopJumping()
        lavaAt = Clock.now()
        val isReady = corner.gaps.size <= 1 || plug(player, opponent, corner)
        val lava = if (isReady && corner.holds(opponent)) pourOnHead(player, corner) else null
        if (lava != null) {
            if (plug(player, opponent, corner)) pourAbove(player, corner, lava) else scoop(player, lava)
        }
        release()
    }

    /** Pose une planche dans le côté ouvert le plus loin. Vrai si c'est fait, et que l'adversaire n'est pas sorti. */
    private suspend fun ScriptScope.plug(player: EntityPlayer, opponent: EntityPlayer, corner: Corner): Boolean {
        Inventory.selectSlot(Inventory.find { Cover.isPlank(it) })
        val gaps = corner.gaps
        val gap = gaps.maxByOrNull { player.getDistanceSq(it) } ?: return true
        if (!corner.holds(opponent) || !holdAim(MAX_AIM_MS) { corner.gapSpot(gap, eyesOf(player), opponent) }) return false
        Mouse.rightClick(MAX_CLICK_MS)
        val isPlaced = waitUntil(MAX_CLICK_MS) { corner.gaps.size < gaps.size }
        Mouse.releaseRight()
        return isPlaced && corner.holds(opponent)
    }

    private suspend fun ScriptScope.pourOnHead(player: EntityPlayer, corner: Corner): Poured? {
        val slot = Inventory.find { it.item === Items.lava_bucket }
        Inventory.selectSlot(slot)
        if (!holdAim(MAX_AIM_MS) { corner.headSpot(eyesOf(player)) }) return null
        val spot = corner.headSpot(eyesOf(player)) ?: return null
        return if (click(slot)) remember(LAVAS, spot, TRAP_STAY_MS) else null
    }

    private suspend fun ScriptScope.pourAbove(player: EntityPlayer, corner: Corner, lava: Poured) {
        val slot = Inventory.find { it.item === Items.water_bucket }
        Inventory.selectSlot(slot)
        if (!holdAim(MAX_AIM_MS) { corner.aboveSpot(eyesOf(player)) } || !click(slot)) return
        // Le seau de lave est perdu, mais l'adversaire aussi
        poured -= lava
        // À la place de l'eau, au même endroit : à la nage, il sortirait par le haut
        Inventory.selectSlot(Inventory.find { Cover.isPlank(it) })
        waitForServer(player)
        Mouse.rightClick(MAX_CLICK_MS)
        waitUntil(MAX_CLICK_MS) { corner.isCapped }
    }

    // --- Reprendre ce qui est versé

    private class Poured(val liquid: Set<Block>, val near: BlockPos, var takeBackAt: Long, val expiresAt: Long) {
        var failures = 0
    }

    /** Tout ce qui est encore au sol : il peut devoir s'éteindre avant d'avoir repris sa lave, ou en verser une deuxième. */
    private val poured = ArrayList<Poured>()

    /** Jusque-là, l'eau versée dans la lave reste au sol. */
    private var soaksUntil = 0L

    private fun remember(liquid: Set<Block>, point: Vec3, stayMs: Int): Poured =
        Poured(liquid, BlockPos(point.xCoord, point.yCoord + 0.01, point.zCoord), Clock.now() + stayMs, Clock.now() + FORGET_MS).also { poured += it }

    /** Vrai s'il est temps de reprendre le liquide, et qu'il est à portée. */
    fun canTakeBack(player: EntityPlayer): Boolean = toTakeBack(player) != null

    private fun toTakeBack(player: EntityPlayer): Poured? {
        if (poured.isEmpty()) return null
        val now = Clock.now()
        poured.removeAll { now > it.expiresAt || now >= it.takeBackAt && source(it) == null }
        if (Inventory.find { it.item === Items.bucket } < 0) return null
        return poured.firstOrNull { now >= it.takeBackAt && source(it)?.let { spot -> isInReach(player, spot) } == true }
    }

    fun takeBack(player: EntityPlayer) = gesture.run {
        toTakeBack(player)?.let { scoop(player, it) }
        release()
    }

    /**
     * Vrai s'il a un seau vide et la source de lave à portée : la reprendre assèche la flaque où il brûle, et l'adversaire
     * n'a plus son seau. Mais s'il y a de l'eau autour, le dernier seau vide est pour elle : rempli de lave, il laisserait
     * le bot brûler jusqu'à la fin du duel.
     */
    fun canTakeLava(player: EntityPlayer): Boolean =
        canTake(player, LAVAS) && (hasWater || Inventory.count(Inventory.HOTBAR) { it.item === Items.bucket } > 1 || !isWaterAround(player))

    private fun isWaterAround(player: EntityPlayer): Boolean = sourcesAround(player, WATER_SEARCH, WATERS).isNotEmpty()

    /** Vrai s'il a un seau vide et une source d'eau à portée, la sienne ou celle de l'adversaire. */
    fun canTakeWater(player: EntityPlayer): Boolean = Clock.now() >= soaksUntil && canTake(player, WATERS)

    private fun canTake(player: EntityPlayer, liquid: Set<Block>): Boolean =
        Clock.now() >= retryAt && Inventory.find { it.item === Items.bucket } >= 0 && nearestSource(player, liquid) != null

    fun takeLava(player: EntityPlayer) = take(player, LAVAS)

    fun takeWater(player: EntityPlayer) = take(player, WATERS)

    private fun take(player: EntityPlayer, liquid: Set<Block>) = gesture.run {
        val slot = Inventory.find { it.item === Items.bucket }
        // Même manqué, le geste ne recommence pas tout de suite : il faut aussi se battre
        retryAt = Clock.now() + RETRY_MS
        nearestSource(player, liquid)?.let { first ->
            takeInHand(slot)
            // Sortir de sa case la ferait passer dans son dos : il faudrait alors se retourner pour la viser
            if (isNextTo(player, first)) {
                isStandingStill = true
                Strafe.stop()
                Movement.stopForward()
                Movement.stopJumping()
            }
            val isAimed = holdAim(URGENT_AIM_MS) { nearestSource(player, liquid) ?: first }
            if (isAimed) click(slot) else retryAt = Clock.now() + MISSED_AIM_MS
        }
        release()
    }

    private fun isNextTo(player: EntityPlayer, source: Vec3): Boolean =
        hypot(source.xCoord - player.posX, source.zCoord - player.posZ) < NEXT_TO

    private fun nearestSource(player: EntityPlayer, liquid: Set<Block>): Vec3? {
        val eyes = eyesOf(player)
        return sourcesAround(player, SEARCH, liquid)
            .map { Vec3(it.x + 0.5, it.y + SURFACE, it.z + 0.5) }
            .filter { isInReach(player, it) && WorldUtils.isClear(eyes, it) }
            .minByOrNull { it.squareDistanceTo(eyes) }
    }

    private fun sourcesAround(player: EntityPlayer, radius: Int, liquid: Set<Block>): List<BlockPos> {
        val feet = BlockPos(player.posX, player.posY + 0.01, player.posZ)
        return BlockPos.getAllInBox(feet.add(-radius, -1, -radius), feet.add(radius, 2, radius))
            .filter { block -> mc.theWorld.getBlockState(block).let { it.block in liquid && it.block.getMetaFromState(it) == 0 } }
    }

    private suspend fun ScriptScope.scoop(player: EntityPlayer, liquid: Poured) {
        val slot = Inventory.find { it.item === Items.bucket }
        if (slot < 0) return
        // Le serveur peut refuser le seau : si la source est encore là un peu plus tard, le bot y reviendra. Sans cette
        // pause, un geste manqué recommencerait sans fin, et le bot resterait à tourner sur place
        liquid.takeBackAt = Clock.now() + RETRY_MS
        takeInHand(slot)
        // En courant, il passerait au-dessus avant d'avoir baissé les yeux
        if (source(liquid)?.let { isNextTo(player, it) } == true) {
            Strafe.stop()
            Movement.stopForward()
        }
        val isAimed = holdAim(SCOOP_AIM_MS) { source(liquid)?.let { visiblePart(player, it) } ?: player.positionVector }
        val isDone = isAimed && source(liquid) != null && click(slot)
        if (!isDone && ++liquid.failures >= MAX_FAILURES) poured -= liquid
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

    /** Le milieu de la source, ou son bord du bas quand un bloc cache le reste : par un trou au ras du sol, lui seul se voit. */
    private fun visiblePart(player: EntityPlayer, source: Vec3): Vec3 {
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        val low = Vec3(
            player.posX.coerceIn(source.xCoord - LOW_EDGE, source.xCoord + LOW_EDGE), source.yCoord - LOW_EDGE,
            player.posZ.coerceIn(source.zCoord - LOW_EDGE, source.zCoord + LOW_EDGE)
        )
        return if (!WorldUtils.isClear(eyes, source) && WorldUtils.isClear(eyes, low)) low else source
    }

    /** Là où seront les pieds de l'adversaire quand le serveur recevra le clic. */
    private fun spotUnder(opponent: EntityPlayer): Vec3 {
        val step = opponent.getVelocity()
        return Vec3(opponent.posX + step.xCoord * LEAD_TICKS, WorldUtils.groundBelow(opponent), opponent.posZ + step.zCoord * LEAD_TICKS)
    }

    // --- L'eau

    /**
     * Verse l'eau à ses pieds, attend d'être éteint, puis la reprend. Près d'une lave, il la laisse un moment : reprise
     * aussitôt, la lave reviendrait sous ses pieds. En coulant, l'eau la change en pierre.
     *
     * Un coup reçu le fait voler un bloc ou deux plus loin : versée en l'air, l'eau tombait derrière lui une fois sur
     * cinq, l'adversaire la prenait, et il brûlait jusqu'à quinze secondes. Il attend donc de toucher le sol. Et si l'eau
     * tombe dans un trou, au bord duquel il se tient, il y marche.
     */
    fun extinguish(player: EntityPlayer) = gesture.run {
        val slot = Inventory.find { it.item === Items.water_bucket }
        takeInHand(slot)
        Strafe.stop()
        Movement.releaseJump()
        Movement.stopForward()
        Movement.stopBackward()
        lookDown(88..90)
        waitForServer(player)
        // Dans la lave, chaque tick compte, sauf si un coup l'en sort déjà
        waitUntil(MAX_FALL_MS) { !isThrown(player) && (isLanding(player) || FireAvoidance.isInLava(player)) }
        if (click(slot)) {
            val stayMs = if (FireAvoidance.isLavaNear(player)) LAVA_SOAK_MS else 0
            val mine = remember(WATERS, player.positionVector, stayMs)
            soaksUntil = Clock.now() + stayMs
            waitUntil(MAX_SOAK_MS) {
                val water = source(mine)
                if (water != null && !player.isInWater) Movement.walkTowards(player, water) else Movement.stopWalking()
                // Reprise par l'adversaire, elle n'éteindra plus rien
                !player.isBurning || water == null && !player.isInWater
            }
            Movement.stopWalking()
            if (stayMs == 0 && source(mine)?.let { isInReach(player, it) } == true) scoop(player, mine)
        }
        release()
    }

    /** Vrai au sol, ou s'il y sera au tick suivant. */
    private fun isLanding(player: EntityPlayer): Boolean =
        player.onGround || player.motionY < 0 && player.posY + player.motionY <= WorldUtils.groundBelow(player)

    private fun isThrown(player: EntityPlayer): Boolean = hypot(player.motionX, player.motionZ) > THROWN_SPEED

    // --- La source de l'adversaire

    /** Vrai pour la source que le bot a versée et pas encore reprise. */
    fun isMine(cell: BlockPos): Boolean = isActive || poured.any { it.near.distanceSq(cell) <= SPREAD * SPREAD }

    /** Vrai pendant qu'il va poser une planche sur la source de l'adversaire. */
    var isCovering = false
        get() = field && isActive
        private set

    /** Pose une planche sur cette source, après quelques pas s'il le faut : l'adversaire ne peut plus la reprendre. */
    fun cover(player: EntityPlayer, opponent: EntityPlayer, cell: BlockPos) = gesture.run {
        isCovering = true
        takeInHand(Inventory.find { Cover.isPlank(it) })
        Strafe.stop()
        Movement.stopJumping()
        waitUntil(MAX_STEPS_MS) {
            lookAt(player, OpponentSources.floorOf(player, cell))
            OpponentSources.isInReach(player, cell) || !OpponentSources.isStillThere(cell) || player.hurtTime > 0 || player.getDistanceToEntity(opponent) < GIVE_UP
        }
        Movement.stopForward()
        val isAimed = OpponentSources.isInReach(player, cell) &&
            holdAim(SCOOP_AIM_MS, { OpponentSources.isAimedAt(player, cell) }) { OpponentSources.floorOf(player, cell) }
        if (isAimed && OpponentSources.isStillThere(cell)) {
            Mouse.rightClick(MAX_CLICK_MS)
            waitUntil(MAX_CLICK_MS) { !OpponentSources.isStillThere(cell) }
        }
        isCovering = false
        release()
    }

    // --- Les gestes

    private fun takeInHand(slot: Int) {
        // De loin, le regard tourne au ralenti : baisser les yeux prendrait plus d'une seconde
        Aim.isHurried = true
        Mouse.stopClicking()
        Mouse.releaseRight()
        Aim.projectile = null
        Inventory.selectSlot(slot)
    }

    private fun release() {
        Mouse.releaseRight()
        Aim.isHurried = false
        isStandingStill = false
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

    /**
     * Attend que le regard soit parti au serveur : le jeu l'envoie une fois par tick, et un tick peut durer plus de 50 ms.
     * Un clic parti avant verserait le seau selon l'ancien regard. Le serveur le refuserait, mais le jeu montrerait un seau
     * vide, et le bot n'oserait plus s'en servir.
     */
    private suspend fun ScriptScope.waitForServer(player: EntityPlayer) {
        val tick = player.ticksExisted
        waitUntil(MAX_TICK_MS) { player.ticksExisted > tick }
    }

    /**
     * Suit [point] des yeux jusqu'à le tenir depuis un tick : le serveur se sert du dernier regard reçu.
     *
     * @param isExact ce que le regard doit encore vérifier, quand quelques degrés d'écart sont de trop
     */
    private suspend fun ScriptScope.holdAim(maxMs: Int, isExact: () -> Boolean = { true }, point: () -> Vec3?): Boolean {
        val player = mc.thePlayer ?: return false
        var since = NEVER
        return waitUntil(maxMs) {
            val isOn = point()?.let { lookAt(player, it) <= TOLERANCE } == true && isExact()
            if (!isOn) since = NEVER else if (since == NEVER) since = player.ticksExisted
            isOn && player.ticksExisted > since
        }
    }

    /** Tourne le regard vers [point]. Renvoie l'écart qui reste, en degrés. */
    private fun lookAt(player: EntityPlayer, point: Vec3): Float {
        val dx = point.xCoord - player.posX
        val dz = point.zCoord - player.posZ
        if (abs(dx) < SAME_CELL && abs(dz) < SAME_CELL) {
            // Sous ses pieds, la direction n'a plus de sens : la suivre le ferait tourner comme une toupie
            Aim.heldYaw = null
            Aim.heldPitch = STRAIGHT_DOWN
            return STRAIGHT_DOWN - player.rotationPitch
        }
        val yaw = Math.toDegrees(atan2(dz, dx)).toFloat() - 90f
        val pitch = -Math.toDegrees(atan2(point.yCoord - player.posY - player.eyeHeight, hypot(dx, dz))).toFloat()
        Aim.heldYaw = yaw
        Aim.heldPitch = pitch
        // Plus le regard est bas, moins le cap compte
        val turn = MathHelper.wrapAngleTo180_float(yaw - player.rotationYaw) * cos(Math.toRadians(pitch.toDouble())).toFloat()
        return hypot(turn, pitch - player.rotationPitch)
    }

    private fun eyesOf(player: EntityPlayer) = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)

    private fun isInReach(player: EntityPlayer, point: Vec3): Boolean =
        player.getDistance(point.xCoord, point.yCoord - player.eyeHeight, point.zCoord) <= REACH

    private companion object {
        const val LAVA = "bucketLava"
        const val WATER = "bucketWater"

        val LAVAS by lazy { setOf<Block>(Blocks.lava, Blocks.flowing_lava) }
        val WATERS by lazy { setOf<Block>(Blocks.water, Blocks.flowing_water) }

        /** Écart possible, en blocs, entre la case visée et celle où le liquide est tombé. */
        const val SPREAD = 2

        /** Rayon, en blocs, où chercher une source à prendre. */
        const val SEARCH = 4

        /** Rayon où l'eau vaut la peine d'y garder son dernier seau vide. */
        const val WATER_SEARCH = 8

        /** Portée d'un seau, avec une petite marge : cinq blocs depuis les yeux. */
        const val REACH = 4.7

        /** Retard de l'affichage, puis temps que met le clic à compter. */
        const val LEAD_TICKS = 5.0

        /** Temps que la lave reste sous l'adversaire avant que le bot pense à la reprendre. De 2 à 20 secondes, le gain est le même. */
        const val LAVA_LEFT_MS = 3000

        /** Temps que reste la lave reprise dans le même geste : l'adversaire prend feu dès qu'il la touche. */
        const val LAVA_STAY_MS = 100L

        /** Le piège pas fini, la lave se reprend après ce temps. */
        const val TRAP_STAY_MS = 1500

        /** Hauteur visée pour reprendre un liquide. */
        const val SURFACE = 0.5

        /** Collé au mur, il ne bouge plus, ou presque : blocs par tick. */
        const val PINNED_SPEED = 0.1

        /** Le mur touche son dos : il n'est pas plus loin que cela de son milieu. */
        const val BEHIND = 0.8

        /** Hauteur visée derrière lui, dans la case de sa tête. */
        const val HEAD_HEIGHT = 1.5

        /** Écart entre le milieu d'une source et le bord du bas à viser. */
        const val LOW_EDGE = 0.4

        const val TOLERANCE = 4f
        const val NEVER = -1

        /** Un jeu qui rame met plus longtemps à finir un tick, mais pas au point d'attendre sans fin. */
        const val MAX_TICK_MS = 250
        const val MAX_AIM_MS = 350

        /** Un coup reçu pendant le geste éloigne la source : il faut relever les yeux avant de la viser. */
        const val SCOOP_AIM_MS = 500

        /** Le temps de baisser les yeux jusqu'à ses pieds : manquer ce geste coûte une seconde de plus dans la lave. */
        const val URGENT_AIM_MS = 700
        const val MAX_CLICK_MS = 400
        const val MAX_SOAK_MS = 700

        /** Le temps de retomber après un coup. */
        const val MAX_FALL_MS = 600

        /** Plus vite que cela, en blocs par tick, il ne retombera pas là où il est. */
        const val THROWN_SPEED = 0.1

        /** L'eau gagne un bloc tous les cinq ticks : assez pour atteindre les laves voisines. */
        const val LAVA_SOAK_MS = 1000

        /** Le temps que le serveur montre si le liquide est repris. */
        const val RETRY_MS = 1000L

        /** Regard pas arrivé à temps : le clic n'est pas parti, il n'y a rien à attendre du serveur. */
        const val MISSED_AIM_MS = 150L

        /** Après tant d'essais manqués, tant pis pour ce seau : la réserve en contient un deuxième. */
        const val MAX_FAILURES = 3

        /** De plus près, en blocs, il s'arrête pour reprendre le liquide. */
        const val NEXT_TO = 1.5

        /** Pour aller couvrir une source : temps au plus, et distance de l'adversaire où il y renonce. */
        const val MAX_STEPS_MS = 1200
        const val GIVE_UP = 4.5f

        /** Le bot est dans la case de la source : il n'a qu'à regarder ses pieds. */
        const val SAME_CELL = 0.45
        const val STRAIGHT_DOWN = 90f

        /** Passé ce temps, le liquide est loin derrière. */
        const val FORGET_MS = 60_000L
    }
}
