package me.unknownskittle.saturnic.api.core.socialsync;

/** Cached live location for a synced friend. Thread-safe immutable snapshot. */
public final class FriendLocation {

    public final String uuid;
    public final String name;
    public final String dimension;
    public final double x;
    public final double y;
    public final double z;
    public final float yaw;
    public final long timestamp;

    public FriendLocation(String uuid, String name, String dimension,
                          double x, double y, double z, float yaw, long timestamp) {
        this.uuid = uuid;
        this.name = name;
        this.dimension = dimension;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.timestamp = timestamp;
    }

    /** True if this location is older than stalenessTimeout milliseconds. */
    public boolean isStale(long stalenessTimeout, long now) {
        return now - timestamp > stalenessTimeout;
    }

    @Override
    public String toString() {
        return "FriendLocation{name='" + name + "', dim='" + dimension + "', "
            + "x=" + x + ", y=" + y + ", z=" + z + ", ts=" + timestamp + "}";
    }
}
