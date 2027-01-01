package net.minecraft.block.state;

import net.minecraft.block.Block;

public class IBlockState {
    private final Block block;
    public IBlockState(Block b) { block = b; }
    public Block getBlock() { return block; }
    @SuppressWarnings("unchecked")
    public <T> T getValue(Object property) { return (T) (Integer) 0; }
}
