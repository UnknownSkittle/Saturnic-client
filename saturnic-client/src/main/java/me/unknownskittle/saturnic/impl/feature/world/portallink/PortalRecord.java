package me.unknownskittle.saturnic.impl.feature.world.portallink;

public final class PortalRecord {
    public final String dimension; // "minecraft:overworld" / "minecraft:the_nether"
    public final int x;
    public final int y;
    public final int z;
    public long lastSeenMs;
    public long lastUsedMs;
    public String lastArrivalDimension;
    public int lastArrivalX;
    public int lastArrivalY;
    public int lastArrivalZ;

    public PortalRecord(String dimension, int x, int y, int z, long now) {
        this.dimension = dimension;
        this.x = x; this.y = y; this.z = z;
        this.lastSeenMs = now;
    }

    public String key() {
        return dimension + "@" + x + "," + y + "," + z;
    }

    public double distToCenterSq(double tx, double ty, double tz) {
        double dx = (x + 0.5) - tx;
        double dy = (y + 0.5) - ty;
        double dz = (z + 0.5) - tz;
        return dx * dx + dy * dy + dz * dz;
    }
}
