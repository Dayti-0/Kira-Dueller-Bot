package net.minecraft.entity;

public class DataWatcher {
    private final int[] values = new int[32];
    public void setWatchableObjectInt(int id, int value) { values[id] = value; }
    public int getWatchableObjectInt(int id) { return values[id]; }
    public byte getWatchableObjectByte(int id) { return 0; }
    public float getWatchableObjectFloat(int id) { return 0; }
}
