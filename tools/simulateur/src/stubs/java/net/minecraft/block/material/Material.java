package net.minecraft.block.material;

public class Material {
    public static final Material air = new Material(false, false), rock = new Material(true, false), wood = new Material(true, false), water = new Material(false, true),
        lava = new Material(false, true), fire = new Material(false, false), ground = new Material(true, false), glass = new Material(true, false), plants = new Material(false, false);
    private final boolean solid, liquid;
    public Material(boolean solid, boolean liquid) { this.solid = solid; this.liquid = liquid; }
    public boolean isSolid() { return solid; }
    public boolean isLiquid() { return liquid; }
    public boolean blocksMovement() { return solid; }
    public boolean isReplaceable() { return !solid; }
}
