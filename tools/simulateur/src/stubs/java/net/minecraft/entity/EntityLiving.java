package net.minecraft.entity;

import net.minecraft.world.World;

public class EntityLiving extends EntityLivingBase {
    public EntityLiving(World world) { super(world); }
    public EntityLivingBase getAttackTarget() { return null; }
}
