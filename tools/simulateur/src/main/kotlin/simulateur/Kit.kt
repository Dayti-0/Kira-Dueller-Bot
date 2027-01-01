package simulateur

import best.spaghetcodes.kira.bot.BotMode
import net.minecraft.init.Items
import net.minecraft.item.ItemStack

/**
 * Les affaires du mode simulé. Le kit d'UHC est rangé comme dans les duels enregistrés, sans les seaux ni les planches :
 * le terrain reste plat. Celui d'OP n'a pas ses potions, et celui de Classic n'a que l'épée, la canne et l'arc.
 */
object Kit {
    val mode = BotMode.valueOf(System.getProperty("mode") ?: "UHC")
    val isBlitz = mode == BotMode.BLITZ
    private val isUhc = mode == BotMode.UHC
    private val hasApples = isUhc || mode == BotMode.OP
    private val arrows = System.getProperty("arrows")?.toInt() ?: if (hasApples) 16 else 5

    /** Un coup fait plus mal en Classic, où l'armure est en fer : 2,4 points de vie au lieu de 1,9. « -Dharm=0.001 » : personne ne meurt. */
    val harm = (if (hasApples) 1.0 else 1.26) * (System.getProperty("harm")?.toDouble() ?: 1.0)

    const val SWORD = 0
    const val ROD = 1
    const val HEADS = 5
    const val APPLES = 7
    const val BOW = 8
    const val ARROWS = 9

    fun items(name: String): Array<ItemStack?> = if (isBlitz) BlitzStock.items(name) else arrayOfNulls<ItemStack>(36).also {
        it[SWORD] = ItemStack(Items.diamond_sword)
        it[ROD] = ItemStack(Items.fishing_rod)
        if (isUhc) it[HEADS] = ItemStack(Items.skull, 3, 3)
        if (hasApples) it[APPLES] = ItemStack(Items.golden_apple, 6)
        it[BOW] = ItemStack(Items.bow)
        if (arrows > 0) it[ARROWS] = ItemStack(Items.arrow, arrows)
    }

    /** Case des flèches, ou -1 : chaque kit du Blitz range les siennes où il veut. */
    fun arrowSlot(items: Array<ItemStack?>): Int = items.indexOfFirst { it?.item === Items.arrow }
}
