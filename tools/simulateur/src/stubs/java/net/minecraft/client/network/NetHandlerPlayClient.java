package net.minecraft.client.network;

import net.minecraft.network.NetworkManager;

public class NetHandlerPlayClient {
    private final NetworkManager manager = new NetworkManager();
    public NetworkManager getNetworkManager() { return manager; }
    public void addToSendQueue(net.minecraft.network.Packet<?> p) { }
    public NetworkPlayerInfo getPlayerInfo(java.util.UUID id) { return new NetworkPlayerInfo(1); }
}
