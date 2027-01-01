package net.minecraft.client.multiplayer;

public class ServerData {
    public String serverIP, serverName;
    public long pingToServer;
    public ServerData(String name, String ip, boolean lan) { serverName = name; serverIP = ip; }
}
