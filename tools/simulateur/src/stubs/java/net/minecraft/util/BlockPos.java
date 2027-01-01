package net.minecraft.util;

import java.util.ArrayList;
import java.util.List;

public class BlockPos extends Vec3i {
    public static final BlockPos ORIGIN = new BlockPos(0, 0, 0);

    public BlockPos(int x, int y, int z) { super(x, y, z); }
    public BlockPos(double x, double y, double z) { super(x, y, z); }
    public BlockPos(Vec3 v) { super(v.xCoord, v.yCoord, v.zCoord); }
    public BlockPos(Vec3i v) { super(v.getX(), v.getY(), v.getZ()); }

    public BlockPos add(double x, double y, double z) { return new BlockPos(getX() + x, getY() + y, getZ() + z); }
    public BlockPos add(int x, int y, int z) { return new BlockPos(getX() + x, getY() + y, getZ() + z); }
    public BlockPos add(Vec3i v) { return add(v.getX(), v.getY(), v.getZ()); }
    public BlockPos up() { return up(1); }
    public BlockPos up(int n) { return add(0, n, 0); }
    public BlockPos down() { return down(1); }
    public BlockPos down(int n) { return add(0, -n, 0); }
    public BlockPos offset(EnumFacing f) { return offset(f, 1); }
    public BlockPos offset(EnumFacing f, int n) { return add(f.getFrontOffsetX() * n, f.getFrontOffsetY() * n, f.getFrontOffsetZ() * n); }
    public BlockPos north() { return offset(EnumFacing.NORTH); }
    public BlockPos south() { return offset(EnumFacing.SOUTH); }
    public BlockPos east() { return offset(EnumFacing.EAST); }
    public BlockPos west() { return offset(EnumFacing.WEST); }

    public static Iterable<BlockPos> getAllInBox(BlockPos a, BlockPos b) {
        List<BlockPos> all = new ArrayList<>();
        for (int x = Math.min(a.getX(), b.getX()); x <= Math.max(a.getX(), b.getX()); x++)
            for (int y = Math.min(a.getY(), b.getY()); y <= Math.max(a.getY(), b.getY()); y++)
                for (int z = Math.min(a.getZ(), b.getZ()); z <= Math.max(a.getZ(), b.getZ()); z++) all.add(new BlockPos(x, y, z));
        return all;
    }
}
