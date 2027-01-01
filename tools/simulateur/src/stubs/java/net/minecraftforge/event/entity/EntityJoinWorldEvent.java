package net.minecraftforge.event.entity;

public class EntityJoinWorldEvent extends net.minecraftforge.fml.common.eventhandler.Event {
    public final net.minecraft.entity.Entity entity;
    public EntityJoinWorldEvent(net.minecraft.entity.Entity e) { entity = e; }
}
