package net.minecraftforge.fml.common.gameevent;

public class TickEvent extends net.minecraftforge.fml.common.eventhandler.Event {
    public enum Phase { START, END }
    public final Phase phase;
    public TickEvent(Phase p) { phase = p; }
    public static class ClientTickEvent extends TickEvent { public ClientTickEvent(Phase p) { super(p); } }
    public static class RenderTickEvent extends TickEvent {
        public final float renderTickTime;
        public RenderTickEvent(Phase p, float t) { super(p); renderTickTime = t; }
    }
}
