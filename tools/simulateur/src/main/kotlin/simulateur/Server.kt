package simulateur

import net.minecraft.block.Block
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.item.ItemPotion
import net.minecraft.item.ItemStack
import net.minecraft.item.ItemSword
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import net.minecraft.world.World
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Un trajet sur le réseau : tout arrive dans l'ordre, avec un peu de retard. */
class Line(private val delayMs: Double) {
    private val moving = ArrayDeque<Pair<Double, () -> Unit>>()
    private var last = 0.0

    fun send(now: Double, action: () -> Unit) {
        last = maxOf(last, now + delayMs + Chance.nextGaussian() * JITTER_MS)
        moving.addLast(last to action)
    }

    fun deliver(now: Double) {
        while (moving.isNotEmpty() && moving.first().first <= now) moving.removeFirst().second()
    }

    private companion object { const val JITTER_MS = 4.0 }
}

/** Un joueur tel que le serveur le connaît. */
class ServerPlayer(val name: String, x: Double, y: Double, z: Double, delayMs: Double) {
    lateinit var client: Client
    lateinit var other: ServerPlayer
    val up = Line(delayMs)
    val down = Line(delayMs)

    var x = x; var y = y; var z = z
    var yaw = 0f; var pitch = 0f
    var onGround = true
    var fall = 0.0
    var isSprinting = false
    var health = 20.0
    var absorption = 0.0
    var strength = 1.0
    var regeneration = 0
    var protection = 0
    var lastDamage = 0.0
    val items = Kit.items(name)
    val blitz = if (Kit.isBlitz) BlitzBody(this, BlitzStock.armor(name)) else null
    var slot = 0
    var using: ItemStack? = null
    var useLeft = 0
    var hook: ServerHook? = null

    val held: ItemStack? get() = items[slot]
    val isBlocking get() = using?.item is ItemSword
    val box get() = AxisAlignedBB(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3)

    // Pour les mesures
    val tally = Tally()
}

/** Ce qu'un joueur a fait pendant le duel. */
class Tally {
    var casts = 0
    var hooked = 0
    var swordHits = 0
    var swordDamage = 0.0
    var arrows = 0
    var arrowHits = 0
    var arrowDamage = 0.0
    var heads = 0
    var apples = 0
    var healed = 0.0
    var regenLost = 0
    var borderDamage = 0.0
    var flasks = 0
    var flaskHealing = 0.0
    var onMe = 0.0
    var onHim = 0.0
    var drunk = 0
    var fires = 0
    var fireDamage = 0.0
    var balls = 0
    var falls = 0
    var planks = 0
}

abstract class Flying(val owner: ServerPlayer, speed: Double, raised: Double = 0.0) {
    var x = owner.x - cos(Math.toRadians(owner.yaw.toDouble())) * 0.16
    var y = owner.y + 1.52
    var z = owner.z - sin(Math.toRadians(owner.yaw.toDouble())) * 0.16
    var mx: Double; var my: Double; var mz: Double
    var isGone = false
    var ticks = 0
    val id = nextId++

    init {
        val yaw = Math.toRadians(owner.yaw.toDouble())
        val pitch = Math.toRadians(owner.pitch.toDouble())
        val rise = Math.toRadians(owner.pitch - raised)
        mx = (-sin(yaw) * cos(pitch) + Chance.nextGaussian() * 0.0075) * speed
        my = (-sin(rise) + Chance.nextGaussian() * 0.0075) * speed
        mz = (cos(yaw) * cos(pitch) + Chance.nextGaussian() * 0.0075) * speed
    }

    /** Ce que ce vol touche pendant ce tick : l'autre joueur, un bloc, ou rien. */
    protected fun meets(world: World, target: ServerPlayer): Any? {
        val from = Vec3(x, y, z)
        val to = Vec3(x + mx, y + my, z + mz)
        val wall = world.rayTraceBlocks(from, to)
        val end = wall?.hitVec ?: to
        if (target.health > 0 && target.box.expand(0.3, 0.3, 0.3).let { it.isVecInside(from) || it.calculateIntercept(from, end) != null }) return target
        return wall
    }

    private companion object { var nextId = 100_000 }
}

class ServerHook(owner: ServerPlayer) : Flying(owner, 1.5) {
    var caught: ServerPlayer? = null
    var inGround = false

    fun tick(server: Server) {
        if (owner.held?.item !== Items.fishing_rod || hypot(owner.x - x, owner.z - z) > 32) return server.removeHook(owner)
        ticks++
        caught?.let { x = it.x; y = it.y + 1.44; z = it.z; return }
        if (inGround) return
        when (val hit = meets(server.world, owner.other)) {
            null -> {}
            is ServerPlayer -> if (server.hurt(hit, owner, 0.0, isSprinting = false)) { caught = hit; owner.tally.hooked++ }
            else -> inGround = true
        }
        if (inGround) return
        x += mx; y += my; z += mz
        mx *= 0.92; mz *= 0.92; my = (my - 0.04) * 0.92
    }
}

class ServerArrow(owner: ServerPlayer, private val force: Double) : Flying(owner, force * 3.0) {
    fun tick(server: Server) {
        ticks++
        when (val hit = meets(server.world, owner.other)) {
            null -> {}
            is ServerPlayer -> {
                isGone = true
                val damage = if (owner.blitz != null) Server.BLITZ_ARROW * force else Server.ARROW * force
                if (server.hurt(hit, owner, damage, isSprinting = false)) { owner.tally.arrowHits++; owner.tally.arrowDamage += damage }
            }
            else -> isGone = true
        }
        if (ticks > 200) isGone = true
        x += mx; y += my; z += mz
        mx *= 0.99; mz *= 0.99; my = my * 0.99 - 0.05
    }
}

/** Le serveur : il reçoit les gestes des deux joueurs, décide qui est touché, et le leur annonce. */
class Server(val world: World, val a: ServerPlayer, val b: ServerPlayer) {
    var now = 0.0
    private var ticks = 0
    private val arrows = ArrayList<ServerArrow>()
    private val thrown = ArrayList<Thrown>()
    val blasts = ArrayList<Blast>()

    /**
     * Ceux dont le coup attend la fin des messages de ce tick. Dans de vrais duels, lever l'épée dans le même tick que le
     * coup lui enlève l'élan de la course 9 fois sur 10, et plus du tout un tick plus tard.
     */
    private val attackers = ArrayList<ServerPlayer>()
    val players = listOf(a, b)
    val isOver get() = hasLost(a) || hasLost(b)

    fun hasLost(p: ServerPlayer): Boolean = p.health <= 0 || p.y < FLOOR - 2 || Kit.hitsToWin in 1..p.other.tally.swordHits

    fun tell(to: ServerPlayer, news: Client.() -> Unit) = to.down.send(now) { to.client.news() }
    fun tellBoth(news: Client.() -> Unit) = players.forEach { tell(it, news) }

    fun tick(now: Double) {
        this.now = now
        players.forEach { it.up.deliver(now) }
        attackers.forEach(::strikes)
        attackers.clear()
        players.forEach(::live)
        players.forEach { it.blitz?.tick(this) }
        blasts.toList().forEach { it.tick(this) }
        thrown.toList().forEach { it.tick(this) }
        thrown.removeAll { it.isGone }
        players.forEach { it.hook?.tick(this) }
        arrows.toList().forEach { it.tick(this) }
        for (arrow in arrows) if (arrow.isGone) tellBoth { arrowGone(arrow.id) }
        arrows.removeAll { it.isGone }
        for (p in players) p.hook?.let { h -> val x = h.x; val y = h.y; val z = h.z; tellBoth { hookMoved(h.id, x, y, z) } }
        if (ticks++ % 2 == 0) for (p in players) {
            val x = p.x; val y = p.y; val z = p.z; val yaw = p.yaw; val pitch = p.pitch; val ground = p.onGround
            tell(p.other) { glide.to(x, y, z, yaw, pitch, ground) }
        }
    }

    private fun live(p: ServerPlayer) {
        if (p.protection > 0) p.protection--
        // Dehors, le serveur enlève un cœur par seconde, sans toucher à l'absorption
        if (ticks % 20 == 0 && p.health > 0 && world.worldBorder.getClosestDistance(p.x, p.z) < 0) {
            p.health = maxOf(0.0, p.health - BORDER)
            p.tally.borderDamage += BORDER
            showLife(p)
        }
        if (p.regeneration > 0) {
            if (p.regeneration % REGENERATION_STEP == 0 && p.health > 0) {
                val before = p.health
                p.health = minOf(20.0, p.health + 1)
                p.tally.healed += p.health - before
                showLife(p)
            }
            p.regeneration--
        }
        val using = p.using ?: return
        if (p.held !== using) return stopUsing(p)
        if (p.blitz != null && using.maxItemUseDuration == 32) { if (--p.useLeft == 0) p.blitz.consumed(this, using) }
        else if (using.item === Items.golden_apple && --p.useLeft == 0) {
            p.tally.apples++
            finishMeal(p)
        } else if (using.item !== Items.golden_apple) p.useLeft--
    }

    private fun finishMeal(p: ServerPlayer) {
        p.tally.regenLost += p.regeneration / REGENERATION_STEP
        p.regeneration = REGENERATION_TICKS
        p.absorption = 4.0
        val slot = p.slot
        val stack = p.held!!
        val left = if (stack.stackSize <= 1) null else stack.copy().also { it.stackSize-- }
        p.items[slot] = left
        p.using = null
        tell(p) { itemUsed(slot, left?.copy()) }
        tell(p) { regenerates(REGENERATION_TICKS) }
        tell(p.other) { otherUses(false) }
        showLife(p)
    }

    fun showLife(p: ServerPlayer) {
        val health = p.health
        val absorption = p.absorption
        tellBoth { life(p, health, absorption) }
    }

    private fun stopUsing(p: ServerPlayer) {
        if (p.using == null) return
        p.using = null
        tell(p.other) { otherUses(false) }
    }

    // --- Ce que demandent les joueurs

    fun moved(p: ServerPlayer, x: Double, y: Double, z: Double, yaw: Float, pitch: Float, onGround: Boolean) {
        if (!onGround && y <= p.y) p.fall += p.y - y else {
            // Un point de vie par bloc, à partir du quatrième
            val harm = if (onGround && y <= p.y) p.fall + p.y - y - 3 else 0.0
            p.fall = 0.0
            if (harm > 0) fell(p, harm)
        }
        p.x = x; p.y = y; p.z = z; p.yaw = yaw; p.pitch = pitch; p.onGround = onGround
    }

    private fun fell(p: ServerPlayer, harm: Double) {
        val absorbed = minOf(p.absorption, harm)
        p.absorption -= absorbed
        p.health = maxOf(0.0, p.health - (harm - absorbed))
        p.tally.falls++
        showLife(p)
    }

    fun holds(p: ServerPlayer, slot: Int) {
        p.slot = slot
        val item = p.held?.copy()
        tell(p.other) { otherHolds(item) }
    }

    fun swung(p: ServerPlayer) = tell(p.other) { him.swingItem() }

    fun attacks(p: ServerPlayer) { attackers += p }

    private fun strikes(p: ServerPlayer) {
        val target = p.other
        if (p.health <= 0 || target.health <= 0) return
        if (sqrt((p.x - target.x) * (p.x - target.x) + (p.y - target.y) * (p.y - target.y) + (p.z - target.z) * (p.z - target.z)) >= 6) return
        val isSharp = p.held?.item === Items.diamond_sword || p.blitz != null
        val isCritical = p.fall > 0 && !p.onGround
        val damage = (p.blitz?.strength() ?: if (isSharp) SWORD else FIST) * if (isCritical) CRITICAL else 1.0
        if (hurt(target, p, damage, p.isSprinting)) {
            if (p.isSprinting) p.isSprinting = false
            p.tally.swordHits++
        }
    }

    fun rightClicks(p: ServerPlayer) {
        val stack = p.held ?: return
        when (stack.item) {
            Items.fishing_rod -> {
                if (p.hook != null) return removeHook(p)
                p.tally.casts++
                val hook = ServerHook(p)
                p.hook = hook
                val x = hook.x; val y = hook.y; val z = hook.z
                tellBoth { hookAppears(hook.id, p, x, y, z) }
            }
            Items.snowball, Items.egg -> { p.tally.balls++; thrown += Ball(p); spend(p) }
            Items.skull -> { p.tally.heads++; finishMeal(p) }
            else -> if (stack.item is ItemPotion && ItemPotion.isSplash(stack.itemDamage)) {
                p.tally.flasks++
                thrown += Flask(p, stack)
                spend(p)
            } else if (stack.maxItemUseDuration > 0 && p.using == null) {
                if (stack.item === Items.bow && Kit.arrowSlot(p.items) < 0) return
                p.using = stack
                p.useLeft = stack.maxItemUseDuration
                tell(p.other) { otherUses(true) }
            }
        }
    }

    /** Un objet de moins dans la main. */
    fun spend(p: ServerPlayer) {
        val slot = p.slot
        val stack = p.items[slot] ?: return
        p.items[slot] = if (stack.stackSize <= 1) null else stack.copy().also { it.stackSize-- }
        val left = p.items[slot]?.copy()
        tell(p) { slotIs(slot, left) }
    }

    /** Un bloc de feu ou de TNT apparaît chez les deux joueurs. */
    fun places(p: ServerPlayer, item: Item, spot: BlockPos) {
        if (world.getBlockState(spot).block !== Blocks.air) return
        if (item === Item.getItemFromBlock(Blocks.planks)) {
            // Personne ne peut se trouver dans la case
            val cell = AxisAlignedBB(spot.x.toDouble(), spot.y.toDouble(), spot.z.toDouble(), spot.x + 1.0, spot.y + 1.0, spot.z + 1.0)
            if (players.any { it.box.intersectsWith(cell) }) return setsBlock(spot, Blocks.air)
            p.tally.planks++
            setsBlock(spot, Blocks.planks)
            return spend(p)
        }
        if (item === Item.getItemFromBlock(Blocks.tnt)) {
            val tnt = Blast(p, spot.x + 0.5, spot.y.toDouble(), spot.z + 0.5)
            blasts += tnt
            tellBoth { lit(tnt, spot.x + 0.5, spot.y.toDouble(), spot.z + 0.5) }
        } else {
            p.tally.fires++
            players.forEach { it.client.world.setBlock(spot.x, spot.y, spot.z, Blocks.fire) }
        }
        if (item !== Items.flint_and_steel) spend(p)
    }

    fun breaks(spot: BlockPos) = setsBlock(spot, Blocks.air)

    private fun setsBlock(spot: BlockPos, block: Block) {
        world.setBlock(spot.x, spot.y, spot.z, block)
        tellBoth { world.setBlock(spot.x, spot.y, spot.z, block) }
    }

    fun releases(p: ServerPlayer) {
        val using = p.using ?: return
        if (using.item === Items.bow) {
            val t = (using.maxItemUseDuration - p.useLeft) / 20.0
            val force = minOf(1.0, (t * t + t * 2) / 3)
            val quiver = Kit.arrowSlot(p.items)
            val arrowsLeft = p.items.getOrNull(quiver)
            if (force >= 0.1 && arrowsLeft != null) {
                if (--arrowsLeft.stackSize == 0) p.items[quiver] = null
                val copy = p.items[quiver]?.copy()
                tell(p) { slotIs(quiver, copy) }
                p.tally.arrows++
                val arrow = ServerArrow(p, force)
                arrows += arrow
                val x = arrow.x; val y = arrow.y; val z = arrow.z; val mx = arrow.mx; val my = arrow.my; val mz = arrow.mz
                tellBoth { arrowAppears(arrow.id, p, x, y, z, mx, my, mz) }
            }
        }
        stopUsing(p)
    }

    fun removeHook(p: ServerPlayer) {
        val hook = p.hook ?: return
        p.hook = null
        tellBoth { hookGone(hook.id) }
    }

    /** Un joueur touché reste protégé dix ticks : un coup plus fort ne lui fait alors que la différence, sans le repousser. */
    fun hurt(target: ServerPlayer, from: ServerPlayer, amount: Double, isSprinting: Boolean): Boolean {
        if (target.health <= 0) return false
        val isProtected = target.protection > PROTECTED_ABOVE
        if (isProtected && amount <= target.lastDamage) return false
        val raw = if (isProtected) amount - target.lastDamage else amount
        target.lastDamage = amount
        val damage = (if (target.isBlocking) raw * BLOCKED else raw) * from.strength * (target.blitz?.share() ?: Kit.harm)
        val absorbed = minOf(target.absorption, damage)
        target.absorption -= absorbed
        target.health = maxOf(0.0, target.health - (damage - absorbed))
        if (amount > 0 && amount != ARROW) from.tally.swordDamage += damage
        if (damage > 0) showLife(target)
        if (isProtected) return true
        target.protection = PROTECTED_ABOVE + Kit.protection
        tellBoth { hurt(target) }
        val dx = from.x - target.x
        val dz = from.z - target.z
        val length = hypot(dx, dz).coerceAtLeast(1e-4)
        var mx = -dx / length * 0.4
        var my = KNOCK_UP
        var mz = -dz / length * 0.4
        if (isSprinting) {
            mx -= sin(Math.toRadians(from.yaw.toDouble())) * 0.5
            mz += cos(Math.toRadians(from.yaw.toDouble())) * 0.5
            my += 0.1
        }
        tell(target) { me.motionX = mx; me.motionY = my; me.motionZ = mz }
        return true
    }

    companion object {
        /** Points de vie perdus avec l'armure du kit, mesurés dans les duels enregistrés. */
        const val SWORD = 1.9
        const val CRITICAL = 1.4
        const val FIST = 0.3
        const val ARROW = 2.0
        const val BLITZ_ARROW = 8.0
        const val BLOCKED = 0.56
        const val BORDER = 2.0

        private const val KNOCK_UP = 0.36
        private const val PROTECTED_ABOVE = 10

        /** Une pomme ou une tête rend huit points de vie en cinq secondes, un tous les douze ticks. */
        private const val REGENERATION_TICKS = 100
        private const val REGENERATION_STEP = 12
    }
}
