package net.minecraft.block;

import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;

public class Block {
    public final String name;
    private final Material material;
    public float slipperiness = 0.6f;
    private final IBlockState[] states = new IBlockState[16];

    public Block(String name, Material m) { this.name = name; material = m; for (int i = 0; i < states.length; i++) states[i] = new IBlockState(this, i); }
    public Material getMaterial() { return material; }
    public IBlockState getDefaultState() { return states[0]; }
    public IBlockState getStateFromMeta(int level) { return states[level]; }
    public String getUnlocalizedName() { return "tile." + name; }
    public boolean isFullCube() { return material.isSolid(); }
    public boolean isFullBlock() { return material.isSolid(); }
    public boolean isOpaqueCube() { return material.isSolid(); }
    public boolean isNormalCube() { return material.isSolid(); }
    public boolean isCollidable() { return material != Material.air && !material.isLiquid(); }
    public int getMetaFromState(IBlockState s) { return s.level; }
    public boolean isReplaceable(World w, BlockPos p) { return material.isReplaceable(); }
    public boolean canPlaceBlockAt(World w, BlockPos p) { return true; }
    public AxisAlignedBB getCollisionBoundingBox(World w, BlockPos p, IBlockState s) {
        return material.isSolid() ? new AxisAlignedBB(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1) : null;
    }
    public double getBlockBoundsMaxY() { return 1; }
    public double getBlockBoundsMinY() { return 0; }
    public float getBlockHardness(World w, BlockPos p) { return 2; }
    public float getPlayerRelativeBlockHardness(net.minecraft.entity.player.EntityPlayer pl, World w, BlockPos p) {
        if (material != Material.wood) return 0;
        net.minecraft.item.ItemStack held = pl.getHeldItem();
        float pace = held != null && held.getItem() == net.minecraft.init.Items.diamond_axe ? 8 : 1;
        return pace / 2 / 30 / (pl.onGround ? 1 : 5);
    }
}
