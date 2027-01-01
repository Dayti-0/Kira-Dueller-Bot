package net.minecraft.entity;

import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public class EntityLivingBase extends Entity {
    public int hurtTime, maxHurtTime = 10, maxHurtResistantTime = 20, jumpTicks, swingProgressInt;
    public boolean isSwingInProgress;
    public float moveStrafing, moveForward, rotationYawHead, renderYawOffset, jumpMovementFactor = 0.02f;
    private float health = 20, maxHealth = 20, absorption, aiMoveSpeed = 0.1f;
    private final Map<Integer, PotionEffect> effects = new HashMap<>();
    private final DataWatcher watcher = new DataWatcher();

    public EntityLivingBase(World world) { super(world); }

    public float getHealth() { return health; }
    public void setHealth(float h) { health = Math.max(0, Math.min(h, maxHealth)); }
    public float getMaxHealth() { return maxHealth; }
    public void setMaxHealth(float h) { maxHealth = h; }
    public float getAbsorptionAmount() { return absorption; }
    public void setAbsorptionAmount(float a) { absorption = Math.max(0, a); }
    public boolean isPotionActive(Potion p) { return effects.containsKey(p.id); }
    public boolean isPotionActive(int id) { return effects.containsKey(id); }
    public PotionEffect getActivePotionEffect(Potion p) { return effects.get(p.id); }
    public Collection<PotionEffect> getActivePotionEffects() { return effects.values(); }
    public void addPotionEffect(PotionEffect e) { effects.put(e.getPotionID(), e); }
    public void removePotionEffect(int id) { effects.remove(id); }
    public void clearActivePotions() { effects.clear(); }
    public DataWatcher getDataWatcher() { return watcher; }
    public float getAIMoveSpeed() { return aiMoveSpeed; }
    public void setAIMoveSpeed(float s) { aiMoveSpeed = s; }
    public ItemStack getHeldItem() { return null; }
    @Override public boolean isEntityAlive() { return !isDead && health > 0; }
    @Override public boolean canBeCollidedWith() { return !isDead; }
    public void swingItem() {
        if (!isSwingInProgress || swingProgressInt >= 3 || swingProgressInt < 0) { swingProgressInt = -1; isSwingInProgress = true; }
    }
    public boolean canEntityBeSeen(Entity e) {
        return worldObj.rayTraceBlocks(new Vec3(posX, posY + getEyeHeight(), posZ), new Vec3(e.posX, e.posY + e.getEyeHeight(), e.posZ)) == null;
    }
    public MovingObjectPosition rayTrace(double reach, float partial) {
        Vec3 from = getPositionEyes(partial), look = getLook(partial);
        return worldObj.rayTraceBlocks(from, from.addVector(look.xCoord * reach, look.yCoord * reach, look.zCoord * reach), false, false, true);
    }
}
