package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.pause
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import net.minecraft.client.gui.inventory.GuiInventory
import net.minecraft.client.settings.KeyBinding
import net.minecraft.init.Items
import net.minecraft.potion.Potion

/**
 * Remplit la barre avec les potions rangées dans l'inventaire.
 *
 * Comme un joueur : il ouvre l'inventaire, donc s'arrête, puis envoie chaque potion dans une case vide avec la touche
 * de cette case. Il referme dès que l'adversaire approche.
 */
class HotbarRefill {

    private val gesture = Script()
    private var retryAt = 0L

    /** Vrai tant que l'inventaire est ouvert : la stratégie ne doit rien faire d'autre. */
    val isActive: Boolean
        get() = gesture.isRunning

    /** Nombre de cases qu'une potion de soin de la réserve pourrait occuper. */
    fun missing(): Int = if (Clock.now() < retryAt) 0 else minOf(freeSlots().size, Potions.count(STOCK, Potion.heal))

    /** [isUrgent] dit, avant chaque potion, si l'adversaire est trop près pour en prendre une de plus. */
    fun start(isUrgent: (taken: Int) -> Boolean) = gesture.run {
        retryAt = Clock.now() + RETRY_MS
        Mouse.stopClicking()
        Mouse.releaseRight()
        Movement.clearAll()
        Strafe.stop()
        Aim.heldYaw = null
        KeyBinding.onTick(mc.gameSettings.keyBindInventory.keyCode)
        if (!waitUntil(OPEN_TIMEOUT_MS, ::isOpen)) return@run resume()
        pause(90..140)
        var taken = 0
        for (slot in freeSlots()) {
            if (!isOpen() || isUrgent(taken)) break
            take(slot)
            taken++
            pause(85..125)
        }
        close()
        resume()
    }

    /** À appeler aussi quand le combat s'arrête : l'inventaire resterait ouvert. */
    fun close() {
        if (isActive && isOpen()) mc.thePlayer?.closeScreen()
    }

    private fun resume() {
        Inventory.select("sword")
        Movement.startForward()
        Movement.startSprinting()
    }

    /** D'abord ce qui manque complètement, puis des potions de soin. */
    private fun take(slot: Int) {
        val player = mc.thePlayer ?: return
        val from = ESSENTIALS.firstOrNull { Potions.find(it) < 0 && Potions.count(STOCK, it) > 0 }
            ?.let { Potions.find(it, slots = STOCK) } ?: Potions.find(Potion.heal, slots = STOCK)
        if (from < 0) return
        mc.playerController.windowClick(player.inventoryContainer.windowId, from, slot, SWAP, player)
    }

    /** Cases vides, ou occupées par la fiole vide d'une potion bue. */
    private fun freeSlots(): List<Int> {
        val inventory = mc.thePlayer?.inventory ?: return emptyList()
        return Inventory.HOTBAR.filter { slot -> inventory.getStackInSlot(slot).let { it == null || it.item === Items.glass_bottle } }
    }

    private fun isOpen() = mc.currentScreen is GuiInventory

    private companion object {
        /** Les cases de l'inventaire hors de la barre : elles ont le même numéro dans la fenêtre. */
        val STOCK = 9..35
        val ESSENTIALS = listOf(Potion.moveSpeed, Potion.fireResistance)

        /** Le clic qui échange la case sous la souris avec une case de la barre. */
        const val SWAP = 2
        const val OPEN_TIMEOUT_MS = 250
        const val RETRY_MS = 1200L
    }
}
