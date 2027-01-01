package net.minecraft.block.state;

import net.minecraft.block.Block;

public class IBlockState {
    private final Block block;
    /** Pour un liquide : 0 à la source, puis de plus en plus bas ; 8 et plus quand il tombe. */
    public final int level;
    public IBlockState(Block b, int level) { block = b; this.level = level; }
    public Block getBlock() { return block; }
    @SuppressWarnings("unchecked")
    public <T> T getValue(Object property) { return (T) (Integer) level; }
}
