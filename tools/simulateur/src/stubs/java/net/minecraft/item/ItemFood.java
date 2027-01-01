package net.minecraft.item;

public class ItemFood extends Item {
    private int heal = 4;
    public ItemFood healing(int n) { heal = n; return this; }
    public int getHealAmount(ItemStack s) { return heal; }
    public float getSaturationModifier(ItemStack s) { return 0.3f; }
}
