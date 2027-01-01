package net.minecraft.entity.player;

import net.minecraft.item.ItemStack;

public class InventoryPlayer {
    public ItemStack[] mainInventory = new ItemStack[36];
    public ItemStack[] armorInventory = new ItemStack[4];
    public int currentItem;
    public EntityPlayer player;

    public InventoryPlayer(EntityPlayer p) { player = p; }
    public ItemStack getCurrentItem() { return currentItem >= 0 && currentItem < 9 ? mainInventory[currentItem] : null; }
    public ItemStack getStackInSlot(int i) { return i < 36 ? mainInventory[i] : armorInventory[i - 36]; }
    public void setInventorySlotContents(int i, ItemStack s) { if (i < 36) mainInventory[i] = s; else armorInventory[i - 36] = s; }
    public ItemStack armorItemInSlot(int i) { return armorInventory[i]; }
    public int getSizeInventory() { return 40; }
}
