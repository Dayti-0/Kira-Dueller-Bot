package net.minecraft.world;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.*;
import net.minecraft.world.border.WorldBorder;
import java.util.ArrayList;
import java.util.List;

/** Un terrain de [SIZE] blocs de côté, centré sur l'origine, entre deux hauteurs. Ailleurs, il n'y a que de l'air. */
public class World {
    public static final int SIZE = 96, LOW = 64, HIGH = 88;
    private static final int HALF = SIZE / 2, TALL = HIGH - LOW;

    public final List<EntityPlayer> playerEntities = new ArrayList<>();
    public final List<Entity> loadedEntityList = new ArrayList<>();
    public boolean isRemote = true;
    private final Block[] blocks = new Block[SIZE * SIZE * TALL];
    private final byte[] levels = new byte[SIZE * SIZE * TALL];
    private final Scoreboard scoreboard = new Scoreboard();
    private final WorldBorder worldBorder = new WorldBorder();

    private static int index(int x, int y, int z) {
        int i = x + HALF, j = y - LOW, k = z + HALF;
        return i < 0 || i >= SIZE || j < 0 || j >= TALL || k < 0 || k >= SIZE ? -1 : (i * SIZE + k) * TALL + j;
    }

    public Block blockAt(int x, int y, int z) { int i = index(x, y, z); Block b = i < 0 ? null : blocks[i]; return b == null ? Blocks.air : b; }
    public int levelAt(int x, int y, int z) { int i = index(x, y, z); return i < 0 ? 0 : levels[i]; }
    public void setBlock(int x, int y, int z, Block b) { setBlock(x, y, z, b, 0); }
    public void setBlock(int x, int y, int z, Block b, int level) { int i = index(x, y, z); if (i >= 0) { blocks[i] = b == Blocks.air ? null : b; levels[i] = (byte) level; } }
    public IBlockState getBlockState(BlockPos p) { int i = index(p.getX(), p.getY(), p.getZ()); return blockAt(p.getX(), p.getY(), p.getZ()).getStateFromMeta(i < 0 ? 0 : levels[i]); }
    public boolean setBlockState(BlockPos p, IBlockState s) { setBlock(p.getX(), p.getY(), p.getZ(), s.getBlock(), s.level); return true; }
    public boolean setBlockToAir(BlockPos p) { return setBlockState(p, Blocks.air.getDefaultState()); }
    public boolean isAirBlock(BlockPos p) { return getBlockState(p).getBlock() == Blocks.air; }
    public Scoreboard getScoreboard() { return scoreboard; }
    public WorldBorder getWorldBorder() { return worldBorder; }

    public Entity getEntityByID(int id) {
        for (Entity e : playerEntities) if (e.getEntityId() == id) return e;
        for (Entity e : loadedEntityList) if (e.getEntityId() == id) return e;
        return null;
    }

    public List<AxisAlignedBB> getCollidingBoundingBoxes(Entity e, AxisAlignedBB box) {
        List<AxisAlignedBB> found = new ArrayList<>();
        int x1 = (int) Math.floor(box.minX), x2 = (int) Math.floor(box.maxX + 1), y1 = (int) Math.floor(box.minY) - 1, y2 = (int) Math.floor(box.maxY + 1), z1 = (int) Math.floor(box.minZ), z2 = (int) Math.floor(box.maxZ + 1);
        double left = worldBorder.minX(), right = worldBorder.maxX(), near = worldBorder.minZ(), far = worldBorder.maxZ();
        // Comme dans le jeu, les blocs tout à fait dehors sont des murs, sauf pour qui est sorti de plus d'un bloc, jusqu'à ce qu'il rentre d'autant
        boolean isWalled = e != null && worldBorder.getClosestDistance(e.posX, e.posZ) > (e.isOutsideBorder ? 1 : -1);
        if (e != null) e.isOutsideBorder = !isWalled;
        for (int x = x1; x < x2; x++) for (int z = z1; z < z2; z++) for (int y = y1; y < y2; y++) {
            boolean isBeyond = isWalled && (x + 1 <= left || x >= right || z + 1 <= near || z >= far);
            if (!isBeyond && !blockAt(x, y, z).getMaterial().isSolid()) continue;
            AxisAlignedBB b = new AxisAlignedBB(x, y, z, x + 1, y + 1, z + 1);
            if (b.intersectsWith(box)) found.add(b);
        }
        return found;
    }

    public MovingObjectPosition rayTraceBlocks(Vec3 a, Vec3 b) { return rayTraceBlocks(a, b, false, false, false); }

    public MovingObjectPosition rayTraceBlocks(Vec3 a, Vec3 b, boolean stopOnLiquid, boolean ignoreWithoutBox, boolean returnLast) {
        double dx = b.xCoord - a.xCoord, dy = b.yCoord - a.yCoord, dz = b.zCoord - a.zCoord, length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        int x = (int) Math.floor(a.xCoord), y = (int) Math.floor(a.yCoord), z = (int) Math.floor(a.zCoord);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tx = dx == 0 ? 9 : ((dx > 0 ? x + 1 : x) - a.xCoord) / dx, ty = dy == 0 ? 9 : ((dy > 0 ? y + 1 : y) - a.yCoord) / dy, tz = dz == 0 ? 9 : ((dz > 0 ? z + 1 : z) - a.zCoord) / dz;
        double stepX = dx == 0 ? 9 : Math.abs(1 / dx), stepY = dy == 0 ? 9 : Math.abs(1 / dy), stepZ = dz == 0 ? 9 : Math.abs(1 / dz);
        for (int n = 0; n < 300; n++) {
            Block block = blockAt(x, y, z);
            if (block.getMaterial().isSolid() || stopOnLiquid && block.getMaterial().isLiquid() && levels[index(x, y, z)] == 0) {
                MovingObjectPosition hit = new AxisAlignedBB(x, y, z, x + 1, y + 1, z + 1).calculateIntercept(a, b);
                if (hit != null) return new MovingObjectPosition(hit.hitVec, hit.sideHit, new BlockPos(x, y, z));
            }
            double t = Math.min(tx, Math.min(ty, tz));
            if (t > 1) return null;
            if (tx == t) { x += sx; tx += stepX; } else if (ty == t) { y += sy; ty += stepY; } else { z += sz; tz += stepZ; }
        }
        return null;
    }

    public <T extends Entity> List<T> getEntitiesWithinAABB(Class<? extends T> type, AxisAlignedBB box) {
        List<T> found = new ArrayList<>();
        for (Entity e : loadedEntityList) if (type.isInstance(e) && e.getEntityBoundingBox().intersectsWith(box)) found.add(type.cast(e));
        return found;
    }
    public boolean isMaterialInBB(AxisAlignedBB box, net.minecraft.block.material.Material m) {
        for (int x = (int) Math.floor(box.minX); x < Math.ceil(box.maxX); x++) for (int y = (int) Math.floor(box.minY); y < Math.ceil(box.maxY); y++) for (int z = (int) Math.floor(box.minZ); z < Math.ceil(box.maxZ); z++)
            if (blockAt(x, y, z).getMaterial() == m) return true;
        return false;
    }
    public boolean isFlammableWithin(AxisAlignedBB box) { return false; }
    public void sendQuittingDisconnectingPacket() { }
}
