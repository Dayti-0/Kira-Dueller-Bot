package net.minecraft.util;

public class MathHelper {
    public static float sqrt_float(float v) { return (float) Math.sqrt(v); }
    public static float sqrt_double(double v) { return (float) Math.sqrt(v); }
    public static float sin(float v) { return (float) Math.sin(v); }
    public static float cos(float v) { return (float) Math.cos(v); }
    public static int floor_double(double v) { return (int) Math.floor(v); }
    public static int floor_float(float v) { return (int) Math.floor(v); }
    public static int ceiling_double_int(double v) { return (int) Math.ceil(v); }
    public static int clamp_int(int v, int a, int b) { return v < a ? a : Math.min(v, b); }
    public static float clamp_float(float v, float a, float b) { return v < a ? a : Math.min(v, b); }
    public static double clamp_double(double v, double a, double b) { return v < a ? a : Math.min(v, b); }

    public static float wrapAngleTo180_float(float v) {
        v %= 360f;
        if (v >= 180f) v -= 360f;
        if (v < -180f) v += 360f;
        return v;
    }

    public static double wrapAngleTo180_double(double v) {
        v %= 360.0;
        if (v >= 180.0) v -= 360.0;
        if (v < -180.0) v += 360.0;
        return v;
    }
}
