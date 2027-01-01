package net.minecraft.util;

public class AxisAlignedBB {
    public final double minX, minY, minZ, maxX, maxY, maxZ;

    public AxisAlignedBB(double x1, double y1, double z1, double x2, double y2, double z2) {
        minX = Math.min(x1, x2); minY = Math.min(y1, y2); minZ = Math.min(z1, z2);
        maxX = Math.max(x1, x2); maxY = Math.max(y1, y2); maxZ = Math.max(z1, z2);
    }

    public AxisAlignedBB(BlockPos a, BlockPos b) { this(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ()); }

    public AxisAlignedBB addCoord(double x, double y, double z) {
        return new AxisAlignedBB(x < 0 ? minX + x : minX, y < 0 ? minY + y : minY, z < 0 ? minZ + z : minZ, x > 0 ? maxX + x : maxX, y > 0 ? maxY + y : maxY, z > 0 ? maxZ + z : maxZ);
    }
    public AxisAlignedBB expand(double x, double y, double z) { return new AxisAlignedBB(minX - x, minY - y, minZ - z, maxX + x, maxY + y, maxZ + z); }
    public AxisAlignedBB contract(double x, double y, double z) { return expand(-x, -y, -z); }
    public AxisAlignedBB offset(double x, double y, double z) { return new AxisAlignedBB(minX + x, minY + y, minZ + z, maxX + x, maxY + y, maxZ + z); }
    public boolean intersectsWith(AxisAlignedBB o) { return o.maxX > minX && o.minX < maxX && o.maxY > minY && o.minY < maxY && o.maxZ > minZ && o.minZ < maxZ; }
    public boolean isVecInside(Vec3 v) { return v.xCoord > minX && v.xCoord < maxX && v.yCoord > minY && v.yCoord < maxY && v.zCoord > minZ && v.zCoord < maxZ; }

    public double calculateXOffset(AxisAlignedBB o, double d) {
        if (o.maxY > minY && o.minY < maxY && o.maxZ > minZ && o.minZ < maxZ) {
            if (d > 0 && o.maxX <= minX) return Math.min(d, minX - o.maxX);
            if (d < 0 && o.minX >= maxX) return Math.max(d, maxX - o.minX);
        }
        return d;
    }
    public double calculateYOffset(AxisAlignedBB o, double d) {
        if (o.maxX > minX && o.minX < maxX && o.maxZ > minZ && o.minZ < maxZ) {
            if (d > 0 && o.maxY <= minY) return Math.min(d, minY - o.maxY);
            if (d < 0 && o.minY >= maxY) return Math.max(d, maxY - o.minY);
        }
        return d;
    }
    public double calculateZOffset(AxisAlignedBB o, double d) {
        if (o.maxX > minX && o.minX < maxX && o.maxY > minY && o.minY < maxY) {
            if (d > 0 && o.maxZ <= minZ) return Math.min(d, minZ - o.maxZ);
            if (d < 0 && o.minZ >= maxZ) return Math.max(d, maxZ - o.minZ);
        }
        return d;
    }

    public MovingObjectPosition calculateIntercept(Vec3 a, Vec3 b) {
        Vec3 best = null;
        EnumFacing side = null;
        Vec3[] hits = {a.getIntermediateWithXValue(b, minX), a.getIntermediateWithXValue(b, maxX), a.getIntermediateWithYValue(b, minY), a.getIntermediateWithYValue(b, maxY), a.getIntermediateWithZValue(b, minZ), a.getIntermediateWithZValue(b, maxZ)};
        EnumFacing[] sides = {EnumFacing.WEST, EnumFacing.EAST, EnumFacing.DOWN, EnumFacing.UP, EnumFacing.NORTH, EnumFacing.SOUTH};
        for (int i = 0; i < 6; i++) {
            Vec3 h = hits[i];
            if (h == null) continue;
            boolean in = i < 2 ? yz(h) : i < 4 ? xz(h) : xy(h);
            if (in && (best == null || a.squareDistanceTo(h) < a.squareDistanceTo(best))) { best = h; side = sides[i]; }
        }
        return best == null ? null : new MovingObjectPosition(best, side);
    }
    private boolean yz(Vec3 v) { return v.yCoord >= minY && v.yCoord <= maxY && v.zCoord >= minZ && v.zCoord <= maxZ; }
    private boolean xz(Vec3 v) { return v.xCoord >= minX && v.xCoord <= maxX && v.zCoord >= minZ && v.zCoord <= maxZ; }
    private boolean xy(Vec3 v) { return v.xCoord >= minX && v.xCoord <= maxX && v.yCoord >= minY && v.yCoord <= maxY; }
    @Override public String toString() { return "box[" + minX + ", " + minY + ", " + minZ + " -> " + maxX + ", " + maxY + ", " + maxZ + "]"; }
}
