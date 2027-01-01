package net.minecraft.entity.monster;

public class EntitySlime extends net.minecraft.entity.EntityLiving implements IMob {
    public EntitySlime(net.minecraft.world.World w) { super(w); }
    public int getSlimeSize() { return 1; }
}
