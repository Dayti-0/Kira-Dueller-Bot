package net.minecraft.util;

public class Vec3i {
    private final int x, y, z;

    public Vec3i(int x, int y, int z) { this.x = x; this.y = y; this.z = z; }
    public Vec3i(double x, double y, double z) { this((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)); }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getZ() { return z; }
    public double distanceSq(double a, double b, double c) { double i = x - a, j = y - b, k = z - c; return i * i + j * j + k * k; }
    public double distanceSq(Vec3i v) { return distanceSq(v.x, v.y, v.z); }
    public double distanceSqToCenter(double a, double b, double c) { return distanceSq(a - 0.5, b - 0.5, c - 0.5); }
    @Override public boolean equals(Object o) { return o instanceof Vec3i && ((Vec3i) o).x == x && ((Vec3i) o).y == y && ((Vec3i) o).z == z; }
    @Override public int hashCode() { return (y + z * 31) * 31 + x; }
    @Override public String toString() { return "(" + x + ", " + y + ", " + z + ")"; }
}
