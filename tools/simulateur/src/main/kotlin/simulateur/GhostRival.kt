package simulateur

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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt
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
        aim()
        if (heals() || douses()) return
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

    private fun done(field: Int) = source.get(field, row)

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
        if (isDrawing && hypot(him.posX - me.posX, him.posZ - me.posZ) > TOO_CLOSE && me.itemInUseDuration < LONGEST_DRAW) return false
        // Un lancer préparé part : la canne sort, et l'hameçon suit un ou deux ticks plus tard
        if (since < LONGEST && (row..minOf(row + CAST_TICKS, source.size - 1)).any { source.get(Ghost.Done.ACT, it) == Ghost.CAST }) return false
        if (hurtAgo <= 1 || hisHurtAgo <= 1) return true
        if (since % STEP != 0) return false
        return since >= LONGEST || look.distanceTo(source.looks[row], mirror, 1e9f) > STRANGER
    }

    private fun search(look: Look) {
        val canHold = BooleanArray(11, ::has)
        val life = me.health + me.absorptionAmount
        val found = Best()
        // Le moment présent a l'avantage : changer d'idée à tout instant ne ressemble à personne
        if (row < source.size - 1 && ticks > 1 && canHold[wanted(source, row)]) found.offer(look.distanceTo(source.looks[row], mirror, 1e9f) - LOYALTY, source, row, mirror)
        fun visit(other: Ghost, at: Int, malus: Float) {
            val item = if (at < other.size - SHORTEST) wanted(other, at + 1) else return
            if (!canHold[item] || item == APPLE && life - other.get(Ghost.Seen.LIFE, at) / 10f > WOUNDED) return
            for (m in MIRRORS) {
                val cost = look.distanceTo(other.looks[at], m, found.worst - malus) + malus
                if (cost < found.worst) found.offer(cost, other, at, m)
            }
        }
        for (at in 0 until ghost.size) visit(ghost, at, 0f)
        repeat(OTHERS) {
            val other = Ghost.all[Chance.nextInt(Ghost.all.size)]
            if (other !== ghost) visit(other, Chance.nextInt(other.size), if (other.beatKira == ghost.beatKira) STRANGER_MALUS else STRANGER_MALUS * 2)
        }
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
        val way = aimedAt()
        val steady = if (heldKind == SWORD) AIM else 1.0
        var yaw = straightYaw(way) + steady * (mirror * done(Ghost.Done.YAW) / 10.0 + leftYaw)
        var pitch = straightPitch(way) + done(Ghost.Done.PITCH) / 10.0 + leftPitch
        if (isDrawing && me.itemInUseDuration <= 1) { missYaw = Chance.nextGaussian() * MISS_YAW; missPitch = Chance.nextGaussian() * MISS_PITCH }
        if (isShootingSoon()) shot().let { yaw = it.first; pitch = it.second }
        // Une source se reprend là où elle est vraiment
        if (heldKind == EMPTY && isScoopingSoon()) sourceNear()?.let {
            val to = Vec3(it.x + 0.5 - me.posX, it.y + 0.5 - me.posY - EYES, it.z + 0.5 - me.posZ)
            yaw = straightYaw(to); pitch = straightPitch(to)
        }
        me.rotationYaw += MathHelper.wrapAngleTo180_double(yaw - me.rotationYaw).coerceIn(-MAX_TURN, MAX_TURN).toFloat()
        me.rotationPitch = (me.rotationPitch + (pitch - me.rotationPitch).coerceIn(-MAX_TURN, MAX_TURN)).coerceIn(-90.0, 90.0).toFloat()
    }

    private val isDrawing get() = heldKind == BOW && me.isUsingItem

    /** Il va lâcher sa flèche dans les ticks qui viennent. */
    private fun isShootingSoon() = isDrawing && (row..minOf(row + AIM_TICKS, source.size - 1)).any { source.get(Ghost.Done.USE, it) == 0 }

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
        val ahead = (flight + LAG_TICKS) * LEAD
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

    private fun sourceNear(): BlockPos? {
        val feet = BlockPos(me.posX, me.posY + 0.01, me.posZ)
        return BlockPos.getAllInBox(feet.add(-4, -1, -4), feet.add(4, 1, 4))
            .filter { world.blockAt(it.x, it.y, it.z).material.isLiquid && world.levelAt(it.x, it.y, it.z) == 0 && me.getDistanceSq(it) < SCOOP_REACH * SCOOP_REACH }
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
    private fun has(kind: Int) = slotOf(kind) >= 0

    private fun act(isHolding: Boolean) {
        val kind = heldKind
        val clicks = done(Ghost.Done.CLICK) == 1
        var uses = false
        when (kind) {
            SWORD -> { uses = done(Ghost.Done.USE) == 1; if (clicks && !uses && !me.isUsingItem) strikes() }
            ROD -> if (done(Ghost.Done.ACT) == Ghost.CAST && !isFlying) casts()
            BOW -> uses = done(Ghost.Done.USE) == 1
            APPLE -> uses = eats()
            PLANKS -> uses = clicks
            LAVA, WATER, EMPTY -> if (isHolding && done(Ghost.Done.ACT) == Ghost.POUR) rightClick()
            AXE, HEAD -> {}
        }
        if (DEBUG) { val k = minOf(4, (hypot(him.posX - me.posX, him.posZ - me.posZ) / 3).toInt()); if (kind == SWORD) { N[k]++; if (clicks) C[k]++; if (me.isUsingItem) U[k]++; if (me.isSwingInProgress) S[k]++; if (source === ghost) O[k]++ } }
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

    private fun strikes() {
        if (DEBUG) {
            val d = hypot(him.posX - me.posX, him.posZ - me.posZ)
            if (d < 3 && hisHurtAgo >= 6) {
                val way = Vec3(him.posX - me.posX, him.posY + 1.0 - me.posY - EYES, him.posZ - me.posZ)
                val y = me.rotationYaw; val p = me.rotationPitch
                T[0]++
                if (lookedAt(me, him, 1f)?.entityHit === him) T[1]++
                me.rotationYaw = straightYaw(way).toFloat(); if (lookedAt(me, him, 1f)?.entityHit === him) T[2]++
                me.rotationYaw = y; me.rotationPitch = straightPitch(way).toFloat(); if (lookedAt(me, him, 1f)?.entityHit === him) T[3]++
                me.rotationYaw = straightYaw(way).toFloat(); if (lookedAt(me, him, 1f)?.entityHit === him) T[4]++
                me.rotationYaw = y; me.rotationPitch = p
                E1 += abs(MathHelper.wrapAngleTo180_double(y - straightYaw(way))); E2 += p - straightPitch(way); E3 += abs(leftYaw); E4 += him.posY - me.posY
            }
        }
        if (Chance.nextDouble() > CPS / 20) return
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
        stuck = if (me.isCollidedHorizontally && (forward != 0 || left != 0)) stuck + 1 else 0
        if (stuck > STUCK_TICKS) { val way = wayOut(); forward = way.first; left = way.second }
        if (DEBUG && hypot(him.posX - me.posX, him.posZ - me.posZ) < 7) { val k = if (hurtAgo < 12) hurtAgo / 3 else 4; Nh[k]++; F[k] += forward; Sp[k] += if (me.isSprinting) 1 else 0; G[k] += if (me.onGround) 1 else 0; V[k] += ((me.posX - me.prevPosX) * (him.posX - me.posX) + (me.posZ - me.prevPosZ) * (him.posZ - me.posZ)) / hypot(him.posX - me.posX, him.posZ - me.posZ).coerceAtLeast(0.1) }
        play(uses, holdsSprint = sprintsOn) {
            moveForward = forward.toFloat(); moveStrafe = left.toFloat()
            jump = done(Ghost.Done.JUMP) == 1 || stuck > 1 && isStep() || me.isInWater
        }
    }

    /** Un seul bloc devant lui : il saute dessus. */
    private fun isStep(): Boolean {
        val box = me.entityBoundingBox
        val x = me.posX + (him.posX - me.posX).coerceIn(-0.6, 0.6)
        val z = me.posZ + (him.posZ - me.posZ).coerceIn(-0.6, 0.6)
        return world.getCollidingBoundingBoxes(me, box.offset(x - me.posX, 1.1, z - me.posZ)).isEmpty()
    }

    /** Contre un mur ou des planches : le côté où il reste le plus de place. */
    private fun wayOut(): Pair<Int, Int> {
        val ahead = Math.toRadians(me.rotationYaw + 90.0)
        fun room(turn: Double) = (1..6).firstOrNull { world.getCollidingBoundingBoxes(me, me.entityBoundingBox.offset(cos(ahead + turn) * it * 0.5, 0.0, sin(ahead + turn) * it * 0.5)).isNotEmpty() } ?: 7
        return listOf(-Math.PI / 2 to (0 to 1), Math.PI / 2 to (0 to -1), -Math.PI / 4 to (1 to 1), Math.PI / 4 to (1 to -1), 0.0 to (1 to 0), Math.PI to (-1 to 0)).maxByOrNull { room(it.first) + Chance.nextDouble() }!!.second
    }

    private companion object {
        val DEBUG = System.getProperty("debug") != null
        val T = IntArray(5); var E1 = 0.0; var E2 = 0.0; var E3 = 0.0; var E4 = 0.0
        init { Runtime.getRuntime().addShutdownHook(Thread { if (DEBUG) println("VISE ${T[0]} touche %.0f lacet droit %.0f hauteur droite %.0f les deux %.0f ; lacet %.1f hauteur %+.1f reste %.1f dy %.2f".format(100.0*T[1]/T[0], 100.0*T[2]/T[0], 100.0*T[3]/T[0], 100.0*T[4]/T[0], E1/T[0], E2/T[0], E3/T[0], E4/T[0])) }) }
        val N = IntArray(5); val C = IntArray(5); val U = IntArray(5); val S = IntArray(5); val O = IntArray(5)
        val Nh = IntArray(5); val F = IntArray(5); val Sp = IntArray(5); val G = IntArray(5); val V = DoubleArray(5)
        init { Runtime.getRuntime().addShutdownHook(Thread { if (DEBUG) for (k in 0..4) println("recul ${k * 3} n ${Nh[k]} avance %.2f course %.2f sol %.2f vitesse %.3f".format(F[k] * 1.0 / Nh[k], Sp[k] * 1.0 / Nh[k], G[k] * 1.0 / Nh[k], V[k] / Nh[k])) }) }
        init { Runtime.getRuntime().addShutdownHook(Thread { if (DEBUG) for (k in 0..4) println("$k : épée ${N[k]} clics ${100 * C[k] / maxOf(1, N[k])} bloque ${100 * U[k] / maxOf(1, N[k])} bras ${100 * S[k] / maxOf(1, N[k])} son duel ${100 * O[k] / maxOf(1, N[k])}") }) }
        const val SWORD = 0; const val ROD = 1; const val BOW = 2; const val APPLE = 3; const val HEAD = 4; const val PLANKS = 5
        const val LAVA = 6; const val AXE = 7; const val OTHER = 8; const val WATER = 9; const val EMPTY = 10
        val BUCKETS = setOf(LAVA, WATER, EMPTY)
        val CPS = System.getProperty("gcps", "20").toDouble()
        val MIRRORS = floatArrayOf(1f, -1f)

        /** Le tick où un coup vient d'apparaître à l'écran. */
        const val FRESH = 10
        const val EYES = 1.62
        const val CHEST = 1.0
        const val CALM = 0.08
        val HIS_JUMPS = System.getProperty("hj", "0.16").toDouble()
        val MY_JUMPS = System.getProperty("mj", "0.32").toDouble()

        /** Sa main suit ce qu'il voit avec ce retard, en ticks. */
        const val HAND_TICKS = 1

        /** Ticks rejoués au moins, entre deux vérifications, et avant de chercher mieux. */
        const val SHORTEST = 4
        const val STEP = 2
        const val LONGEST = 16
        const val CAST_TICKS = 3

        const val AIM_TICKS = 3
        const val CHASE_TICKS = 14
        val AIM = System.getProperty("gaim", "0.5").toDouble()
        val CHASE = System.getProperty("gchase", "0.8").toDouble()
        const val TOO_CLOSE = 4.0
        const val LONGEST_DRAW = 45
        const val LAG_TICKS = 9
        val LEAD = System.getProperty("glead", "0.6").toDouble()
        val MISS_YAW = System.getProperty("gmy", "1.5").toDouble()
        val MISS_PITCH = System.getProperty("gmp", "0.8").toDouble()

        /** Écart au-delà duquel le moment rejoué ne ressemble plus à ce qu'il voit. */
        const val STRANGER = 6f
        const val LOYALTY = 1.5f

        /** Moments tirés des autres duels à chaque recherche, et ce qui leur manque pour valoir un des siens. */
        const val OTHERS = 1500
        const val STRANGER_MALUS = 1.5f
        const val KEPT = 6

        const val SETTLE = 0.7
        const val MAX_TURN = 50.0
        const val SCOOP_TICKS = 6
        const val SCOOP_REACH = 4.6
        const val HEAD_PAUSE = 80
        const val HEAD_LIFE = 6.5
        const val HEAD_SPREAD = 3.0
        const val WOUNDED = 3f

        /** Chance, à chaque tick, de penser à s'éteindre. */
        const val DOUSE = 0.06
        const val DOUSE_DISTANCE = 4.5
        const val DOUSE_TICKS = 7
        const val MEAL_TICKS = 45
        const val STUCK_TICKS = 6
    }
}
