package net.minecraft.entity.projectile;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

public class EntityFishHook extends Entity {
    public EntityPlayer angler;
    public Entity caughtEntity;
    public EntityFishHook(World w, EntityPlayer angler) { super(w); this.angler = angler; width = height = 0.25f; }
}
