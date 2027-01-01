package net.minecraft.util;

import net.minecraft.entity.Entity;

public class MovingObjectPosition {
    public enum MovingObjectType { MISS, BLOCK, ENTITY }

    private BlockPos blockPos;
    public MovingObjectType typeOfHit;
    public EnumFacing sideHit;
    public Vec3 hitVec;
    public Entity entityHit;

    public MovingObjectPosition(Vec3 hit, EnumFacing side) { this(MovingObjectType.BLOCK, hit, side, BlockPos.ORIGIN); }
    public MovingObjectPosition(Vec3 hit, EnumFacing side, BlockPos pos) { this(MovingObjectType.BLOCK, hit, side, pos); }
    public MovingObjectPosition(MovingObjectType type, Vec3 hit, EnumFacing side, BlockPos pos) { typeOfHit = type; hitVec = hit; sideHit = side; blockPos = pos; }
    public MovingObjectPosition(Entity entity, Vec3 hit) { typeOfHit = MovingObjectType.ENTITY; entityHit = entity; hitVec = hit; }
    public BlockPos getBlockPos() { return blockPos; }
}
