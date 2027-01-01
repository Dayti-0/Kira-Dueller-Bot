package net.minecraft.util;

public class Vec3 {
    public final double xCoord, yCoord, zCoord;

    public Vec3(double x, double y, double z) { xCoord = x; yCoord = y; zCoord = z; }
    public Vec3(Vec3i v) { this(v.getX(), v.getY(), v.getZ()); }

    public Vec3 subtractReverse(Vec3 v) { return new Vec3(v.xCoord - xCoord, v.yCoord - yCoord, v.zCoord - zCoord); }
    public Vec3 normalize() { double d = lengthVector(); return d < 1.0E-4 ? new Vec3(0, 0, 0) : new Vec3(xCoord / d, yCoord / d, zCoord / d); }
    public double dotProduct(Vec3 v) { return xCoord * v.xCoord + yCoord * v.yCoord + zCoord * v.zCoord; }
    public Vec3 subtract(Vec3 v) { return subtract(v.xCoord, v.yCoord, v.zCoord); }
    public Vec3 subtract(double x, double y, double z) { return addVector(-x, -y, -z); }
    public Vec3 add(Vec3 v) { return addVector(v.xCoord, v.yCoord, v.zCoord); }
    public Vec3 addVector(double x, double y, double z) { return new Vec3(xCoord + x, yCoord + y, zCoord + z); }
    public double distanceTo(Vec3 v) { return Math.sqrt(squareDistanceTo(v)); }
    public double squareDistanceTo(Vec3 v) { double a = v.xCoord - xCoord, b = v.yCoord - yCoord, c = v.zCoord - zCoord; return a * a + b * b + c * c; }
    public double lengthVector() { return Math.sqrt(xCoord * xCoord + yCoord * yCoord + zCoord * zCoord); }

    private Vec3 along(Vec3 v, double t) { return new Vec3(xCoord + (v.xCoord - xCoord) * t, yCoord + (v.yCoord - yCoord) * t, zCoord + (v.zCoord - zCoord) * t); }
    public Vec3 getIntermediateWithXValue(Vec3 v, double x) { double d = v.xCoord - xCoord; if (d * d < 1.0E-7) return null; double t = (x - xCoord) / d; return t >= 0 && t <= 1 ? along(v, t) : null; }
    public Vec3 getIntermediateWithYValue(Vec3 v, double y) { double d = v.yCoord - yCoord; if (d * d < 1.0E-7) return null; double t = (y - yCoord) / d; return t >= 0 && t <= 1 ? along(v, t) : null; }
    public Vec3 getIntermediateWithZValue(Vec3 v, double z) { double d = v.zCoord - zCoord; if (d * d < 1.0E-7) return null; double t = (z - zCoord) / d; return t >= 0 && t <= 1 ? along(v, t) : null; }

    public Vec3 rotatePitch(float a) { double c = Math.cos(a), s = Math.sin(a); return new Vec3(xCoord, yCoord * c + zCoord * s, zCoord * c - yCoord * s); }
    public Vec3 rotateYaw(float a) { double c = Math.cos(a), s = Math.sin(a); return new Vec3(xCoord * c + zCoord * s, yCoord, zCoord * c - xCoord * s); }
    @Override public String toString() { return "(" + xCoord + ", " + yCoord + ", " + zCoord + ")"; }
}
