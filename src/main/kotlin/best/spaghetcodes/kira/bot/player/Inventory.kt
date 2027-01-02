package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import net.minecraft.enchantment.Enchantment
import net.minecraft.enchantment.EnchantmentHelper
import net.minecraft.item.ItemBow
import net.minecraft.item.ItemFishingRod
import net.minecraft.item.ItemStack
import net.minecraft.item.ItemSword

/**
 * Barre d'objets du joueur (les neuf cases du bas).
 *
 * Retient la case que le bot a choisie : une touche, la molette, le serveur ou un autre mod peuvent en changer sans lui.
 */
object Inventory {

    val HOTBAR = 0..8
    private val ALL = 0..35
    private const val SWORD = "sword"
    private const val CLEARLY_BETTER = 0.9
    private const val NONE = -1

    private var chosen = NONE

    /** Case vide prise par [putAway], ou [NONE]. */
    private var bare = NONE

    /** Dernière fois que l'objet en main a changé sans que le bot l'ait voulu. */
    var takenBackAt = 0L
        private set

    /** Case du premier objet de [slots] qui remplit la condition, ou -1. */
    fun find(slots: IntRange = HOTBAR, matches: (ItemStack) -> Boolean): Int {
        val inventory = mc.thePlayer?.inventory ?: return -1
        return slots.firstOrNull { slot -> inventory.getStackInSlot(slot)?.let(matches) == true } ?: -1
    }

    fun has(item: String): Boolean = slotOf(item) >= 0

    fun hasDamage(damage: Int): Boolean = find { it.itemDamage == damage } >= 0

    /** Nombre d'exemplaires de [item] dans tout l'inventaire, et pas seulement dans la barre. */
    fun count(item: String): Int = count(ALL) { it.isNamed(item) }

    /** Nombre d'exemplaires, dans [slots], des objets qui remplissent la condition. */
    fun count(slots: IntRange, matches: (ItemStack) -> Boolean): Int {
        val inventory = mc.thePlayer?.inventory ?: return 0
        return slots.sumOf { slot -> inventory.getStackInSlot(slot)?.takeIf(matches)?.stackSize ?: 0 }
    }

    /** Prend en main l'objet dont le nom contient [item] (« rod », « bow »…). « sword » prend la meilleure arme. */
    fun select(item: String): Boolean = selectSlot(slotOf(item))

    private fun slotOf(item: String): Int = if (item == SWORD) weaponSlot() else find { it.isNamed(item) }

    /**
     * Case de la meilleure épée ou, dans un kit qui en a une, de l'arme qui frappe nettement plus fort qu'elle. À force
     * presque égale, l'épée passe devant : elle seule sait parer. Jamais la canne, même enchantée comme celle du Pêcheur :
     * toujours en main, elle ne lâcherait plus son hameçon, et le bot ne frappe pas avec elle. -1 sans épée.
     */
    private fun weaponSlot(): Int {
        val inventory = mc.thePlayer?.inventory ?: return -1
        val armed = HOTBAR.filter { slot -> inventory.getStackInSlot(slot)?.let { it.item !is ItemFishingRod } == true }
        fun strength(slot: Int) = Weapon.strength(inventory.getStackInSlot(slot)!!)
        val sword = armed.filter { inventory.getStackInSlot(it)!!.isNamed(SWORD) }.maxByOrNull(::strength) ?: return -1
        val best = armed.maxByOrNull(::strength) ?: return sword
        return if (strength(best) >= strength(sword) + CLEARLY_BETTER) best else sword
    }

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
        bare = NONE
        return true
    }

    /** Range l'arme exprès, pour la case vide [slot]. Elle revient dès que le bot prend autre chose. */
    fun putAway(slot: Int) {
        if (selectSlot(slot)) bare = slot
    }

    /** L'épée n'est pas en main, et ce n'est pas exprès : voir [putAway]. */
    fun lacksSword(): Boolean = !isHolding(SWORD) && bare == NONE

    /** Un combat commence : le bot n'a encore rien choisi. */
    fun forgetChoice() {
        chosen = NONE
        bare = NONE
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

    fun hasChosen(slot: Int): Boolean = chosen == slot

    fun isHolding(item: String): Boolean {
        if (item == SWORD) return mc.thePlayer?.inventory?.currentItem?.let { it == weaponSlot() } == true
        return mc.thePlayer?.heldItem?.isNamed(item) == true
    }

    /** Seule une épée permet de parer. */
    fun canBlock(): Boolean = mc.thePlayer?.heldItem?.item is ItemSword

    /** L'arc en main a l'enchantement Infinité : tirer ne coûte pas de flèche. */
    fun isHoldingInfinity(): Boolean =
        EnchantmentHelper.getEnchantmentLevel(Enchantment.infinity.effectId, mc.thePlayer?.heldItem) > 0

    private fun ItemStack.isNamed(name: String): Boolean =
        unlocalizedName.contains(name, ignoreCase = true) || displayName.contains(name, ignoreCase = true)
}
