package net.minecraft.entity.player;

public class PlayerCapabilities {
    public boolean disableDamage, isFlying, allowFlying, isCreativeMode, allowEdit = true;
    public float getWalkSpeed() { return 0.1f; }
    public float getFlySpeed() { return 0.05f; }
}
