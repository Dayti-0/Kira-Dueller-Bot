package net.minecraft.util;

public enum EnumFacing {
    DOWN(0, -1, 0), UP(0, 1, 0), NORTH(0, 0, -1), SOUTH(0, 0, 1), WEST(-1, 0, 0), EAST(1, 0, 0);

    public static final EnumFacing[] HORIZONTALS = {SOUTH, WEST, NORTH, EAST};
    private final int x, y, z;

    EnumFacing(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
    public int getFrontOffsetX() { return x; }
    public int getFrontOffsetY() { return y; }
    public int getFrontOffsetZ() { return z; }
    public Vec3i getDirectionVec() { return new Vec3i(x, y, z); }
    public EnumFacing getOpposite() { return values()[ordinal() ^ 1]; }
    public Axis getAxis() { return x != 0 ? Axis.X : y != 0 ? Axis.Y : Axis.Z; }
    public static EnumFacing getHorizontal(int i) { return HORIZONTALS[Math.abs(i % 4)]; }
    public static EnumFacing fromAngle(double yaw) { return getHorizontal((int) Math.floor(yaw / 90 + 0.5) & 3); }

    public enum Axis {
        X, Y, Z;
        public boolean isVertical() { return this == Y; }
        public boolean isHorizontal() { return this != Y; }
    }

    public enum Plane implements Iterable<EnumFacing> {
        HORIZONTAL, VERTICAL;
        @Override public java.util.Iterator<EnumFacing> iterator() {
            return java.util.Arrays.asList(this == HORIZONTAL ? new EnumFacing[]{NORTH, EAST, SOUTH, WEST} : new EnumFacing[]{UP, DOWN}).iterator();
        }
    }
}
