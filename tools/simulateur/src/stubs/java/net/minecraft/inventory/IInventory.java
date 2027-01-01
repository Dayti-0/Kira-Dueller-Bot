package net.minecraft.inventory;

public interface IInventory {
    net.minecraft.util.IChatComponent getDisplayName();
    int getSizeInventory();
    net.minecraft.item.ItemStack getStackInSlot(int i);
}
