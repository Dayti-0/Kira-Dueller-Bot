package net.minecraft.entity.projectile;

import net.minecraft.entity.Entity;
import net.minecraft.world.World;

public class EntityArrow extends Entity {
    public Entity shootingEntity;
    public int arrowShake;
    public boolean inGround;
    public EntityArrow(World w) { super(w); width = height = 0.5f; }
    public boolean getIsCritical() { return false; }
}
