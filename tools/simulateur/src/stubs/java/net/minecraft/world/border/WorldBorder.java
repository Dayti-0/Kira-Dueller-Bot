package net.minecraft.world.border;

import net.minecraft.util.BlockPos;
import java.util.function.LongSupplier;

/** La bordure du monde : un carré, qui peut se resserrer à vitesse constante. */
public class WorldBorder {
    /** L'heure du simulateur, à la place de celle de l'ordinateur. */
    public static LongSupplier clock = System::currentTimeMillis;

    private double centerX, centerZ, from = 6.0E7, to = 6.0E7;
    private long startTime, endTime;

    public double getCenterX() { return centerX; }
    public double getCenterZ() { return centerZ; }
    public void setCenter(double x, double z) { centerX = x; centerZ = z; }
    public double getTargetSize() { return to; }
    public long getTimeUntilTarget() { return from == to ? 0 : endTime - clock.getAsLong(); }

    public double getDiameter() {
        if (from != to) {
            double share = (double) (clock.getAsLong() - startTime) / (endTime - startTime);
            if (share < 1) return from + (to - from) * share;
            from = to;
        }
        return from;
    }

    public void setTransition(double size) { from = to = size; }
    public void setTransition(double oldSize, double newSize, long time) {
        from = oldSize;
        to = newSize;
        startTime = clock.getAsLong();
        endTime = startTime + time;
    }

    public double minX() { return centerX - getDiameter() / 2; }
    public double maxX() { return centerX + getDiameter() / 2; }
    public double minZ() { return centerZ - getDiameter() / 2; }
    public double maxZ() { return centerZ + getDiameter() / 2; }
    public boolean contains(BlockPos p) { return p.getX() + 1 > minX() && p.getX() < maxX() && p.getZ() + 1 > minZ() && p.getZ() < maxZ(); }
    public double getClosestDistance(double x, double z) { return Math.min(Math.min(x - minX(), maxX() - x), Math.min(z - minZ(), maxZ() - z)); }
}
