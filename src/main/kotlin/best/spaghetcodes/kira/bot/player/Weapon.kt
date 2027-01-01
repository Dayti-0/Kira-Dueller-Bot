package best.spaghetcodes.kira.bot.player

import net.minecraft.enchantment.Enchantment
import net.minecraft.enchantment.EnchantmentHelper
import net.minecraft.item.ItemStack

/**
 * Ce que vaut un coup donné avec un objet, en points de dégâts avant l'armure.
 *
 * Les kits de Blitz n'ont pas tous une bonne épée : certains frappent plus fort avec une hache, une houe ou un bâton.
 */
object Weapon {

    /** [name] : le nom interne de l'objet, « swordIron » ou « hatchetDiamond » par exemple. */
    fun strength(name: String, sharpness: Int): Double {
        val kind = KINDS.firstOrNull { name.startsWith(it.first) }
        val material = MATERIALS.firstOrNull { name.endsWith(it.first) }
        val damage = if (kind == null || material == null) 0.0 else kind.second + material.second
        return 1 + damage + SHARPNESS * sharpness
    }

    fun strength(stack: ItemStack): Double =
        strength(stack.unlocalizedName.removePrefix("item."), EnchantmentHelper.getEnchantmentLevel(Enchantment.sharpness.effectId, stack)) +
            if (EnchantmentHelper.getEnchantmentLevel(Enchantment.fireAspect.effectId, stack) > 0) FLAMES else 0.0

    /** Vrai si l'objet frappe au moins aussi fort qu'une épée en bois. */
    fun isWeapon(stack: ItemStack?): Boolean = stack != null && strength(stack) >= WEAKEST

    private val KINDS = listOf("sword" to 4.0, "hatchet" to 3.0, "pickaxe" to 2.0, "shovel" to 1.0)
    private val MATERIALS = listOf("Wood" to 0.0, "Gold" to 0.0, "Stone" to 1.0, "Iron" to 2.0, "Diamond" to 3.0)
    private const val SHARPNESS = 1.25

    /** Ce que vaut d'enflammer l'adversaire, réparti sur les coups d'un échange : le feu ignore l'armure, mais ne s'ajoute pas. */
    private const val FLAMES = 1.5
    private const val WEAKEST = 5.0
}
