package net.minecraft.item;

import net.minecraft.block.Block;
import java.util.IdentityHashMap;
import java.util.Map;

public class ItemBlock extends Item {
    private static final Map<Block, ItemBlock> ALL = new IdentityHashMap<>();
    public final Block block;
    public ItemBlock(Block b) { block = b; }
    public Block getBlock() { return block; }
    @Override public String getUnlocalizedName() { return block.getUnlocalizedName(); }
    static synchronized Item of(Block b) { return ALL.computeIfAbsent(b, ItemBlock::new); }
}
