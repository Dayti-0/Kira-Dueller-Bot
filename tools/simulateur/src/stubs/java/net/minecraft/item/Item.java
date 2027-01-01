package net.minecraft.item;

public class Item {
    private String name = "";
    private int use;
    private int maxStack = 64;

    public Item named(String n) { name = n; return this; }
    public Item usedFor(int ticks) { use = ticks; return this; }
    public Item stacked(int n) { maxStack = n; return this; }
    public String getUnlocalizedName() { return "item." + name; }
    public String getUnlocalizedName(ItemStack s) { return getUnlocalizedName(); }
    public int getMaxItemUseDuration(ItemStack s) { return use; }
    public int getItemStackLimit() { return maxStack; }
    public static Item getItemFromBlock(net.minecraft.block.Block b) { return ItemBlock.of(b); }
    public static int getIdFromItem(Item i) { return 0; }
}
