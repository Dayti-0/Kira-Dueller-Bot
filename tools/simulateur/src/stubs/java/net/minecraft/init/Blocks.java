package net.minecraft.init;

import net.minecraft.block.Block;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.material.Material;

public class Blocks {
    public static final Block air = new Block("air", Material.air), stone = new Block("stone", Material.rock), planks = new Block("wood", Material.wood), grass = new Block("grass", Material.ground),
        dirt = new Block("dirt", Material.ground), cobblestone = new Block("stonebrick", Material.rock), obsidian = new Block("obsidian", Material.rock), fire = new Block("fire", Material.fire),
        water = new BlockLiquid("water", Material.water), flowing_water = new BlockLiquid("water", Material.water), lava = new BlockLiquid("lava", Material.lava), flowing_lava = new BlockLiquid("lava", Material.lava),
        tnt = new Block("tnt", Material.wood), log = new Block("log", Material.wood), log2 = new Block("log", Material.wood), glass = new Block("glass", Material.glass), web = new Block("web", Material.plants),
        barrier = new Block("barrier", Material.rock), bedrock = new Block("bedrock", Material.rock), sand = new Block("sand", Material.ground), leaves = new Block("leaves", Material.plants), tallgrass = new Block("tallgrass", Material.plants);
}
