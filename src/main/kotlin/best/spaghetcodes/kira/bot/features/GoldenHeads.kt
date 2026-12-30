package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Inventory
import net.minecraft.item.ItemAppleGold
import net.minecraft.item.ItemSkull
import net.minecraft.item.ItemStack

/** Les têtes en or : une tête de joueur qui se mange d'un clic, ou une pomme en or qui en porte le nom. */
object GoldenHeads {

    /** Case de la première tête en or de la barre, ou -1. */
    fun find(): Int = Inventory.find(matches = ::isHead)

    fun isHead(stack: ItemStack): Boolean =
        stack.item is ItemSkull || stack.item is ItemAppleGold && NAMES.any { stack.displayName.contains(it, ignoreCase = true) }

    private val NAMES = listOf("head", "tête")
}
