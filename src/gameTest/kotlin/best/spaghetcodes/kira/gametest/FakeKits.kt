package best.spaghetcodes.kira.gametest

import net.minecraft.enchantment.Enchantment
import net.minecraft.entity.player.EntityPlayerMP
import net.minecraft.init.Items
import net.minecraft.inventory.InventoryBasic
import net.minecraft.item.Item
import net.minecraft.item.ItemStack

/** Deux des kits du Blitz d'Hypixel, avec leurs vrais objets. */
enum class FakeKit(val title: String, private val icon: Item, private val hotbar: List<ItemStack>, private val armor: List<Item>) {
    KNIGHT(
        "Knight", Items.golden_helmet,
        listOf(ItemStack(Items.iron_sword), ItemStack(Items.fishing_rod), ItemStack(Items.stone_axe), ItemStack(Items.cooked_beef, 5)),
        listOf(Items.golden_helmet, Items.golden_chestplate, Items.golden_leggings, Items.golden_boots)
    ),
    ROGUE(
        "Rogue", Items.bow,
        listOf(
            ItemStack(Items.iron_sword).apply { addEnchantment(Enchantment.knockback, 1) },
            ItemStack(Items.wooden_sword).apply { addEnchantment(Enchantment.knockback, 5) },
            ItemStack(Items.bow).apply { addEnchantment(Enchantment.power, 3) }, ItemStack(Items.fishing_rod),
            ItemStack(Items.potionitem, 3, SPLASH_WEAKNESS), ItemStack(Items.potionitem, 3, SPLASH_INVISIBILITY),
            ItemStack(Items.stone_axe), ItemStack(Items.cooked_beef, 5), ItemStack(Items.arrow, 5)
        ),
        listOf(Items.leather_helmet, Items.leather_chestplate, Items.leather_leggings, Items.iron_boots)
    );

    fun icon(): ItemStack = ItemStack(icon).setStackDisplayName("§a$title Kit §7(X)")

    fun equip(player: EntityPlayerMP) {
        player.inventory.clear()
        hotbar.forEachIndexed { slot, item -> player.inventory.setInventorySlotContents(slot, item.copy()) }
        armor.forEachIndexed { slot, item -> player.inventory.armorInventory[3 - slot] = ItemStack(item) }
        player.inventory.currentItem = 0
    }
}

/**
 * Le menu des kits, supposé : un coffre de deux pages, qui s'ouvre d'un clic droit avec un objet de la barre.
 *
 * Un kit est choisi quand le joueur prend son icône.
 */
class KitMenu(private val player: EntityPlayerMP) {

    @Volatile var chosen: FakeKit? = null
        private set
    private var page: InventoryBasic? = null
    private var isSecondPage = false

    /** À appeler à chaque tick du serveur. */
    fun tick() {
        val page = page ?: return
        val clicked = icons().keys.firstOrNull { page.getStackInSlot(it) == null } ?: return
        this.page = null
        player.inventory.itemStack = null
        when (clicked) {
            NEXT -> open(isSecond = true)
            else -> {
                chosen = if (isSecondPage) FakeKit.ROGUE else FakeKit.KNIGHT
                player.closeScreen()
            }
        }
    }

    /** Vrai si cet objet ouvre le menu. */
    fun use(held: ItemStack?): Boolean {
        if (held?.item !== Items.nether_star) return false
        open(isSecond = false)
        return true
    }

    private fun open(isSecond: Boolean) {
        isSecondPage = isSecond
        val inventory = InventoryBasic("Kit Selector", true, 27)
        icons().forEach { (slot, icon) -> inventory.setInventorySlotContents(slot, icon) }
        page = inventory
        player.displayGUIChest(inventory)
    }

    private fun icons(): Map<Int, ItemStack> =
        if (isSecondPage) mapOf(11 to FakeKit.ROGUE.icon())
        else mapOf(10 to FakeKit.KNIGHT.icon(), NEXT to ItemStack(Items.arrow).setStackDisplayName("§aNext Page"))

    companion object {
        private const val NEXT = 26

        fun selector(): ItemStack = ItemStack(Items.nether_star).setStackDisplayName("§aKit Selector §7(Right Click)")
    }
}

private const val SPLASH_WEAKNESS = 16424
private const val SPLASH_INVISIBILITY = 16430
