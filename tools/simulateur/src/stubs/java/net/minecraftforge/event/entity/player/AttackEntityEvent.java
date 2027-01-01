package net.minecraftforge.event.entity.player;

public class AttackEntityEvent extends net.minecraftforge.fml.common.eventhandler.Event {
    public final net.minecraft.entity.player.EntityPlayer entityPlayer;
    public final net.minecraft.entity.Entity entity, target;
    public AttackEntityEvent(net.minecraft.entity.player.EntityPlayer p, net.minecraft.entity.Entity t) { entityPlayer = p; entity = p; target = t; }
}
