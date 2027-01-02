package net.minecraft.client;

import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.util.MovingObjectPosition;

public class Minecraft {
    private static final Minecraft INSTANCE = new Minecraft();
    public static Minecraft getMinecraft() { return INSTANCE; }

    public EntityPlayerSP thePlayer;
    public WorldClient theWorld;
    public GameSettings gameSettings = new GameSettings();
    public PlayerControllerMP playerController = new PlayerControllerMP();
    public MovingObjectPosition objectMouseOver;
    public EntityRenderer entityRenderer;
    public GuiScreen currentScreen;
    public boolean inGameHasFocus = true;
    public java.io.File mcDataDir = new java.io.File(System.getProperty("java.io.tmpdir"), "kira-sim");

    public NetHandlerPlayClient getNetHandler() { return thePlayer == null ? null : thePlayer.sendQueue; }
    public ServerData getCurrentServerData() { return null; }
    public boolean isIntegratedServerRunning() { return false; }
    public boolean isSingleplayer() { return false; }
    public boolean isCallingFromMinecraftThread() { return true; }
    public void displayGuiScreen(GuiScreen s) { currentScreen = s; }
    public void loadWorld(WorldClient w) { }
    public static int getDebugFPS() { return 60; }
}
