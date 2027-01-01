package net.minecraft.entity.monster;

public class EntityCreeper extends net.minecraft.entity.EntityLiving implements IMob {
    public EntityCreeper(net.minecraft.world.World w) { super(w); }
    public int getCreeperState() { return -1; }
}
