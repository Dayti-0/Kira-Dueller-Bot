package net.minecraft.inventory;

import java.util.ArrayList;
import java.util.List;

public class Container {
    public int windowId;
    public List<Slot> inventorySlots = new ArrayList<>();
    public Slot getSlot(int i) { return inventorySlots.get(i); }
}
