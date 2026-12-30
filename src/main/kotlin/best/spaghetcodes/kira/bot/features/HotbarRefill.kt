package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.Script
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.InventoryScreen
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.player.openInventory
import best.spaghetcodes.kira.bot.player.swapWithHotbar
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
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
    fun missing(): Int = if (Clock.now() < retryAt) 0 else minOf(freeSlots().size, Potions.count(InventoryScreen.STOCK, Potion.heal))

    /** [isUrgent] dit, avant chaque potion, si l'adversaire est trop près pour en prendre une de plus. */
    fun start(isUrgent: (taken: Int) -> Boolean) = gesture.run {
        retryAt = Clock.now() + RETRY_MS
        if (openInventory()) {
            var taken = 0
            for (slot in freeSlots()) {
                if (!InventoryScreen.isOpen || isUrgent(taken)) break
                val from = next()
                if (from >= 0) swapWithHotbar(from, slot)
                taken++
            }
        }
        InventoryScreen.close()
        Inventory.select("sword")
        Movement.startForward()
        Movement.startSprinting()
    }

    /** À appeler aussi quand le combat s'arrête : l'inventaire resterait ouvert. */
    fun close() {
        if (isActive) InventoryScreen.close()
    }

    /** Case à prendre dans la réserve : d'abord ce qui manque complètement, puis des potions de soin. */
    private fun next(): Int =
        ESSENTIALS.firstOrNull { Potions.find(it) < 0 && Potions.count(InventoryScreen.STOCK, it) > 0 }
            ?.let { Potions.find(it, slots = InventoryScreen.STOCK) } ?: Potions.find(Potion.heal, slots = InventoryScreen.STOCK)

    /** Cases vides, ou occupées par la fiole vide d'une potion bue. */
    private fun freeSlots(): List<Int> {
        val inventory = mc.thePlayer?.inventory ?: return emptyList()
        return Inventory.HOTBAR.filter { slot -> inventory.getStackInSlot(slot).let { it == null || it.item === Items.glass_bottle } }
    }

    private companion object {
        val ESSENTIALS = listOf(Potion.moveSpeed, Potion.fireResistance)
        const val RETRY_MS = 1200L
    }
}
