package net.minecraft.client.network;

public class NetworkPlayerInfo {
    private final int ping;
    public NetworkPlayerInfo(int ping) { this.ping = ping; }
    public int getResponseTime() { return ping; }
}
