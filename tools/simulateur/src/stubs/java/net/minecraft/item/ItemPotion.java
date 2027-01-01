package net.minecraft.item;

import net.minecraft.potion.PotionEffect;
import java.util.List;

public class ItemPotion extends Item {
    public static boolean isSplash(int meta) { return (meta & 16384) != 0; }
    public List<PotionEffect> getEffects(ItemStack s) { return java.util.Collections.emptyList(); }
    public List<PotionEffect> getEffects(int meta) { return java.util.Collections.emptyList(); }
}
