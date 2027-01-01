package simulateur

import com.mojang.authlib.GameProfile
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.client.multiplayer.WorldClient
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.item.EntityTNTPrimed
import net.minecraft.entity.projectile.EntityArrow
import net.minecraft.entity.projectile.EntityFishHook
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.item.ItemFood
import net.minecraft.item.ItemPotion
import net.minecraft.item.ItemStack
import net.minecraft.item.ItemSword
import net.minecraft.potion.PotionEffect
import net.minecraft.util.MovementInput
import net.minecraft.util.MovingObjectPosition
import java.util.UUID

/** L'écran d'un joueur : son propre corps, qu'il déplace lui-même, et tout le reste tel que le serveur le lui a dit. */
abstract class Client(protected val server: Server, val self: ServerPlayer, val world: WorldClient) {

    val me = object : EntityPlayerSP(world, profile(self.name)) {
        override fun swingItem() {
            super.swingItem()
            send { swung(self) }
        }
    }
    val him = EntityPlayer(world, profile(self.other.name))
    val glide = Glide(him)
    protected val input = MovementInput()

    private val hooks = HashMap<Int, EntityFishHook>()
    private val arrows = HashMap<Int, EntityArrow>()
    private val blasts = HashMap<Blast, EntityTNTPrimed>()
    private var sentSlot = 0
    private var sentSprint = false
    private var rightClickPause = 0
    protected var now = 0.0

    init {
        self.client = this
        me.setPosition(self.x, self.y, self.z)
        him.setPosition(self.other.x, self.other.y, self.other.z)
        glide.to(him.posX, him.posY, him.posZ, 0f, 0f, true)
        for (i in 0 until 36) me.inventory.mainInventory[i] = self.items[i]?.copy()
        for ((body, name) in listOf(me to self.name, him to self.other.name)) for (i in 0..3) {
            body.inventory.armorInventory[i] = if (Kit.isBlitz) BlitzStock.worn(name).getOrNull(i) else ItemStack(Items.diamond_helmet)
        }
        him.inventory.mainInventory[0] = self.other.held?.copy()
        world.playerEntities += me
        world.playerEntities += him
    }

    protected fun send(action: Server.() -> Unit) = self.up.send(now) { server.action() }

    /** Les messages du serveur arrivent entre deux ticks. */
    fun receive(now: Double) {
        this.now = now
        self.down.deliver(now)
    }

    abstract fun tick()

    /** Le tick du jeu lui-même : clics, puis déplacement, puis le reste du monde. */
    protected fun play(isUseDown: Boolean, holdsSprint: Boolean, readKeys: MovementInput.() -> Unit) {
        if (rightClickPause > 0) rightClickPause--
        sendSlot()
        if (me.isUsingItem && !isUseDown) letGo()
        if (isUseDown && rightClickPause == 0 && !me.isUsingItem) rightClick()
        me.live(input, holdsSprint, readKeys)
        if (me.isSprinting != sentSprint) {
            sentSprint = me.isSprinting
            val on = sentSprint
            send { self.isSprinting = on }
        }
        val x = me.posX; val y = me.posY; val z = me.posZ; val yaw = me.rotationYaw; val pitch = me.rotationPitch; val ground = me.onGround
        send { moved(self, x, y, z, yaw, pitch, ground) }
        glide.tick()
        for (arrow in arrows.values) {
            arrow.ticksExisted++
            arrow.prevPosX = arrow.posX; arrow.prevPosY = arrow.posY; arrow.prevPosZ = arrow.posZ
            arrow.setPosition(arrow.posX + arrow.motionX, arrow.posY + arrow.motionY, arrow.posZ + arrow.motionZ)
            arrow.motionX *= 0.99; arrow.motionZ *= 0.99; arrow.motionY = arrow.motionY * 0.99 - 0.05
        }
    }

    private fun sendSlot() {
        val slot = me.inventory.currentItem
        if (slot == sentSlot) return
        sentSlot = slot
        send { holds(self, slot) }
    }

    fun letGo() {
        send { releases(self) }
        me.clearItemInUse()
    }

    fun rightClick() {
        rightClickPause = 4
        val stack = me.heldItem ?: return
        sendSlot()
        send { rightClicks(self) }
        when (stack.item) {
            is ItemSword, is ItemFood, Items.milk_bucket -> me.setItemInUse(stack, stack.maxItemUseDuration)
            is ItemPotion -> if (!ItemPotion.isSplash(stack.itemDamage)) me.setItemInUse(stack, stack.maxItemUseDuration)
            Items.flint_and_steel, Items.fire_charge, Item.getItemFromBlock(Blocks.tnt), Item.getItemFromBlock(Blocks.planks) -> useOnBlock(stack)
            Items.bow -> if (Kit.arrowSlot(me.inventory.mainInventory) >= 0) me.setItemInUse(stack, stack.maxItemUseDuration)
            Items.fishing_rod -> me.swingItem()
        }
    }

    /** Un briquet, une boule de feu ou de la TNT ne sert que sur un bloc : un joueur devant le cache. */
    private fun useOnBlock(stack: ItemStack) {
        val hit = lookedAt(me, him, 1f)?.takeIf { it.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK } ?: return
        val spot = hit.blockPos.offset(hit.sideHit)
        me.swingItem()
        send { places(self, stack.item, spot) }
    }

    /** Frapper coupe la course de celui qui frappe, même si l'autre est encore protégé. */
    fun strike() {
        sendSlot()
        send { attacks(self) }
        if (me.isSprinting) {
            me.motionX *= 0.6
            me.motionZ *= 0.6
            me.isSprinting = false
        }
    }

    // --- Ce qu'annonce le serveur

    open fun hurt(who: ServerPlayer) {
        val body = if (who === self) me else him
        body.hurtTime = 10
        body.hurtResistantTime = 20
    }

    fun life(who: ServerPlayer, health: Double, absorption: Double) {
        val body = if (who === self) me else him
        body.health = health.toFloat()
        body.absorptionAmount = absorption.toFloat()
    }

    fun slotIs(slot: Int, stack: ItemStack?) { me.inventory.mainInventory[slot] = stack }

    fun itemUsed(slot: Int, left: ItemStack?) {
        me.inventory.mainInventory[slot] = left
        me.clearItemInUse()
    }

    fun regenerates(ticks: Int) = me.addPotionEffect(PotionEffect(10, ticks, 2))

    /** Les effets d'un joueur viennent de changer : les siens avec leur durée, ceux de l'autre à la seule couleur de ses volutes. */
    fun effects(who: ServerPlayer, effects: List<PotionEffect>, color: Int, maxHealth: Float, food: Int) {
        val body = if (who === self) me else him
        body.maxHealth = maxHealth
        body.dataWatcher.setWatchableObjectInt(SWIRLS, color)
        if (who !== self) return
        me.clearActivePotions()
        effects.forEach(me::addPotionEffect)
        me.foodStats.foodLevel = food
    }

    fun otherHolds(stack: ItemStack?) {
        him.inventory.mainInventory[0] = stack
        if (him.isUsingItem) him.clearItemInUse()
    }

    fun otherUses(isOn: Boolean) {
        val stack = him.heldItem
        if (isOn && stack != null) him.setItemInUse(stack, stack.maxItemUseDuration) else him.clearItemInUse()
    }

    fun hookAppears(id: Int, owner: ServerPlayer, x: Double, y: Double, z: Double) {
        val body = if (owner === self) me else him
        val hook = EntityFishHook(world, body)
        hook.setPosition(x, y, z)
        hooks[id] = hook
        world.loadedEntityList += hook
        body.fishEntity = hook
    }

    fun hookMoved(id: Int, x: Double, y: Double, z: Double) {
        val hook = hooks[id] ?: return
        hook.prevPosX = hook.posX; hook.prevPosY = hook.posY; hook.prevPosZ = hook.posZ
        hook.setPosition(x, y, z)
    }

    fun hookGone(id: Int) {
        val hook = hooks.remove(id) ?: return
        hook.isDead = true
        world.loadedEntityList -= hook
        if (hook.angler.fishEntity === hook) hook.angler.fishEntity = null
    }

    fun arrowAppears(id: Int, owner: ServerPlayer, x: Double, y: Double, z: Double, mx: Double, my: Double, mz: Double) {
        val arrow = EntityArrow(world)
        arrow.shootingEntity = if (owner === self) me else him
        arrow.setPosition(x, y, z)
        arrow.motionX = mx; arrow.motionY = my; arrow.motionZ = mz
        arrows[id] = arrow
        world.loadedEntityList += arrow
    }

    fun arrowGone(id: Int) {
        val arrow = arrows.remove(id) ?: return
        arrow.isDead = true
        world.loadedEntityList -= arrow
    }

    /** Une TNT s'allume, puis explose. */
    fun lit(tnt: Blast, x: Double, y: Double, z: Double) {
        val body = EntityTNTPrimed(world)
        body.setPosition(x, y, z)
        blasts[tnt] = body
        world.loadedEntityList += body
    }

    fun exploded(tnt: Blast) {
        world.loadedEntityList -= blasts.remove(tnt) ?: return
    }

    fun burns(who: ServerPlayer, isOnFire: Boolean) {
        (if (who === self) me else him).isBurning = isOnFire
    }

    private companion object {
        const val SWIRLS = 7
        fun profile(name: String) = GameProfile(UUID.nameUUIDFromBytes(name.toByteArray()), name)
    }
}
