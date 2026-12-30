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
import net.minecraft.item.ItemStack

/**
 * Met dans la barre un objet de chaque sorte dont le bot se sert, si le kit l'a rangé dans l'inventaire.
 *
 * @param needed les sortes d'objets, de la plus utile à la moins utile
 */
class HotbarSetup(private val needed: List<(ItemStack) -> Boolean>) {

    private val gesture = Script()
    private var retryAt = 0L

    /** Vrai tant que l'inventaire est ouvert : la stratégie ne doit rien faire d'autre. */
    val isActive: Boolean
        get() = gesture.isRunning

    /** Vrai s'il manque dans la barre une sorte d'objet que la réserve contient. */
    fun isIncomplete(): Boolean = Clock.now() >= retryAt && missing() != null

    /** [isUrgent] dit s'il faut refermer tout de suite. */
    fun start(isUrgent: () -> Boolean) = gesture.run {
        retryAt = Clock.now() + RETRY_MS
        if (openInventory()) {
            while (InventoryScreen.isOpen && !isUrgent()) {
                val wanted = missing() ?: break
                swapWithHotbar(Inventory.find(InventoryScreen.STOCK, wanted), uselessSlot() ?: break)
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

    private fun missing(): ((ItemStack) -> Boolean)? =
        needed.firstOrNull { Inventory.find(matches = it) < 0 && Inventory.find(InventoryScreen.STOCK, it) >= 0 }

    /**
     * Une case vide, un objet dont le bot ne se sert pas, ou un deuxième de la même sorte. Un seau vide ne part qu'en
     * dernier : il peut encore reprendre de l'eau, ou la lave où le bot est pris.
     */
    private fun uselessSlot(): Int? {
        val inventory = mc.thePlayer?.inventory ?: return null
        val useless = Inventory.HOTBAR.filter { slot ->
            val stack = inventory.getStackInSlot(slot) ?: return slot
            needed.none { it(stack) && Inventory.find(matches = it) == slot }
        }
        return useless.firstOrNull { inventory.getStackInSlot(it).item !== Items.bucket } ?: useless.firstOrNull()
    }

    private companion object {
        /** Si le serveur a refusé l'échange, ne pas rouvrir l'inventaire sans arrêt. */
        const val RETRY_MS = 4000L
    }
}
