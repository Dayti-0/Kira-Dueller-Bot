package net.minecraft.client.settings;

import java.util.HashMap;
import java.util.Map;

public class KeyBinding {
    private static final Map<Integer, KeyBinding> ALL = new HashMap<>();
    private final int code;
    private boolean down;
    private int presses;

    public KeyBinding(String name, int code, String category) { this.code = code; ALL.put(code, this); }
    public int getKeyCode() { return code; }
    public int getKeyCodeDefault() { return code; }
    public String getKeyDescription() { return "" + code; }
    public boolean isKeyDown() { return down; }
    public boolean isPressed() { if (presses == 0) return false; presses--; return true; }
    public static void setKeyBindState(int code, boolean down) { KeyBinding k = ALL.get(code); if (k != null) k.down = down; }
    public static void onTick(int code) { KeyBinding k = ALL.get(code); if (k != null) k.presses++; }
    public static void unPressAllKeys() { for (KeyBinding k : ALL.values()) { k.down = false; k.presses = 0; } }
}
