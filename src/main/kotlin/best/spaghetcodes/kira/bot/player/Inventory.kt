package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import net.minecraft.enchantment.Enchantment
import net.minecraft.enchantment.EnchantmentHelper
import net.minecraft.item.ItemBow
import net.minecraft.item.ItemStack

/**
 * Barre d'objets du joueur (les neuf cases du bas).
 *
 * Retient la case que le bot a choisie : une touche, la molette, le serveur ou un autre mod peuvent en changer sans lui.
 */
object Inventory {

    val HOTBAR = 0..8
    private val ALL = 0..35
    private const val NONE = -1

    private var chosen = NONE

    /** Dernière fois que l'objet en main a changé sans que le bot l'ait voulu. */
    var takenBackAt = 0L
        private set

    /** Case du premier objet de [slots] qui remplit la condition, ou -1. */
    fun find(slots: IntRange = HOTBAR, matches: (ItemStack) -> Boolean): Int {
        val inventory = mc.thePlayer?.inventory ?: return -1
        return slots.firstOrNull { slot -> inventory.getStackInSlot(slot)?.let(matches) == true } ?: -1
    }

    fun has(item: String): Boolean = find { it.isNamed(item) } >= 0

    fun hasDamage(damage: Int): Boolean = find { it.itemDamage == damage } >= 0

    /** Nombre d'exemplaires de [item] dans tout l'inventaire, et pas seulement dans la barre. */
    fun count(item: String): Int = count(ALL) { it.isNamed(item) }

    /** Nombre d'exemplaires, dans [slots], des objets qui remplissent la condition. */
    fun count(slots: IntRange, matches: (ItemStack) -> Boolean): Int {
        val inventory = mc.thePlayer?.inventory ?: return 0
        return slots.sumOf { slot -> inventory.getStackInSlot(slot)?.takeIf(matches)?.stackSize ?: 0 }
    }

    /** Prend en main l'objet dont le nom contient [item] (« sword », « rod », « bow »…). */
    fun select(item: String): Boolean = selectSlot(find { it.isNamed(item) })

    /** Prend en main l'objet qui a cette valeur de dégâts : c'est ce qui distingue les potions. */
    fun selectByDamage(damage: Int): Boolean = selectSlot(find { it.itemDamage == damage })

    fun selectSlot(slot: Int): Boolean {
        val inventory = mc.thePlayer?.inventory ?: return false
        if (slot !in HOTBAR) return false
        // Un clic droit ne vaut que pour l'objet en main : gardé, il lèverait l'épée ou lancerait l'objet suivant.
        // L'arc est à part, car le relâcher ferait partir la flèche
        if (slot != inventory.currentItem && Mouse.isRightDown && inventory.getCurrentItem()?.item !is ItemBow) Mouse.releaseRight()
        inventory.currentItem = slot
        chosen = slot
        return true
    }

    /** Un combat commence : le bot n'a encore rien choisi. */
    fun forgetChoice() {
        chosen = NONE
    }

    /**
     * Reprend l'objet choisi par le bot si autre chose a pris sa place, et l'épée tant qu'il n'a rien choisi.
     *
     * À appeler à la fin du tick. Au début, le jeu n'aurait pas encore dit au serveur que la case a changé, et ne lui
     * dirait donc jamais qu'elle est revenue.
     */
    fun takeBack() {
        val inventory = mc.thePlayer?.inventory ?: return
        if (chosen == NONE) select("sword")
        if (chosen == NONE || inventory.currentItem == chosen) return
        inventory.currentItem = chosen
        takenBackAt = Clock.now()
    }

    /** Prend en main une case vide ou, à défaut, des flèches : rien qui se lance ou se consomme au clic droit. */
    fun selectIdleSlot(): Boolean {
        val inventory = mc.thePlayer?.inventory ?: return false
        val empty = HOTBAR.firstOrNull { inventory.getStackInSlot(it) == null }
        return selectSlot(empty ?: find { it.isNamed("arrow") })
    }

    /** Le bot a choisi cet objet, même si autre chose vient de prendre sa place. */
    fun hasChosen(item: String): Boolean =
        chosen != NONE && mc.thePlayer?.inventory?.getStackInSlot(chosen)?.isNamed(item) == true

    fun isHolding(item: String): Boolean = mc.thePlayer?.heldItem?.isNamed(item) == true

    /** L'arc en main a l'enchantement Infinité : tirer ne coûte pas de flèche. */
    fun isHoldingInfinity(): Boolean =
        EnchantmentHelper.getEnchantmentLevel(Enchantment.infinity.effectId, mc.thePlayer?.heldItem) > 0

    private fun ItemStack.isNamed(name: String): Boolean =
        unlocalizedName.contains(name, ignoreCase = true) || displayName.contains(name, ignoreCase = true)
}
