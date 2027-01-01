package net.minecraft.client.settings;

public class GameSettings {
    public KeyBinding keyBindForward = new KeyBinding("forward", 17, ""), keyBindLeft = new KeyBinding("left", 30, ""), keyBindBack = new KeyBinding("back", 31, ""), keyBindRight = new KeyBinding("right", 32, ""),
        keyBindJump = new KeyBinding("jump", 57, ""), keyBindSneak = new KeyBinding("sneak", 42, ""), keyBindSprint = new KeyBinding("sprint", 29, ""), keyBindInventory = new KeyBinding("inventory", 18, ""),
        keyBindUseItem = new KeyBinding("use", -99, ""), keyBindAttack = new KeyBinding("attack", -100, ""), keyBindDrop = new KeyBinding("drop", 16, "");
    public KeyBinding[] keyBindsHotbar = new KeyBinding[9];
    public int thirdPersonView;
    public float mouseSensitivity = 0.5f;
    public boolean hideGUI;
}
