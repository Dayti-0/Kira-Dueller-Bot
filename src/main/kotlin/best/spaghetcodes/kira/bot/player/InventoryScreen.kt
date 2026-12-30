package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.bot.ScriptScope
import best.spaghetcodes.kira.bot.pause
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.core.mc
import net.minecraft.client.gui.inventory.GuiInventory
import net.minecraft.client.settings.KeyBinding

/** L'inventaire ouvert à l'écran, comme par un joueur : on ne bouge plus, et on déplace un objet à la fois. */
object InventoryScreen {

    /** Les cases de l'inventaire hors de la barre : elles ont le même numéro dans la fenêtre. */
    val STOCK = 9..35

    val isOpen: Boolean
        get() = mc.currentScreen is GuiInventory

    fun close() {
        if (isOpen) mc.thePlayer?.closeScreen()
    }
}

/** Lâche tout et ouvre l'inventaire. Faux si le jeu ne l'a pas ouvert. */
suspend fun ScriptScope.openInventory(): Boolean {
    Mouse.stopClicking()
    Mouse.releaseRight()
    Movement.clearAll()
    Movement.stopRandomStrafe()
    Aim.heldYaw = null
    KeyBinding.onTick(mc.gameSettings.keyBindInventory.keyCode)
    if (!waitUntil(OPEN_TIMEOUT_MS) { InventoryScreen.isOpen }) return false
    pause(90..140)
    return true
}

/** Échange la case [from] de la réserve avec la case [slot] de la barre, puis marque un temps. */
suspend fun ScriptScope.swapWithHotbar(from: Int, slot: Int) {
    val player = mc.thePlayer ?: return
    mc.playerController.windowClick(player.inventoryContainer.windowId, from, slot, SWAP, player)
    pause(85..125)
}

/** Le clic qui échange la case sous la souris avec une case de la barre. */
private const val SWAP = 2
private const val OPEN_TIMEOUT_MS = 250
