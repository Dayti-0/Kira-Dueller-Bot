package net.minecraft.client.entity;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MovementInput;
import net.minecraft.world.World;

public class EntityPlayerSP extends EntityPlayer {
    public NetHandlerPlayClient sendQueue = new NetHandlerPlayClient();
    public MovementInput movementInput = new MovementInput();
    public EntityPlayerSP(World w, GameProfile p) { super(w, p); }
    public void sendChatMessage(String s) { }
    @Override public void closeScreen() { net.minecraft.client.Minecraft.getMinecraft().displayGuiScreen(null); }
}
