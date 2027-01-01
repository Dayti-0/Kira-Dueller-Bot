package net.minecraft.enchantment;

import net.minecraft.item.ItemStack;

public class EnchantmentHelper {
    public static int getEnchantmentLevel(int id, ItemStack s) { return s == null ? 0 : s.enchantments.getOrDefault(id, 0); }
}
