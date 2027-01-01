package net.minecraft.potion;

public class Potion {
    public static final Potion[] potionTypes = new Potion[32];
    public static final Potion moveSpeed = new Potion(1), moveSlowdown = new Potion(2), digSpeed = new Potion(3), digSlowdown = new Potion(4), damageBoost = new Potion(5), heal = new Potion(6), harm = new Potion(7), jump = new Potion(8),
        confusion = new Potion(9), regeneration = new Potion(10), resistance = new Potion(11), fireResistance = new Potion(12), waterBreathing = new Potion(13), invisibility = new Potion(14), blindness = new Potion(15),
        nightVision = new Potion(16), hunger = new Potion(17), weakness = new Potion(18), poison = new Potion(19), wither = new Potion(20), healthBoost = new Potion(21), absorption = new Potion(22), saturation = new Potion(23);
    public final int id;
    public Potion(int id) { this.id = id; potionTypes[id] = this; }
    public int getId() { return id; }
    public String getName() { return "potion." + id; }
    public int getLiquidColor() { return 0; }
}
