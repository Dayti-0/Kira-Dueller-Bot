package net.minecraft.client.multiplayer;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;

/** Ce que le joueur demande au serveur. Le simulateur le remplit. */
public class PlayerControllerMP {
    public void attackEntity(EntityPlayer player, Entity target) { }
    public void onStoppedUsingItem(EntityPlayer player) { }
    public ItemStack windowClick(int window, int slot, int button, int mode, EntityPlayer player) { return null; }
    public boolean sendUseItem(EntityPlayer player, net.minecraft.world.World world, ItemStack stack) { return false; }
    public boolean onPlayerRightClick(net.minecraft.client.entity.EntityPlayerSP p, WorldClient w, ItemStack s, BlockPos pos, EnumFacing side, Vec3 hit) { return false; }
    public float getBlockReachDistance() { return 4.5f; }
    public void resetBlockRemoving() { }
    public boolean getIsHittingBlock() { return false; }
}
