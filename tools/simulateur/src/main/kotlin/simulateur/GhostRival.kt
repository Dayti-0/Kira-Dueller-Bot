package simulateur

import net.minecraft.block.material.Material
import net.minecraft.client.multiplayer.WorldClient
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.item.ItemAppleGold
import net.minecraft.item.ItemStack
import net.minecraft.util.BlockPos
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import java.util.SplittableRandom
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/**
 * Rejoue un vrai adversaire de Kira. À chaque instant, il cherche dans son duel enregistré le moment qui ressemble le plus à
 * ce qu'il voit, puis refait ce que l'adversaire a fait ensuite : ses pas, sa visée, ses clics, ses objets. Quand la suite
 * n'est plus la même, parce que Kira a joué autrement, il cherche un autre moment. Les autres duels complètent le sien.
 */
class GhostRival(server: Server, self: ServerPlayer, world: WorldClient, private val style: Style, private val ghost: Ghost) : Client(server, self, world) {

    private var source = ghost
    private var row = 0
    private var mirror = 1f
    private var since = 0
    private var ticks = 0

    /** Écart de visée gardé du moment précédent : la main passe de l'un à l'autre sans sauter. */
    private var leftYaw = 0.0
    private var steadyFor = 0
    private var steadySide = 0.0
    private var leftPitch = 0.0
    private val places = ArrayDeque<Vec3>()

    private var myLevel = self.y
    private var hisLevel = self.other.y

    private var hurtAgo = 30
    private var hisHurtAgo = 30
    private var castAgo = 30
    private var heldFor = 0
    private var lastKind = 0
    private var headAt = -100
    private var headLife = (HEAD_LIFE + Chance.nextGaussian() * HEAD_SPREAD).coerceIn(1.5, 14.0)
    private var douseAt = 0
    private var burnAt = 0
    private var eatsUntil = 0
    private var applesLeft = 0
    private var stuck = 0
    private var isDashing = false
    private var chases = false

    /** L'erreur de visée de la flèche en cours, en degrés. */
    private var missYaw = 0.0
    private var missPitch = 0.0

    /** Fin du vol de son hameçon : il garde la canne en main jusque-là, sauf si Kira est touchée avant. */
    private var landsAt = 0
    private val isFlying get() = ticks < landsAt && hisHurtAgo > castAgo

    override fun tick() {
        ticks++
        since++
        hurtAgo = if (me.hurtTime == FRESH) 0 else minOf(30, hurtAgo + 1)
        hisHurtAgo = if (him.hurtTime == FRESH) 0 else minOf(30, hisHurtAgo + 1)
        castAgo = minOf(30, castAgo + 1)
        places.addLast(Vec3(me.posX, me.posY, me.posZ))
        if (places.size > HAND_TICKS + 1) places.removeFirst()

        myLevel += CALM * (me.posY - myLevel)
        hisLevel += CALM * (him.posY - hisLevel)
        row++
        val look = look()
        if (mustSearch(look)) search(look)
        seesSide()
        aim()
        if (heals() || dines() || douses() || steals() || burns() || ignites() || ambushes()) return
        val isHolding = hold()
        act(isHolding)
    }

    /**
     * Une tête se mange d'un clic, en deux ticks : trop peu pour la retrouver par ressemblance. Dans les vrais duels, il la
     * mange vers six points de vie, parfois deux, parfois dix.
     */
    private fun heals(): Boolean {
        if (headAt + 2 > ticks) { move(uses = false); return true }
        if (me.health + me.absorptionAmount > headLife || ticks - headAt < HEAD_PAUSE || me.isUsingItem || isFlying || !has(HEAD)) return false
        headAt = ticks
        headLife = (HEAD_LIFE + Chance.nextGaussian() * HEAD_SPREAD).coerceIn(1.5, 14.0)
        me.inventory.currentItem = slotOf(HEAD)
        rightClick()
        move(uses = false)
        return true
    }

    /**
     * En OP, une pomme en or remplace la tête : ses adversaires en mangent quatre ou cinq par duel, vers neuf points de vie, dès
     * que Kira est un peu loin. Les duels d'UHC, où la tête suffit, n'en montrent pas assez.
     */
    private fun dines(): Boolean {
        if (!Kit.isOp) return false
        if (mealUntil <= ticks) {
            if (me.health + me.absorptionAmount > mealLife || far !in MEAL_RANGE || hurtAgo < 3 || me.isUsingItem || isFlying || !has(APPLE)) return false
            mealUntil = ticks + MEAL_TICKS
            mealLife = nextMealLife()
            applesLeft = me.inventory.mainInventory[slotOf(APPLE)]?.stackSize ?: 0
        }
        if (!has(APPLE) || (me.inventory.mainInventory[slotOf(APPLE)]?.stackSize ?: 0) < applesLeft) { mealUntil = 0; return false }
        me.inventory.currentItem = slotOf(APPLE)
        move(uses = true)
        return true
    }
    private var mealUntil = 0
    private var mealLife = if (Kit.isOp) nextMealLife() else 0.0
    private fun nextMealLife() = (MEAL_LIFE + Chance.nextGaussian() * MEAL_SPREAD).coerceIn(4.0, 15.0)

    /** En feu et sans Kira sur lui, il verse son eau à ses pieds, puis la reprend. */
    private fun douses(): Boolean {
        if (douseAt == 0) {
            if (!me.isBurning || !has(WATER) || me.isUsingItem || hypot(him.posX - me.posX, him.posZ - me.posZ) < DOUSE_DISTANCE || Chance.nextDouble() > DOUSE) return false
            douseAt = ticks
        }
        val since = ticks - douseAt
        me.rotationPitch = 89f
        when (since) {
            0 -> me.inventory.currentItem = slotOf(WATER)
            2 -> rightClick()
            DOUSE_TICKS -> { rightClick(); douseAt = 0 }
        }
        play(isUseDown = false, holdsSprint = false) { moveForward = 0f; moveStrafe = 0f; jump = false }
        return true
    }

    /**
     * Une source de lave à portée et un seau vide : il la prend, et l'a pour lui. Kira reprenait toujours la sienne aussitôt,
     * donc aucun vrai duel ne dit combien le feraient : « -Dthieves » donne sa chance d'y penser à chaque tick.
     */
    private fun steals(): Boolean {
        if (!Kit.isUhc || THIEVES <= 0) return false
        if (stealAt == 0) {
            if (!has(EMPTY) || me.isUsingItem || isFlying || ticks < eatsUntil || sourceNear(Material.lava) == null || Chance.nextDouble() > THIEVES) return false
            stealAt = ticks
        }
        val lava = sourceNear(Material.lava)
        if (lava == null || !has(EMPTY) || ticks - stealAt > LAVA_TICKS + 2) { stealAt = 0; return false }
        me.inventory.currentItem = slotOf(EMPTY)
        val to = Vec3(lava.x + 0.5 - me.posX, lava.y + 0.5 - me.posY - EYES, lava.z + 0.5 - me.posZ)
        turnTo(straightYaw(to), straightPitch(to))
        if (ticks - stealAt >= LAVA_TICKS) { rightClick(); stealAt = 0 }
        move(uses = false)
        return true
    }
    private var stealAt = 0

    /**
     * En Classic, quatre adversaires sur six attendent Kira l'arc bandé, entre deux échanges, et lâchent la corde quand elle arrive
     * sur eux. Dans les duels d'UHC, ce geste est trop rare pour se retrouver assez souvent.
     */
    private fun ambushes(): Boolean {
        if (Kit.isOp || isSpammer) return spamsBow()
        if (!isAmbushing) {
            if (!isArcher || far !in AMBUSH || hurtAgo < 4 || me.isUsingItem || isFlying || !has(BOW) || Chance.nextDouble() > AMBUSHES) return false
            isAmbushing = true
        }
        val drawn = if (isDrawing) me.itemInUseDuration else 0
        isAmbushing = drawn < AMBUSH_DRAW && (drawn < patience || far > POINT_BLANK) && has(BOW)
        me.inventory.currentItem = slotOf(BOW)
        play(isUseDown = isAmbushing, holdsSprint = false) { moveForward = 0f; moveStrafe = done(Ghost.Done.LEFT) * mirror; jump = false }
        return true
    }
    private var isAmbushing = false
    private val isArcher = Kit.isClassic && Chance.nextDouble() < ARCHERS

    /**
     * En OP, deux adversaires sur huit enchaînent les flèches dès que Kira est un peu loin, en reculant : l'arc est presque à fond
     * à chaque fois, et la flèche suivante s'encoche aussitôt. Une épée qui touche les arrête. En UHC, seulement sur demande : un
     * adversaire y a tiré ainsi toutes les 0,8 seconde, l'arc à peine plus qu'à moitié bandé.
     */
    private fun spamsBow(): Boolean {
        if (!isSpammer || ticks < eatsUntil) return false
        if (volley == 0) {
            if (far !in AMBUSH_OP || hurtAgo < 4 || me.isUsingItem || isFlying || !has(BOW) || Chance.nextDouble() > VOLLEYS) return false
            volley = 1 + Chance.nextInt(VOLLEY_LENGTH)
            patience = drawOf()
            pauseUntil = 0
        }
        if (!has(BOW) || far < SWORD_RANGE) { volley = 0; isAmbushing = false; return false }
        me.inventory.currentItem = slotOf(BOW)
        if (isDrawing && me.itemInUseDuration >= patience) {
            volley--
            patience = drawOf()
            pauseUntil = ticks + VOLLEY_PAUSE.first + Chance.nextInt(VOLLEY_PAUSE.last - VOLLEY_PAUSE.first + 1)
        }
        isAmbushing = ticks >= pauseUntil && volley > 0
        play(isUseDown = isAmbushing, holdsSprint = false) { moveForward = -1f; moveStrafe = done(Ghost.Done.LEFT) * mirror; jump = false }
        return true
    }
    private val isSpammer = (Kit.isOp || Kit.isUhc && SPAMMERS > 0) && Chance.nextDouble() < SPAMMERS
    private var volley = 0
    private var pauseUntil = 0
    private fun drawOf() = VOLLEY_DRAW.first + Chance.nextInt(VOLLEY_DRAW.last - VOLLEY_DRAW.first + 1)

    /**
     * Sa lave sous les pieds de Kira, aussi souvent que les vrais. Rejouer leurs gestes ne suffirait pas : ils visent un endroit
     * précis, et une lave versée à côté n'est plus un danger. Il sait mieux qu'eux où elle est, mais la touche comme eux : une
     * fois sur deux. Quatre fois sur cinq, les vrais laissent leur lave par terre.
     */
    private fun burns(): Boolean {
        // Un repas l'a coupé, ou la lave vient d'être reprise
        if (burnAt != 0 && (!has(LAVA) || ticks - burnAt > LAVA_TICKS)) burnAt = 0
        if (burnAt == 0) {
            if (!has(LAVA) || me.isUsingItem || isFlying || ticks < eatsUntil || hypot(him.posX - me.posX, him.posZ - me.posZ) !in LAVA_DISTANCE || Chance.nextDouble() > BURN) return false
            burnAt = ticks
        }
        me.inventory.currentItem = slotOf(LAVA)
        val to = Vec3(
            self.other.x + (him.posX - him.prevPosX) * LAVA_LEAD - me.posX, floor(him.entityBoundingBox.minY) + 0.1 - me.posY - EYES,
            self.other.z + (him.posZ - him.prevPosZ) * LAVA_LEAD - me.posZ
        )
        turnTo(straightYaw(to), straightPitch(to))
        if (ticks - burnAt >= LAVA_TICKS) { rightClick(); burnAt = 0 }
        move(uses = false)
        return true
    }

    /**
     * En OP, un adversaire sur deux pose du feu devant Kira qui arrive, puis garde le briquet en main un moment. Kira l'a traversé
     * les deux fois, dans les vrais duels.
     */
    private fun ignites(): Boolean {
        if (!isArsonist) return false
        if (flintAt == 0) {
            if (ticks < nextFlint || him.isBurning || me.isUsingItem || isFlying || far !in FLINT_DISTANCE || !has(FLINT)) return false
            flintAt = ticks
            nextFlint = ticks + FLINT_PAUSE + Chance.nextInt(FLINT_PAUSE)
        }
        val since = ticks - flintAt
        if (since >= FLINT_TICKS) { flintAt = 0; return false }
        me.inventory.currentItem = slotOf(FLINT)
        if (since <= FLINT_CLICK) {
            val reach = (far - FLINT_LEAD).coerceIn(1.0, 3.5)
            turnTo(straightYaw(Vec3(him.posX - me.posX, 0.0, him.posZ - me.posZ)), Math.toDegrees(kotlin.math.atan2(EYES, reach)))
            if (since == FLINT_CLICK) rightClick()
        }
        move(uses = false)
        return true
    }
    private val isArsonist = Kit.isOp && Chance.nextDouble() < ARSONISTS
    private var flintAt = 0
    private var nextFlint = if (isArsonist) Chance.nextInt(FLINT_PAUSE) else 0

    private fun turnTo(yaw: Double, pitch: Double) {
        me.rotationYaw += MathHelper.wrapAngleTo180_double(yaw - me.rotationYaw).coerceIn(-MAX_TURN, MAX_TURN).toFloat()
        me.rotationPitch = (me.rotationPitch + (pitch - me.rotationPitch).coerceIn(-MAX_TURN, MAX_TURN)).coerceIn(-90.0, 90.0).toFloat()
    }

    private fun done(field: Int) = source.get(field, row)
    private val far get() = hypot(him.posX - me.posX, him.posZ - me.posZ)

    /** En Classic, il lâche sa flèche au moment où Kira arrive sur lui. Peu tirent de loin : il n'y en a que cinq. */
    private val isPointBlank get() = Kit.isClassic && isDrawing && far < POINT_BLANK && me.itemInUseDuration >= patience

    /** Ticks pendant lesquels il bande au moins son arc avant de lâcher sur Kira : souvent trop peu pour un coup critique. */
    private var patience = POINT_BLANK_DRAW.first
    private val snipes = Kit.isClassic && Chance.nextDouble() < SNIPERS

    // --- Ce qu'il voit

    private val heldKind: Int
        get() = kind(me.heldItem)

    private fun kind(stack: ItemStack?): Int = when (stack?.item) {
        Items.diamond_sword -> SWORD
        Items.fishing_rod -> ROD
        Items.bow -> BOW
        Items.golden_apple -> APPLE
        Items.skull -> HEAD
        Items.lava_bucket -> LAVA
        Items.water_bucket -> WATER
        Items.bucket -> EMPTY
        Items.diamond_axe -> AXE
        Items.flint_and_steel -> FLINT
        Item.getItemFromBlock(Blocks.planks) -> PLANKS
        else -> OTHER
    }

    /** D'où part son regard jusqu'à Kira. Les yeux suivent à peine les sauts : ils gardent à peu près la hauteur du sol de chacun. */
    private fun aimedAt(): Vec3 {
        val from = places.first()
        val height = hisLevel + HIS_JUMPS * (him.posY - hisLevel) - myLevel - MY_JUMPS * (me.posY - myLevel)
        return Vec3(him.posX - from.xCoord, height + CHEST - EYES, him.posZ - from.zCoord)
    }

    private fun straightYaw(way: Vec3) = Math.toDegrees(atan2(way.zCoord, way.xCoord)) - 90
    private fun straightPitch(way: Vec3) = -Math.toDegrees(atan2(way.yCoord, hypot(way.xCoord, way.zCoord).coerceAtLeast(0.3)))

    private fun look(): Look {
        val dx = him.posX - me.posX
        val dz = him.posZ - me.posZ
        val far = hypot(dx, dz).coerceAtLeast(0.05)
        val tx = dx / far
        val tz = dz / far
        fun towards(x: Double, z: Double) = x * tx + z * tz
        fun left(x: Double, z: Double) = x * tz - z * tx
        val hisX = him.posX - him.prevPosX
        val hisZ = him.posZ - him.prevPosZ
        val myX = me.posX - me.prevPosX
        val myZ = me.posZ - me.prevPosZ
        // La canne gardée en main le temps du vol ne compte pas : il se voit déjà avec l'objet d'après
        val kind = if (ticks <= landsAt && ticks > 1) wanted(source, row) else heldKind
        heldFor = if (kind == lastKind) minOf(30, heldFor + 1) else 0
        lastKind = kind
        val way = aimedAt()
        val s = Ghost.Seen
        return Look.of {
            when (it) {
                s.DISTANCE -> far * 100
                s.HIS_SPEED -> -towards(hisX, hisZ) * 1000
                s.HIS_SIDE -> left(hisX, hisZ) * 1000
                s.SPEED -> towards(myX, myZ) * 1000
                s.SIDE -> left(myX, myZ) * 1000
                s.HURT -> hurtAgo
                s.HIS_HURT -> hisHurtAgo
                s.ITEM -> kind
                s.HELD_FOR -> heldFor
                s.HOOK -> if (me.fishEntity != null) 1 else 0
                s.CAST_AGO -> castAgo
                s.HIS_ITEM -> kind(him.heldItem)
                s.HIS_USE -> if (him.isUsingItem) 1 else 0
                s.HIS_HOOK -> if (him.fishEntity != null) 1 else 0
                s.GROUND -> if (me.onGround) 1 else 0
                s.HEIGHT -> (him.posY - me.posY) * 100
                s.LIFE -> (me.health + me.absorptionAmount) * 10
                s.HIS_LIFE -> (him.health + him.absorptionAmount) * 10
                s.FIRE -> if (me.isBurning) 1 else 0
                Ghost.Done.YAW -> MathHelper.wrapAngleTo180_double(me.rotationYaw - straightYaw(way)) * 10
                Ghost.Done.CLICK -> if (me.isSwingInProgress) 1 else 0
                Ghost.Done.PITCH -> (me.rotationPitch - straightPitch(way)) * 10
                else -> 0
            }.toDouble().roundToInt()
        }
    }

    // --- Le moment qui ressemble

    private fun mustSearch(look: Look): Boolean {
        if (row >= source.size - 1 || ticks == 1) return true
        if (!has(wanted(source, row))) return true
        if (isFlying) return false
        // Un repas ou un seau commencé se finit, quoi qu'il arrive autour
        if (ticks < eatsUntil || done(Ghost.Seen.ITEM) in BUCKETS && since < LONGEST) return false
        if (since < SHORTEST) return false
        // Une flèche encochée part, sauf si Kira arrive sur lui
        if (isDrawing && (Kit.isClassic || far > TOO_CLOSE) && me.itemInUseDuration < LONGEST_DRAW) return false
        // Un lancer préparé part : la canne sort, et l'hameçon suit un ou deux ticks plus tard
        if (since < LONGEST && (row..minOf(row + CAST_TICKS, source.size - 1)).any { source.get(Ghost.Done.ACT, it) == Ghost.CAST }) return false
        if (hurtAgo <= 1 || hisHurtAgo <= 1) return true
        if (since % STEP != 0) return false
        return since >= LONGEST || look.distanceTo(source.looks, row, mirror) > STRANGER
    }

    private fun search(look: Look) {
        val canHold = BooleanArray(KINDS) { it != LAVA && has(it) }
        val life = me.health + me.absorptionAmount
        val found = Best()
        // Le moment présent a l'avantage : changer d'idée à tout instant ne ressemble à personne
        if (row < source.size - 1 && ticks > 1 && canHold[wanted(source, row)]) found.offer(look.distanceTo(source.looks, row, mirror) - LOYALTY, source, row, mirror)
        fun visit(other: Ghost, at: Int, malus: Float) {
            if (at >= other.size - SHORTEST) return
            val base = other.looks.base(look, at, found.worst - malus) + malus
            if (base >= found.worst) return
            val item = wanted(other, at + 1)
            // Avec cinq flèches, l'arc ne sert pas comme en UHC : en Classic, la corde se tend surtout quand Kira arrive
            if (item == BOW && !other.isLocal) return
            if (!canHold[item] || item == APPLE && life - other.get(Ghost.Seen.LIFE, at) / 10f > WOUNDED) return
            for (m in MIRRORS) {
                val cost = base + other.looks.sides(look, at, m)
                if (cost < found.worst) found.offer(cost, other, at, m)
            }
        }
        for (at in 0 until ghost.size) visit(ghost, at, 0f)
        // Un moment où il tenait un autre objet ne ressemble jamais assez : autant ne tirer que parmi ceux du même objet
        fun drawFrom(pool: Pool, count: Int) {
            val same = pool.holding(look.item)
            val quick = SplittableRandom(Chance.nextLong())
            repeat((count * same.share + Chance.nextDouble()).toInt()) {
                val moment = same.draw(quick)
                val other = moment.ghost
                if (other !== ghost) visit(other, moment.row, if (other.isLocal && !ghost.isLocal && far < LOCAL_RANGE) LOCAL_MALUS else if (other.beatKira == ghost.beatKira) STRANGER_MALUS else STRANGER_MALUS * 2)
            }
        }
        // Ce que font les joueurs du mode simulé passe avant : leur équipement est le même. De loin, ils sont trop peu : tous
        // joueraient comme le seul d'entre eux qui s'est arrêté en chemin.
        val locals = if (Ghost.locals.isNotEmpty() && (far < LOCAL_RANGE || heldKind == BOW)) OTHERS / 2 else 0
        if (locals > 0) drawFrom(Ghost.localPool, locals)
        drawFrom(Ghost.pool, OTHERS - locals)
        found.pick()?.let { (_, other, at, side) ->
            if (other === source && at == row) { since = 0; return }
            source = other
            row = minOf(at + 1, other.size - 1)
            mirror = side
            since = 0
            val way = aimedAt()
            leftYaw = MathHelper.wrapAngleTo180_double(me.rotationYaw - straightYaw(way) - mirror * done(Ghost.Done.YAW) / 10.0)
            leftPitch = me.rotationPitch - straightPitch(way) - done(Ghost.Done.PITCH) / 10.0
        }
    }

    private data class Match(val cost: Float, val ghost: Ghost, val row: Int, val mirror: Float)

    /** Les quelques moments les plus ressemblants : il en tire un au hasard, les meilleurs plus souvent. */
    private class Best {
        private val kept = ArrayList<Match>(KEPT + 1)
        val worst get() = if (kept.size < KEPT) 1e9f else kept.last().cost

        fun offer(cost: Float, ghost: Ghost, row: Int, mirror: Float) {
            val at = kept.indexOfFirst { it.cost > cost }.let { if (it < 0) kept.size else it }
            kept.add(at, Match(cost, ghost, row, mirror))
            if (kept.size > KEPT) kept.removeAt(KEPT)
        }

        fun pick(): Match? {
            val least = kept.firstOrNull()?.cost ?: return null
            val weights = kept.map { Math.exp((least - it.cost).toDouble()) }
            var left = Chance.nextDouble() * weights.sum()
            return kept[weights.indexOfFirst { left -= it; left <= 0 }.coerceAtLeast(0)]
        }
    }

    // --- Ses gestes

    private fun aim() {
        leftYaw *= SETTLE
        leftPitch *= SETTLE
        val isRodNext = wanted(source, row) == ROD
        val way = aimedAt().let { if (isRodNext) ahead(it) else it }
        val steady = if (heldKind == SWORD) AIM else if (isRodNext) ROD_AIM else 1.0
        var yaw = straightYaw(way) + steady * (mirror * done(Ghost.Done.YAW) / 10.0 + leftYaw)
        var pitch = straightPitch(way) + done(Ghost.Done.PITCH) / 10.0 + leftPitch
        if (isDrawing && me.itemInUseDuration <= 1) {
            missYaw = Chance.nextGaussian() * MISS_YAW
            missPitch = Chance.nextGaussian() * MISS_PITCH
            if (Kit.isClassic) patience = POINT_BLANK_DRAW.first + Chance.nextInt(POINT_BLANK_DRAW.last - POINT_BLANK_DRAW.first + 1)
        }
        if (isShootingSoon()) shot().let { yaw = it.first; pitch = it.second }
        // Une source se reprend là où elle est vraiment
        if (heldKind == EMPTY && isScoopingSoon()) sourceNear()?.let {
            val to = Vec3(it.x + 0.5 - me.posX, it.y + 0.5 - me.posY - EYES, it.z + 0.5 - me.posZ)
            yaw = straightYaw(to); pitch = straightPitch(to)
        }
        turnTo(yaw, pitch)
    }

    /**
     * À la canne, les vrais joueurs visent devant Kira, et davantage quand elle court du même côté depuis longtemps. Un moment
     * pareil est trop rare dans les duels pour se retrouver tout seul.
     */
    private fun ahead(way: Vec3): Vec3 {
        val lead = ROD_LEAD + STEADY_LEAD * (steadyFor / STEADY_TICKS).coerceAtMost(1.0)
        return Vec3(way.xCoord + (him.posX - him.prevPosX) * lead, way.yCoord, way.zCoord + (him.posZ - him.prevPosZ) * lead)
    }

    /** Depuis combien de ticks Kira court du même côté, vue d'ici. */
    private fun seesSide() {
        val dx = him.posX - me.posX
        val dz = him.posZ - me.posZ
        val side = ((him.posX - him.prevPosX) * dz - (him.posZ - him.prevPosZ) * dx) / hypot(dx, dz).coerceAtLeast(0.05)
        steadyFor = if (side * steadySide > SLOW_SIDE) steadyFor + 1 else 0
        steadySide = sign(side)
    }

    private val isDrawing get() = heldKind == BOW && me.isUsingItem

    /** Il va lâcher sa flèche dans les ticks qui viennent. */
    private fun isShootingSoon() = isDrawing && (isAmbushing || (row..minOf(row + AIM_TICKS, source.size - 1)).any { source.get(Ghost.Done.USE, it) == 0 })

    /**
     * Le regard qui mène la flèche là où Kira sera. Rejouer l'écart de visée d'un autre moment ne suffirait pas : il dépend de
     * la distance et de la course de Kira. Il vise donc lui-même, avec une erreur qui le fait toucher comme le vrai.
     */
    private fun shot(): Pair<Double, Double> {
        val t = (me.itemInUseDuration + 1) / 20.0
        val speed = minOf(1.0, (t * t + t * 2) / 3).coerceAtLeast(0.15) * 3
        var x = him.posX - me.posX
        var z = him.posZ - me.posZ
        val flight = -ln((1 - hypot(x, z) * 0.01 / speed).coerceAtLeast(0.3)) / 0.01
        val ahead = (flight + LAG_TICKS) * if (isSpammer) SPAMMER_LEAD else LEAD
        x += (him.posX - him.prevPosX) * ahead
        z += (him.posZ - him.prevPosZ) * ahead
        val far = hypot(x, z)
        val rise = hisLevel + CHEST - me.posY - EYES + 0.1
        // Le plus petit angle qui monte assez
        var low = -40.0
        var high = 45.0
        repeat(12) {
            val angle = (low + high) / 2
            var px = 0.0; var py = 0.0
            var vx = cos(Math.toRadians(angle)) * speed; var vy = sin(Math.toRadians(angle)) * speed
            while (px < far && py > rise - 30) {
                val part = minOf(1.0, (far - px) / vx)
                px += vx * part; py += vy * part
                if (part < 1) break
                vx *= 0.99; vy = vy * 0.99 - 0.05
            }
            if (py < rise) low = angle else high = angle
        }
        return Math.toDegrees(atan2(z, x)) - 90 + missYaw to -(low + high) / 2 + missPitch
    }

    private fun isScoopingSoon() = (row..minOf(row + SCOOP_TICKS, source.size - 1)).any { source.get(Ghost.Done.ACT, it) == Ghost.POUR }

    private fun sourceNear(only: Material? = null): BlockPos? {
        val feet = BlockPos(me.posX, me.posY + 0.01, me.posZ)
        return BlockPos.getAllInBox(feet.add(-4, -1, -4), feet.add(4, 1, 4))
            .filter { world.blockAt(it.x, it.y, it.z).material.let { found -> if (only == null) found.isLiquid else found === only } && world.levelAt(it.x, it.y, it.z) == 0 && me.getDistanceSq(it) < SCOOP_REACH * SCOOP_REACH }
            .minByOrNull { me.getDistanceSq(it) }
    }

    /** Sort l'objet de ce moment. Faux s'il ne l'a plus. */
    private fun hold(): Boolean {
        if (ticks < eatsUntil || isFlying) return true
        val slot = slotOf(wanted(source, row))
        if (slot < 0) return false
        me.inventory.currentItem = slot
        return true
    }

    /** L'objet en main à ce moment. Le seau qu'il vient de vider ou de remplir est le même : il y reste jusqu'au clic. */
    private fun wanted(from: Ghost, at: Int) = from.get(Ghost.Seen.ITEM, if (from.get(Ghost.Done.ACT, at) == Ghost.POUR) maxOf(0, at - 1) else at)

    private fun slotOf(kind: Int): Int = if (kind == OTHER) Kit.SWORD else (0..8).firstOrNull { kind(me.inventory.mainInventory[it]) == kind } ?: -1
    private fun has(kind: Int) = slotOf(kind) >= 0 && (kind != BOW || Kit.isUhc || Kit.arrowSlot(me.inventory.mainInventory) >= 0)

    private fun act(isHolding: Boolean) {
        val kind = heldKind
        val clicks = done(Ghost.Done.CLICK) == 1
        var uses = false
        when (kind) {
            SWORD -> { uses = done(Ghost.Done.USE) == 1; if (clicks && !uses && !me.isUsingItem) strikes() }
            ROD -> if (done(Ghost.Done.ACT) == Ghost.CAST && !isFlying) casts()
            BOW -> uses = done(Ghost.Done.USE) == 1 && (me.isUsingItem || Kit.isUhc || far < SNIPING || snipes) && !isPointBlank
            APPLE -> uses = eats()
            PLANKS, FLINT -> uses = clicks
            LAVA, WATER, EMPTY -> if (isHolding && done(Ghost.Done.ACT) == Ghost.POUR) rightClick()
            AXE, HEAD -> {}
        }
        dig(kind == AXE && clicks)
        move(uses)
    }

    /** Une pomme entamée se finit, sauf si l'adversaire d'origine l'avait lâchée en route. */
    private fun eats(): Boolean {
        val isUsing = done(Ghost.Done.USE) == 1
        if (ticks >= eatsUntil) {
            if (!isUsing) return false
            eatsUntil = ticks + MEAL_TICKS
            applesLeft = me.heldItem?.stackSize ?: 0
        }
        val isDone = (me.heldItem?.stackSize ?: 0) < applesLeft || me.heldItem?.item !is ItemAppleGold
        if (isDone) eatsUntil = 0
        return !isDone
    }

    private fun casts() {
        if (me.fishEntity != null) rightClick()
        rightClick()
        castAgo = 0
        // L'hameçon part à un bloc et demi par tick, et ralentit de 8 % à chaque tick
        val far = hypot(him.posX - me.posX, him.posZ - me.posZ)
        landsAt = ticks + 1 + (ln((1 - far * 0.08 / 1.5).coerceAtLeast(0.2)) / ln(0.92)).roundToInt()
    }

    /** Un pas de côté se décide trop vite pour se retrouver par ressemblance. */
    override fun arrowAppears(id: Int, owner: ServerPlayer, x: Double, y: Double, z: Double, mx: Double, my: Double, mz: Double) {
        super.arrowAppears(id, owner, x, y, z, mx, my, mz)
        if (owner === self || Kit.isUhc || far < DODGE_FROM || Chance.nextDouble() > DODGE) return
        dodgeUntil = ticks + (far / 2.6).roundToInt() + 2
        dodgeSide = if (Chance.nextDouble() < 0.5) 1 else -1
    }
    private var dodgeUntil = 0
    private var dodgeSide = 1

    private fun strikes() {
        me.swingItem()
        if (lookedAt(me, him, 1f)?.entityHit !== him) return
        // Il relance sa course juste avant ses coups, et la garde : presque tous en ont l'élan dans les vrais duels
        isDashing = Chance.nextDouble() < style.tap
        if (isDashing) dashes()
        strike()
    }

    // --- Ses jambes

    private fun move(uses: Boolean) {
        var forward = done(Ghost.Done.FORWARD)
        var left = (done(Ghost.Done.LEFT) * mirror).toInt()
        if (hisHurtAgo == 0) chases = Chance.nextDouble() < CHASE
        var sprintsOn = done(Ghost.Done.SPRINT) == 1 || isDashing
        if (isDashing) forward = 1
        isDashing = false
        // Il suit celui qu'il vient de toucher
        if (hisHurtAgo < CHASE_TICKS && hurtAgo > 3 && heldKind <= ROD && chases) { forward = 1; if (me.onGround || hurtAgo > 8) sprintsOn = true }
        // Lâcher la course : le jeu ne l'arrête que si la touche « avancer » se relève
        if (me.isSprinting && !sprintsOn && forward > 0) forward = 0
        if (ticks < dodgeUntil) left = dodgeSide
        stuck = if (me.isCollidedHorizontally && (forward != 0 || left != 0)) stuck + 1 else 0
        if (stuck > STUCK_TICKS) { val way = wayOut(); forward = way.first; left = way.second }
        val escape = if (isLava(0.0, 0.0)) outOfLava() else null
        if (escape != null) { forward = escape.first; left = escape.second }
        else if (isCareful && (me.onGround || me.isInWater)) besideLava(forward, left)?.let { forward = it.first; left = it.second }
        play(uses, holdsSprint = sprintsOn) {
            moveForward = forward.toFloat(); moveStrafe = left.toFloat()
            jump = done(Ghost.Done.JUMP) == 1 || stuck > 1 && isStep() || me.isInWater || escape != null
        }
    }

    /** Un seul bloc devant lui : il saute dessus. */
    private fun isStep(): Boolean {
        val box = me.entityBoundingBox
        val x = me.posX + (him.posX - me.posX).coerceIn(-0.6, 0.6)
        val z = me.posZ + (him.posZ - me.posZ).coerceIn(-0.6, 0.6)
        return world.getCollidingBoundingBoxes(me, box.offset(x - me.posX, 1.1, z - me.posZ)).isEmpty()
    }

    private fun isLava(dx: Double, dz: Double): Boolean {
        val feet = BlockPos(me.posX + dx, me.posY + 0.01, me.posZ + dz)
        return world.blockAt(feet.x, feet.y, feet.z).material === Material.lava
    }

    /**
     * Un vrai joueur voit la lave devant lui et la contourne. Les gestes rejoués ne la connaissent pas : sans cela, une lave
     * laissée par terre le brûlerait sans fin. Null si son pas ne l'y mène pas.
     */
    private fun besideLava(forward: Int, left: Int): Pair<Int, Int>? {
        val ahead = Math.toRadians(me.rotationYaw + 90.0)
        val slideX = (me.posX - me.prevPosX) * SLIDE
        val slideZ = (me.posZ - me.prevPosZ) * SLIDE
        fun burns(way: Pair<Int, Int>): Boolean {
            val still = way.first == 0 && way.second == 0
            val to = ahead + atan2(-way.second.toDouble(), way.first.toDouble())
            return LAVA_STEPS.any { step ->
                val x = slideX * minOf(1.0, step) + if (still) 0.0 else cos(to) * step
                val z = slideZ * minOf(1.0, step) + if (still) 0.0 else sin(to) * step
                BODY.any { a -> BODY.any { b -> isLava(x + a, z + b) } }
            }
        }
        val wanted = forward to left
        if (!burns(wanted)) return null
        // Le moins d'écart avec ce qu'il voulait faire
        return ALL_WAYS.filterNot(::burns).minByOrNull { abs(it.first - forward) + abs(it.second - left) + Chance.nextDouble() * 0.5 } ?: (0 to 0)
    }
    private val isCareful = Kit.isUhc && Chance.nextDouble() < CAREFUL

    /** Pris dans la lave, il en sort par le plus court, sans quitter Kira des yeux. */
    private fun outOfLava(): Pair<Int, Int>? {
        val ahead = Math.toRadians(me.rotationYaw + 90.0)
        for (away in 1..3) {
            val ways = ALL_WAYS.filter { (forward, left) -> (ahead + atan2(-left.toDouble(), forward.toDouble())).let { !isLava(cos(it) * away, sin(it) * away) } }
            if (ways.isNotEmpty()) return ways[Chance.nextInt(ways.size)]
        }
        return null
    }

    /** Contre un mur ou des planches : le côté où il reste le plus de place. */
    private fun wayOut(): Pair<Int, Int> {
        val ahead = Math.toRadians(me.rotationYaw + 90.0)
        fun room(turn: Double) = (1..6).firstOrNull { world.getCollidingBoundingBoxes(me, me.entityBoundingBox.offset(cos(ahead + turn) * it * 0.5, 0.0, sin(ahead + turn) * it * 0.5)).isNotEmpty() } ?: 7
        return listOf(-Math.PI / 2 to (0 to 1), Math.PI / 2 to (0 to -1), -Math.PI / 4 to (1 to 1), Math.PI / 4 to (1 to -1), 0.0 to (1 to 0), Math.PI to (-1 to 0)).maxByOrNull { room(it.first) + Chance.nextDouble() }!!.second
    }

    private companion object {
        const val SWORD = 0; const val ROD = 1; const val BOW = 2; const val APPLE = 3; const val HEAD = 4; const val PLANKS = 5
        const val LAVA = 6; const val AXE = 7; const val OTHER = 8; const val WATER = 9; const val EMPTY = 10
        const val FLINT = 11
        const val KINDS = 13
        val BUCKETS = setOf(LAVA, WATER, EMPTY)
        val MIRRORS = floatArrayOf(1f, -1f)
        val ALL_WAYS = (-1..1).flatMap { f -> (-1..1).map { f to it } } - (0 to 0)

        /** Le tick où un coup vient d'apparaître à l'écran. */
        const val FRESH = 10
        const val EYES = 1.62
        const val CHEST = 1.0
        const val CALM = 0.08
        const val HIS_JUMPS = 0.16
        const val MY_JUMPS = 0.32

        /** Sa main suit ce qu'il voit avec ce retard, en ticks. */
        const val HAND_TICKS = 1

        /** Ticks rejoués au moins, entre deux vérifications, et avant de chercher mieux. */
        const val SHORTEST = 4
        const val STEP = 2
        const val LONGEST = 16
        const val CAST_TICKS = 3

        const val AIM_TICKS = 3

        /** Part gardée de son écart de visée à l'épée. Rejoué devant une Kira placée autrement, l'écart entier le ferait rater trop souvent. */
        const val AIM = 0.5

        /** Chance de suivre Kira après l'avoir touchée, et pendant combien de ticks. */
        const val CHASE = 0.8
        const val CHASE_TICKS = 14

        /** À l'arc : il ne lâche pas une flèche encochée, sauf si Kira est tout près. */
        const val TOO_CLOSE = 4.0
        const val LONGEST_DRAW = 45
        val POINT_BLANK_DRAW = 6..21
        const val POINT_BLANK = 4.5
        const val ARCHERS = 0.67
        val AMBUSH = 6.0..12.0
        const val AMBUSHES = 0.08
        const val AMBUSH_DRAW = 26

        /** L'arc en rafales : part des adversaires qui le font, quand, combien de flèches, bandées et espacées de combien de ticks. */
        val SPAMMERS = System.getProperty("spammers")?.toDouble() ?: if (Kit.isOp) 0.25 else 0.0
        val AMBUSH_OP = 5.5..15.0
        val VOLLEYS = if (Kit.isOp) 0.02 else 0.1
        const val VOLLEY_LENGTH = 6
        val VOLLEY_DRAW = if (Kit.isOp) 20..28 else 13..19
        val VOLLEY_PAUSE = if (Kit.isOp) 2..6 else 1..3
        const val SWORD_RANGE = 4.5

        /** Part de la course de Kira que ces adversaires-là devancent : celle qui touche à coup sûr si elle garde le même côté. */
        const val SPAMMER_LEAD = 0.42

        const val SNIPING = 20.0
        const val SNIPERS = 0.2
        const val LAG_TICKS = 9

        /** Part de la course de Kira qu'il devance à l'arc, et ses erreurs de visée, en degrés : de quoi toucher une flèche sur deux de près, une sur trois de loin. */
        const val LEAD = 0.6
        const val MISS_YAW = 1.5
        const val MISS_PITCH = 0.8

        /** À la canne : ticks de course dont il devance Kira, ceux de plus quand elle garde le même côté, et part gardée de son écart de visée. */
        const val ROD_LEAD = 3.0
        const val STEADY_LEAD = 7.0
        const val STEADY_TICKS = 8.0
        const val SLOW_SIDE = 0.03
        const val ROD_AIM = 0.7

        /** Écart au-delà duquel le moment rejoué ne ressemble plus à ce qu'il voit. */
        const val STRANGER = 6f
        const val LOYALTY = 1.5f

        /** Moments tirés des autres duels à chaque recherche, et ce qui leur manque pour valoir un des siens. */
        const val OTHERS = 1500
        const val STRANGER_MALUS = 1.5f
        const val LOCAL_MALUS = 0.5f
        const val LOCAL_RANGE = 14.0

        /** Chance de s'écarter d'une flèche de Kira en la voyant partir, et de combien de ticks de course. */
        const val DODGE = 0.45
        const val DODGE_FROM = 7.0
        const val KEPT = 6

        /** Sa lave : à quelle distance de Kira, sa chance de la sortir à chaque tick, combien de ticks il vise, et sa course qu'il devance. */
        val LAVA_DISTANCE = 1.0..4.5
        const val BURN = 0.01
        const val LAVA_TICKS = 3
        const val LAVA_LEAD = 2.0

        /** Part des adversaires qui contournent la lave, ce que devient leur élan, jusqu'où ils regardent, et leur demi-largeur. */
        val CAREFUL = System.getProperty("careful")?.toDouble() ?: 1.0
        const val SLIDE = 2.0
        val LAVA_STEPS = doubleArrayOf(0.4, 0.8, 1.2)
        val BODY = doubleArrayOf(-0.25, 0.25)

        /** Chance, à chaque tick, de prendre une lave à portée quand il a un seau vide. */
        val THIEVES = System.getProperty("thieves")?.toDouble() ?: 0.0

        /** Le briquet : part des adversaires qui s'en servent, distance, clic, temps en main et pause, en ticks. */
        val ARSONISTS = System.getProperty("arsonists")?.toDouble() ?: 0.5
        val FLINT_DISTANCE = 3.0..4.5
        const val FLINT_LEAD = 1.5
        const val FLINT_CLICK = 4
        const val FLINT_TICKS = 30
        const val FLINT_PAUSE = 250

        const val SETTLE = 0.7
        const val MAX_TURN = 50.0
        const val SCOOP_TICKS = 6
        const val SCOOP_REACH = 4.6
        const val HEAD_PAUSE = 80
        const val HEAD_LIFE = 6.5
        const val HEAD_SPREAD = 3.0
        const val WOUNDED = 3f
        const val MEAL_LIFE = 9.0
        const val MEAL_SPREAD = 2.5
        val MEAL_RANGE = 4.5..25.0

        /** Chance, à chaque tick, de penser à s'éteindre. */
        const val DOUSE = 0.15
        const val DOUSE_DISTANCE = 3.5
        const val DOUSE_TICKS = 7
        const val MEAL_TICKS = 45
        const val STUCK_TICKS = 6
    }
}
