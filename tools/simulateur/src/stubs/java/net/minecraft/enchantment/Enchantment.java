package net.minecraft.enchantment;

public class Enchantment {
    public static final Enchantment protection = new Enchantment(0), sharpness = new Enchantment(16), knockback = new Enchantment(19), fireAspect = new Enchantment(20), power = new Enchantment(48), punch = new Enchantment(49),
        flame = new Enchantment(50), infinity = new Enchantment(51), unbreaking = new Enchantment(34), efficiency = new Enchantment(32);
    public final int effectId;
    public Enchantment(int id) { effectId = id; }
}
