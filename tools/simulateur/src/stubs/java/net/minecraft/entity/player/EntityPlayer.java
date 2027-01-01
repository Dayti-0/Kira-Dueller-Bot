package net.minecraft.entity.player;

import com.mojang.authlib.GameProfile;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.projectile.EntityFishHook;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.util.FoodStats;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;

public class EntityPlayer extends EntityLivingBase {
    public InventoryPlayer inventory = new InventoryPlayer(this);
    public Container inventoryContainer = new Container(), openContainer = inventoryContainer;
    public PlayerCapabilities capabilities = new PlayerCapabilities();
    public EntityFishHook fishEntity;
    public float speedInAir = 0.02f;
    public int experienceLevel;
    private final FoodStats foodStats = new FoodStats();
    private final GameProfile profile;
    private ItemStack itemInUse;
    private int itemInUseCount;

    public EntityPlayer(World world, GameProfile p) { super(world); profile = p; }

    public GameProfile getGameProfile() { return profile; }
    @Override public String getName() { return profile.getName(); }
    public FoodStats getFoodStats() { return foodStats; }
    @Override public float getEyeHeight() { return isSneaking() ? 1.54f : 1.62f; }
    @Override public ItemStack getHeldItem() { return inventory.getCurrentItem(); }
    public ItemStack getCurrentEquippedItem() { return inventory.getCurrentItem(); }
    public ItemStack getCurrentArmor(int i) { return inventory.armorInventory[i]; }
    public ItemStack getItemInUse() { return itemInUse; }
    public int getItemInUseCount() { return itemInUseCount; }
    public int getItemInUseDuration() { return isUsingItem() ? itemInUse.getMaxItemUseDuration() - itemInUseCount : 0; }
    public boolean isUsingItem() { return itemInUse != null; }
    public boolean isBlocking() { return itemInUse != null && itemInUse.getItem() instanceof net.minecraft.item.ItemSword; }
    public void setItemInUse(ItemStack s, int count) { itemInUse = s; itemInUseCount = count; }
    public void clearItemInUse() { itemInUse = null; itemInUseCount = 0; }
    public void tickItemInUse() { if (itemInUse != null) itemInUseCount--; }
    public void closeScreen() { }
    public void addChatMessage(IChatComponent c) { }
    public boolean isSpectator() { return false; }
    public int getTotalArmorValue() { return 18; }
}
