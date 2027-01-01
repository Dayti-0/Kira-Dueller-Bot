package simulateur

import com.mojang.authlib.GameProfile
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.client.multiplayer.WorldClient
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.projectile.EntityArrow
import net.minecraft.entity.projectile.EntityFishHook
import net.minecraft.init.Items
import net.minecraft.item.ItemStack
import net.minecraft.potion.PotionEffect
import net.minecraft.util.MovementInput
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
        him.inventory.mainInventory[0] = self.other.items[0]?.copy()
        for (body in listOf(me, him)) for (i in 0..3) body.inventory.armorInventory[i] = ItemStack(Items.diamond_helmet)
        world.playerEntities += me
        world.playerEntities += him
    }

    private fun send(action: Server.() -> Unit) = self.up.send(now) { server.action() }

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
            Items.diamond_sword, Items.golden_apple -> me.setItemInUse(stack, stack.maxItemUseDuration)
            Items.bow -> if (me.inventory.mainInventory[Kit.ARROWS] != null) me.setItemInUse(stack, stack.maxItemUseDuration)
            Items.fishing_rod -> me.swingItem()
        }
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

    private companion object { fun profile(name: String) = GameProfile(UUID.nameUUIDFromBytes(name.toByteArray()), name) }
}
