package net.minecraft.util;

public class FoodStats {
    private int level = 20;
    private float saturation = 5;
    public int getFoodLevel() { return level; }
    public void setFoodLevel(int l) { level = l; }
    public float getSaturationLevel() { return saturation; }
    public void addStats(int food, float mod) { level = Math.min(20, level + food); saturation = Math.min(saturation + food * mod * 2, level); }
    public boolean needFood() { return level < 20; }
}
