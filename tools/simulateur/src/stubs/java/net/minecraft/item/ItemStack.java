package net.minecraft.item;

import net.minecraft.entity.player.EntityPlayer;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ItemStack {
    public int stackSize;
    private Item item;
    private int damage;
    private String display;
    /** Les effets d'une potion : le serveur les écrit sur l'objet, son numéro ne dit que sa couleur. */
    public List<net.minecraft.potion.PotionEffect> effects = Collections.emptyList();
    public final Map<Integer, Integer> enchantments = new HashMap<>();

    public ItemStack(Item i) { this(i, 1, 0); }
    public ItemStack(Item i, int n) { this(i, n, 0); }
    public ItemStack(Item i, int n, int meta) { item = i; stackSize = n; damage = meta; }
    public ItemStack(net.minecraft.block.Block b) { this(Item.getItemFromBlock(b)); }
    public ItemStack(net.minecraft.block.Block b, int n) { this(Item.getItemFromBlock(b), n); }

    public Item getItem() { return item; }
    public void setItem(Item i) { item = i; }
    public int getItemDamage() { return damage; }
    public int getMetadata() { return damage; }
    public void setItemDamage(int d) { damage = d; }
    public int getMaxDamage() { return 0; }
    public String getUnlocalizedName() { return item.getUnlocalizedName(this); }
    public String getDisplayName() { return display != null ? display : item.getUnlocalizedName(this); }
    public ItemStack setStackDisplayName(String s) { display = s; return this; }
    public boolean hasDisplayName() { return display != null; }
    public int getMaxItemUseDuration() { return item.getMaxItemUseDuration(this); }
    public boolean isItemEnchanted() { return !enchantments.isEmpty(); }
    public List<String> getTooltip(EntityPlayer p, boolean advanced) { return Collections.singletonList(getDisplayName()); }
    public ItemStack copy() { ItemStack s = new ItemStack(item, stackSize, damage); s.display = display; s.effects = effects; s.enchantments.putAll(enchantments); return s; }
    public static boolean areItemsEqual(ItemStack a, ItemStack b) { return a == null ? b == null : b != null && a.item == b.item && a.damage == b.damage; }
}
